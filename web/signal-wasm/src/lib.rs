//! amend Web's Signal Protocol: libsignal's protocol crate (PQXDH + Double Ratchet, the same
//! version as the Android app) behind a small API for JavaScript.
//!
//! The store mirrors the Android app's `RatchetStore` (core/ratchet/RatchetStore.kt):
//! - libsignal trusts every identity here; the trust-on-first-use policy (pins, identity
//!   changes, retirement) lives in the caller, as it does in Android's `Ratchet`;
//! - a used one-time prekey is only marked used, so a second first message that picked the
//!   same prekey still opens; the caller drops it after a grace period;
//! - the caller passes the clock in, because WebAssembly has no `SystemTime::now()`.
//!
//! The whole state is saved as one JSON string, which the caller encrypts and stores. Nothing
//! here waits: every store operation finishes at once.

use async_trait::async_trait;
use base64::{engine::general_purpose::STANDARD as B64, Engine};
use libsignal_protocol::error::Result as SResult;
use libsignal_protocol::*;
use rand::rngs::OsRng;
use rand::TryRngCore;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::BTreeMap;
use std::future::Future;
use std::pin::pin;
use std::task::{Context, Poll, Waker};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use wasm_bindgen::prelude::*;

// ---------------------------------------------------------------------------------- helpers

fn enc(b: &[u8]) -> String {
    B64.encode(b)
}

fn dec(s: &str) -> SResult<Vec<u8>> {
    B64.decode(s).map_err(|e| SignalProtocolError::InvalidArgument(format!("base64: {e}")))
}

fn js<E: std::fmt::Display>(e: E) -> JsError {
    JsError::new(&e.to_string())
}

fn time(ms: f64) -> SystemTime {
    UNIX_EPOCH + Duration::from_millis(ms.max(0.0) as u64)
}

/// Every store future here is ready at once (no I/O), so a single poll finishes it.
fn ready<F: Future>(f: F) -> F::Output {
    let mut f = pin!(f);
    let mut cx = Context::from_waker(Waker::noop());
    match f.as_mut().poll(&mut cx) {
        Poll::Ready(v) => v,
        Poll::Pending => panic!("a store operation waited"),
    }
}

fn address(name: &str, device: u32) -> Result<ProtocolAddress, JsError> {
    let id = DeviceId::new(u8::try_from(device).map_err(js)?).map_err(js)?;
    Ok(ProtocolAddress::new(name.to_string(), id))
}

fn session_key(a: &ProtocolAddress) -> String {
    format!("{}.{}", a.name(), u32::from(a.device_id()))
}

fn field<'a>(v: &'a Value, k: &str) -> Result<&'a Value, JsError> {
    v.get(k).filter(|x| !x.is_null()).ok_or_else(|| JsError::new(&format!("missing {k}")))
}

fn num(v: &Value, k: &str) -> Result<u32, JsError> {
    field(v, k)?.as_u64().and_then(|n| u32::try_from(n).ok()).ok_or_else(|| JsError::new(&format!("bad {k}")))
}

fn bytes(v: &Value, k: &str) -> Result<Vec<u8>, JsError> {
    let s = field(v, k)?.as_str().ok_or_else(|| JsError::new(&format!("bad {k}")))?;
    dec(s).map_err(js)
}

// ------------------------------------------------------------------------------ the store
// Split into parts, because libsignal borrows several stores mutably at the same time.

#[derive(Serialize, Deserialize, Default)]
struct Identities {
    identity: String,
    reg: u32,
    /// npub → their account's ratchet identity (serialized IdentityKey)
    trusted: BTreeMap<String, String>,
}

#[derive(Serialize, Deserialize, Default)]
struct PreKeys {
    keys: BTreeMap<u32, String>,
    /// one-time prekeys already used: id → when (seconds)
    used: BTreeMap<u32, u64>,
    #[serde(skip)]
    now: u64,
}

#[derive(Serialize, Deserialize, Default)]
struct SignedPreKeys {
    keys: BTreeMap<u32, String>,
}

#[derive(Serialize, Deserialize, Default)]
struct KyberPreKeys {
    keys: BTreeMap<u32, String>,
}

#[derive(Serialize, Deserialize, Default)]
struct Sessions {
    map: BTreeMap<String, String>,
}

#[derive(Serialize, Deserialize, Default)]
struct State {
    ids: Identities,
    pre: PreKeys,
    signed: SignedPreKeys,
    kyber: KyberPreKeys,
    sessions: Sessions,
}

#[async_trait(?Send)]
impl IdentityKeyStore for Identities {
    async fn get_identity_key_pair(&self) -> SResult<IdentityKeyPair> {
        IdentityKeyPair::try_from(&dec(&self.identity)?[..])
    }

    async fn get_local_registration_id(&self) -> SResult<u32> {
        Ok(self.reg)
    }

    async fn save_identity(&mut self, a: &ProtocolAddress, k: &IdentityKey) -> SResult<IdentityChange> {
        let new = enc(&k.serialize());
        let old = self.trusted.insert(a.name().to_string(), new.clone());
        Ok(IdentityChange::from_changed(matches!(old, Some(o) if o != new)))
    }

    async fn is_trusted_identity(&self, _: &ProtocolAddress, _: &IdentityKey, _: Direction) -> SResult<bool> {
        Ok(true)
    }

    async fn get_identity(&self, a: &ProtocolAddress) -> SResult<Option<IdentityKey>> {
        self.trusted.get(a.name()).map(|s| IdentityKey::decode(&dec(s)?)).transpose()
    }
}

#[async_trait(?Send)]
impl PreKeyStore for PreKeys {
    async fn get_pre_key(&self, id: PreKeyId) -> SResult<PreKeyRecord> {
        let s = self.keys.get(&u32::from(id)).ok_or(SignalProtocolError::InvalidPreKeyId)?;
        PreKeyRecord::deserialize(&dec(s)?)
    }

    async fn save_pre_key(&mut self, id: PreKeyId, r: &PreKeyRecord) -> SResult<()> {
        let id = u32::from(id);
        self.keys.insert(id, enc(&r.serialize()?));
        self.used.remove(&id);
        Ok(())
    }

    /// Not deleted at once: left out of the next bundle, and dropped after a grace period.
    async fn remove_pre_key(&mut self, id: PreKeyId) -> SResult<()> {
        let id = u32::from(id);
        if self.keys.contains_key(&id) && !self.used.contains_key(&id) {
            self.used.insert(id, self.now);
        }
        Ok(())
    }
}

#[async_trait(?Send)]
impl SignedPreKeyStore for SignedPreKeys {
    async fn get_signed_pre_key(&self, id: SignedPreKeyId) -> SResult<SignedPreKeyRecord> {
        let s = self.keys.get(&u32::from(id)).ok_or(SignalProtocolError::InvalidSignedPreKeyId)?;
        SignedPreKeyRecord::deserialize(&dec(s)?)
    }

    async fn save_signed_pre_key(&mut self, id: SignedPreKeyId, r: &SignedPreKeyRecord) -> SResult<()> {
        self.keys.insert(u32::from(id), enc(&r.serialize()?));
        Ok(())
    }
}

#[async_trait(?Send)]
impl KyberPreKeyStore for KyberPreKeys {
    async fn get_kyber_pre_key(&self, id: KyberPreKeyId) -> SResult<KyberPreKeyRecord> {
        let s = self.keys.get(&u32::from(id)).ok_or(SignalProtocolError::InvalidKyberPreKeyId)?;
        KyberPreKeyRecord::deserialize(&dec(s)?)
    }

    async fn save_kyber_pre_key(&mut self, id: KyberPreKeyId, r: &KyberPreKeyRecord) -> SResult<()> {
        self.keys.insert(u32::from(id), enc(&r.serialize()?));
        Ok(())
    }

    /// Last-resort keys only, as on Android: kept until rotated.
    async fn mark_kyber_pre_key_used(&mut self, _: KyberPreKeyId, _: SignedPreKeyId, _: &PublicKey) -> SResult<()> {
        Ok(())
    }
}

#[async_trait(?Send)]
impl SessionStore for Sessions {
    async fn load_session(&self, a: &ProtocolAddress) -> SResult<Option<SessionRecord>> {
        self.map.get(&session_key(a)).map(|s| SessionRecord::deserialize(&dec(s)?)).transpose()
    }

    async fn store_session(&mut self, a: &ProtocolAddress, r: &SessionRecord) -> SResult<()> {
        self.map.insert(session_key(a), enc(&r.serialize()?));
        Ok(())
    }
}

// ------------------------------------------------------------------------------ the API

/// One device's Signal Protocol state (identity, prekeys, sessions).
#[wasm_bindgen]
pub struct SignalStore {
    s: State,
}

fn rng() -> rand::rand_core::UnwrapErr<OsRng> {
    OsRng.unwrap_err()
}

#[wasm_bindgen]
impl SignalStore {
    /// A new account identity (one per account; every device of the account shares it).
    #[wasm_bindgen(js_name = generateIdentity)]
    pub fn generate_identity() -> Vec<u8> {
        IdentityKeyPair::generate(&mut rng()).serialize().into_vec()
    }

    /// A fresh store for this device, with the account identity (serialized IdentityKeyPair).
    #[wasm_bindgen(constructor)]
    pub fn new(identity: &[u8], registration_id: u32) -> Result<SignalStore, JsError> {
        IdentityKeyPair::try_from(identity).map_err(js)?;
        let mut s = State::default();
        s.ids.identity = enc(identity);
        s.ids.reg = registration_id;
        Ok(SignalStore { s })
    }

    /// Restores a store saved with [save].
    pub fn load(json: &str) -> Result<SignalStore, JsError> {
        Ok(SignalStore { s: serde_json::from_str(json).map_err(js)? })
    }

    pub fn save(&self) -> String {
        serde_json::to_string(&self.s).expect("state serializes")
    }

    /// The current time, in seconds (used to date used one-time prekeys).
    #[wasm_bindgen(js_name = setNow)]
    pub fn set_now(&mut self, secs: f64) {
        self.s.pre.now = secs.max(0.0) as u64;
    }

    // ---- own identity

    #[wasm_bindgen(js_name = registrationId)]
    pub fn registration_id(&self) -> u32 {
        self.s.ids.reg
    }

    fn pair(&self) -> Result<IdentityKeyPair, JsError> {
        IdentityKeyPair::try_from(&dec(&self.s.ids.identity).map_err(js)?[..]).map_err(js)
    }

    /// The account identity's public key (serialized IdentityKey, 33 bytes).
    #[wasm_bindgen(js_name = identityPublic)]
    pub fn identity_public(&self) -> Result<Vec<u8>, JsError> {
        Ok(self.pair()?.identity_key().serialize().into_vec())
    }

    /// The account identity with its private key, for linking another device.
    #[wasm_bindgen(js_name = identitySerialized)]
    pub fn identity_serialized(&self) -> Vec<u8> {
        dec(&self.s.ids.identity).unwrap_or_default()
    }

    /// Signs with the account identity (prekey bundles).
    pub fn sign(&self, message: &[u8]) -> Result<Vec<u8>, JsError> {
        Ok(self.pair()?.private_key().calculate_signature(message, &mut rng()).map_err(js)?.into_vec())
    }

    /// X25519 between my identity and theirs (serialized IdentityKey): mailbox keys.
    pub fn agree(&self, their_identity: &[u8]) -> Result<Vec<u8>, JsError> {
        let theirs = IdentityKey::decode(their_identity).map_err(js)?;
        Ok(self.pair()?.private_key().calculate_agreement(theirs.public_key()).map_err(js)?.into_vec())
    }

    /// Checks a signature made by an identity (serialized IdentityKey).
    pub fn verify(identity: &[u8], message: &[u8], signature: &[u8]) -> bool {
        IdentityKey::decode(identity).map(|k| k.public_key().verify_signature(message, signature)).unwrap_or(false)
    }

    // ---- own prekeys

    /// Makes and keeps a signed prekey. Returns {"id","k","s"} (base64).
    #[wasm_bindgen(js_name = newSignedPreKey)]
    pub fn new_signed_pre_key(&mut self, id: u32, now_ms: f64) -> Result<String, JsError> {
        let pair = self.pair()?;
        let kp = KeyPair::generate(&mut rng());
        let sig = pair.private_key().calculate_signature(&kp.public_key.serialize(), &mut rng()).map_err(js)?;
        let r = SignedPreKeyRecord::new(SignedPreKeyId::from(id), Timestamp::from_epoch_millis(now_ms as u64), &kp, &sig);
        self.s.signed.keys.insert(id, enc(&r.serialize().map_err(js)?));
        Ok(json!({"id": id, "k": enc(&kp.public_key.serialize()), "s": enc(&sig)}).to_string())
    }

    /// Makes and keeps a Kyber-1024 last-resort prekey. Returns {"id","k","s"} (base64).
    #[wasm_bindgen(js_name = newKyberPreKey)]
    pub fn new_kyber_pre_key(&mut self, id: u32, now_ms: f64) -> Result<String, JsError> {
        let pair = self.pair()?;
        let kp = kem::KeyPair::generate(kem::KeyType::Kyber1024, &mut rng());
        let sig = pair.private_key().calculate_signature(&kp.public_key.serialize(), &mut rng()).map_err(js)?;
        let r = KyberPreKeyRecord::new(KyberPreKeyId::from(id), Timestamp::from_epoch_millis(now_ms as u64), &kp, &sig);
        self.s.kyber.keys.insert(id, enc(&r.serialize().map_err(js)?));
        Ok(json!({"id": id, "k": enc(&kp.public_key.serialize()), "s": enc(&sig)}).to_string())
    }

    /// Makes and keeps a one-time prekey. Returns {"id","k"} (base64).
    #[wasm_bindgen(js_name = newPreKey)]
    pub fn new_pre_key(&mut self, id: u32) -> Result<String, JsError> {
        let kp = KeyPair::generate(&mut rng());
        let r = PreKeyRecord::new(PreKeyId::from(id), &kp);
        self.s.pre.keys.insert(id, enc(&r.serialize().map_err(js)?));
        self.s.pre.used.remove(&id);
        Ok(json!({"id": id, "k": enc(&kp.public_key.serialize())}).to_string())
    }

    /// [{"id","k","s","t"}] for every signed prekey kept (t = created, ms).
    #[wasm_bindgen(js_name = signedPreKeys)]
    pub fn signed_pre_keys(&self) -> Result<String, JsError> {
        let mut out = vec![];
        for s in self.s.signed.keys.values() {
            let r = SignedPreKeyRecord::deserialize(&dec(s).map_err(js)?).map_err(js)?;
            out.push(json!({
                "id": u32::from(r.id().map_err(js)?), "k": enc(&r.public_key().map_err(js)?.serialize()),
                "s": enc(&r.signature().map_err(js)?), "t": r.timestamp().map_err(js)?.epoch_millis(),
            }));
        }
        Ok(Value::Array(out).to_string())
    }

    /// [{"id","k","s","t"}] for every Kyber prekey kept.
    #[wasm_bindgen(js_name = kyberPreKeys)]
    pub fn kyber_pre_keys(&self) -> Result<String, JsError> {
        let mut out = vec![];
        for s in self.s.kyber.keys.values() {
            let r = KyberPreKeyRecord::deserialize(&dec(s).map_err(js)?).map_err(js)?;
            out.push(json!({
                "id": u32::from(r.id().map_err(js)?), "k": enc(&r.public_key().map_err(js)?.serialize()),
                "s": enc(&r.signature().map_err(js)?), "t": r.timestamp().map_err(js)?.epoch_millis(),
            }));
        }
        Ok(Value::Array(out).to_string())
    }

    /// [{"id","k"}] for one-time prekeys not used yet (they go in the bundle).
    #[wasm_bindgen(js_name = freshPreKeys)]
    pub fn fresh_pre_keys(&self) -> Result<String, JsError> {
        let mut out = vec![];
        for (id, s) in &self.s.pre.keys {
            if self.s.pre.used.contains_key(id) {
                continue;
            }
            let r = PreKeyRecord::deserialize(&dec(s).map_err(js)?).map_err(js)?;
            out.push(json!({"id": id, "k": enc(&r.public_key().map_err(js)?.serialize())}));
        }
        Ok(Value::Array(out).to_string())
    }

    #[wasm_bindgen(js_name = maxPreKeyId)]
    pub fn max_pre_key_id(&self) -> u32 {
        self.s.pre.keys.keys().max().copied().unwrap_or(0)
    }

    #[wasm_bindgen(js_name = removeSignedPreKey)]
    pub fn remove_signed_pre_key(&mut self, id: u32) {
        self.s.signed.keys.remove(&id);
    }

    #[wasm_bindgen(js_name = removeKyberPreKey)]
    pub fn remove_kyber_pre_key(&mut self, id: u32) {
        self.s.kyber.keys.remove(&id);
    }

    /// Forgets used one-time prekeys older than [grace_secs].
    #[wasm_bindgen(js_name = dropOldUsedPreKeys)]
    pub fn drop_old_used_pre_keys(&mut self, now_secs: f64, grace_secs: f64) -> bool {
        let (now, grace) = (now_secs as u64, grace_secs as u64);
        let old: Vec<u32> = self.s.pre.used.iter().filter(|(_, t)| now.saturating_sub(**t) > grace).map(|(id, _)| *id).collect();
        for id in &old {
            self.s.pre.keys.remove(id);
            self.s.pre.used.remove(id);
        }
        !old.is_empty()
    }

    // ---- other people's identities

    /// Their trusted ratchet identity (serialized IdentityKey), if any.
    pub fn trusted(&self, name: &str) -> Option<Vec<u8>> {
        self.s.ids.trusted.get(name).and_then(|s| dec(s).ok())
    }

    #[wasm_bindgen(js_name = setTrusted)]
    pub fn set_trusted(&mut self, name: &str, identity: Option<Vec<u8>>) -> Result<(), JsError> {
        match identity {
            Some(k) => {
                IdentityKey::decode(&k).map_err(js)?;
                self.s.ids.trusted.insert(name.to_string(), enc(&k));
            }
            None => {
                self.s.ids.trusted.remove(name);
            }
        }
        Ok(())
    }

    /// JSON array of everyone with a trusted identity.
    #[wasm_bindgen(js_name = trustedPeers)]
    pub fn trusted_peers(&self) -> String {
        Value::Array(self.s.ids.trusted.keys().map(|k| Value::String(k.clone())).collect()).to_string()
    }

    // ---- sessions

    /// Whether a session with that device can send now (Android: containsSession).
    #[wasm_bindgen(js_name = hasSession)]
    pub fn has_session(&self, name: &str, device: u32, now_ms: f64) -> Result<bool, JsError> {
        let a = address(name, device)?;
        let Some(s) = self.s.sessions.map.get(&session_key(&a)) else { return Ok(false) };
        let r = SessionRecord::deserialize(&dec(s).map_err(js)?).map_err(js)?;
        r.has_usable_sender_chain(time(now_ms), SessionUsabilityRequirements::NotStale).map_err(js)
    }

    /// Devices of [name] we have a session with.
    #[wasm_bindgen(js_name = sessionDevices)]
    pub fn session_devices(&self, name: &str) -> Vec<u32> {
        let prefix = format!("{name}.");
        self.s.sessions.map.keys().filter_map(|k| k.strip_prefix(&prefix)?.parse().ok()).collect()
    }

    #[wasm_bindgen(js_name = deleteSession)]
    pub fn delete_session(&mut self, name: &str, device: u32) -> Result<(), JsError> {
        self.s.sessions.map.remove(&session_key(&address(name, device)?));
        Ok(())
    }

    #[wasm_bindgen(js_name = deleteAllSessions)]
    pub fn delete_all_sessions(&mut self, name: &str) {
        let prefix = format!("{name}.");
        self.s.sessions.map.retain(|k, _| !k.starts_with(&prefix));
    }

    /// Starts a session from a bundle body (Android's JSON: reg, ik, spk, kpk) plus the chosen
    /// one-time prekey as "pick": {"id","k"} or null.
    #[wasm_bindgen(js_name = processBundle)]
    pub fn process_bundle(&mut self, name: &str, device: u32, bundle_json: &str, now_ms: f64) -> Result<(), JsError> {
        let b: Value = serde_json::from_str(bundle_json).map_err(js)?;
        let spk = field(&b, "spk")?;
        let kpk = field(&b, "kpk")?;
        let pre = match b.get("pick").filter(|p| !p.is_null()) {
            Some(p) => Some((PreKeyId::from(num(p, "id")?), PublicKey::deserialize(&bytes(p, "k")?).map_err(js)?)),
            None => None,
        };
        let a = address(name, device)?;
        let bundle = PreKeyBundle::new(
            b.get("reg").and_then(Value::as_u64).unwrap_or(0) as u32,
            a.device_id(),
            pre,
            SignedPreKeyId::from(num(spk, "id")?),
            PublicKey::deserialize(&bytes(spk, "k")?).map_err(js)?,
            bytes(spk, "s")?,
            KyberPreKeyId::from(num(kpk, "id")?),
            kem::PublicKey::deserialize(&bytes(kpk, "k")?).map_err(js)?,
            bytes(kpk, "s")?,
            IdentityKey::decode(&bytes(&b, "ik")?).map_err(js)?,
        )
        .map_err(js)?;
        let State { ids, sessions, .. } = &mut self.s;
        ready(process_prekey_bundle(&a, sessions, ids, &bundle, time(now_ms), &mut rng())).map_err(js)
    }

    /// Encrypts for one device. Returns {"type": "prekey" | "msg", "c": base64}.
    pub fn encrypt(&mut self, name: &str, device: u32, plain: &[u8], now_ms: f64) -> Result<String, JsError> {
        let a = address(name, device)?;
        let State { ids, sessions, .. } = &mut self.s;
        let ct = ready(message_encrypt(plain, &a, sessions, ids, time(now_ms), &mut rng())).map_err(js)?;
        let kind = if ct.message_type() == CiphertextMessageType::PreKey { "prekey" } else { "msg" };
        Ok(json!({"type": kind, "c": enc(ct.serialize())}).to_string())
    }

    /// The sender's identity inside a first ("prekey") message, to check before opening it.
    #[wasm_bindgen(js_name = prekeyMessageIdentity)]
    pub fn prekey_message_identity(message: &[u8]) -> Result<Vec<u8>, JsError> {
        let m = PreKeySignalMessage::try_from(message).map_err(js)?;
        Ok(m.identity_key().serialize().into_vec())
    }

    /// Opens a message from one device. `kind` is "prekey" or "msg". A message seen before
    /// fails with the error message "duplicate".
    pub fn decrypt(&mut self, name: &str, device: u32, kind: &str, message: &[u8]) -> Result<Vec<u8>, JsError> {
        let a = address(name, device)?;
        let State { ids, pre, signed, kyber, sessions } = &mut self.s;
        let r = if kind == "prekey" {
            let m = PreKeySignalMessage::try_from(message).map_err(js)?;
            ready(message_decrypt_prekey(&m, &a, sessions, ids, pre, signed, kyber, &mut rng()))
        } else {
            let m = SignalMessage::try_from(message).map_err(js)?;
            ready(message_decrypt_signal(&m, &a, sessions, ids, &mut rng()))
        };
        r.map_err(|e| match e {
            SignalProtocolError::DuplicatedMessage(..) => JsError::new("duplicate"),
            other => js(other),
        })
    }
}
