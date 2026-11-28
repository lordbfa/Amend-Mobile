// Forward-secret chats: the Signal Protocol (PQXDH + Double Ratchet) inside NIP-17.
// A line-by-line port of the Android app's core/ratchet/Ratchet.kt (see docs/RATCHET.md); the
// two must stay byte-compatible (checked by web/interop against the real Android code).
import { extract, expand } from '@noble/hashes/hkdf.js';
import { sha256 } from '@noble/hashes/sha2.js';
import { secp256k1 } from '@noble/curves/secp256k1.js';
import { SignalStore } from './signal';
import { Kinds, NostrEvent, firstTag, fromJson, isValid, publicKeyOf, sign, toJson, unsigned } from './event';
import { b64, fromUtf8, randomInt, unb64, utf8 } from './bytes';

export const BUNDLE_DOMAIN = 'amend-ratchet-bundle-v1';
export const ONE_TIME_PREKEYS = 20;
export const SIGNED_PREKEY_DAYS = 7;
export const KYBER_PREKEY_DAYS = 30;
export const REPUBLISH_DAYS = 6;
export const BUNDLE_LIFETIME_DAYS = 45;
export const RESET_INTERVAL_SECS = 3600;
export const RETIRE_MIN_IDENTITY_AGE_SECS = 7 * 86400;
export const MAILBOX_DOMAIN = 'amend-mailbox-v1';
export const MAILBOX_VERSION = 1;
export const MAILBOX_EPOCH_SECS = 7 * 86400;
export const MAX_MAILBOX_EPOCHS = 8;
export const USED_PREKEY_GRACE_SECS = 72 * 3600;
const BLOCK = 160;

/** Pads to a multiple of 160 bytes (0x80 then zeros) so lengths say little. */
export function pad(m: Uint8Array): Uint8Array {
  const size = Math.ceil((m.length + 1) / BLOCK) * BLOCK;
  const out = new Uint8Array(size);
  out.set(m);
  out[m.length] = 0x80;
  return out;
}

export function unpad(p: Uint8Array): Uint8Array {
  let i = p.length - 1;
  while (i >= 0 && p[i] === 0) i--;
  if (i < 0 || p[i] !== 0x80) throw new Error('bad padding');
  return p.slice(0, i);
}

/** Everything this device keeps about protected chats (saved, encrypted, by the caller). */
export interface RatchetState {
  /** SignalStore.save() */
  signal: string;
  deviceId: number;
  /** when the account's ratchet identity was made (seconds), shared by all its devices */
  identityCreated: number;
  /** the same bookkeeping Android keeps in RatchetStore.extra */
  extra: Record<string, string>;
}

export type BundleResult =
  | { kind: 'accepted' }
  | { kind: 'identityChanged' }
  | { kind: 'retired' }
  | { kind: 'rejected'; why: string }
  | { kind: 'firstSeen' }
  | { kind: 'ownConflict' };

export type Opened =
  | { kind: 'message'; inner: NostrEvent; identityChanged: boolean }
  | { kind: 'ignore' }
  | { kind: 'failed'; why: string };

interface Bundle {
  v?: number; ik: string; ikt?: number; reg?: number; t?: number;
  spk?: { id: number; k: string; s: string };
  kpk?: { id: number; k: string; s: string };
  pk?: { id: number; k: string }[];
  mb?: number;
  retired?: boolean;
}

const num = (v: unknown): number | undefined => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);

export class Ratchet {
  /** True once a bundle should go out again. */
  bundleStale = true;

  constructor(
    private readonly me: string,
    readonly store: SignalStore,
    readonly state: RatchetState,
    /** saves [state] (with store.save()) durably */
    private readonly persist: (s: RatchetState) => void,
    private readonly now: () => number = () => Math.floor(Date.now() / 1000),
  ) {}

  /** A brand-new device for an account whose identity is [identity] (from the link code). */
  static createState(identity: Uint8Array, identityCreated: number): RatchetState {
    const store = new SignalStore(identity, 1 + randomInt(16380));
    const s = store.save();
    store.free();
    return { signal: s, deviceId: 1 + randomInt(127), identityCreated, extra: {} };
  }

  get deviceId(): number { return this.state.deviceId; }
  get identityConflict(): boolean { return this.state.extra.conflict === '1'; }

  commit(): void {
    this.state.signal = this.store.save();
    this.persist(this.state);
  }

  private get extra() { return this.state.extra; }
  private nowMs(): number { return this.now() * 1000; }

  // ------------------------------------------------------------------ own keys

  /** Makes or rotates this device's prekeys. Returns true if the bundle changed. */
  maintain(): boolean {
    const t = this.now();
    let changed = false;
    this.store.setNow(t);
    const spks = (JSON.parse(this.store.signedPreKeys()) as { id: number; t: number }[]).sort((a, b) => b.t - a.t);
    if (spks.length === 0 || t - spks[0].t / 1000 > SIGNED_PREKEY_DAYS * 86400) {
      const newId = (Math.max(0, ...spks.map((k) => k.id)) % 0xffffff) + 1;
      this.store.newSignedPreKey(newId, t * 1000);
      changed = true;
    }
    // keep the newest three: a message made from a slightly old bundle still opens
    (JSON.parse(this.store.signedPreKeys()) as { id: number; t: number }[]).sort((a, b) => b.t - a.t).slice(3).forEach((k) => this.store.removeSignedPreKey(k.id));
    const kpks = (JSON.parse(this.store.kyberPreKeys()) as { id: number; t: number }[]).sort((a, b) => b.t - a.t);
    if (kpks.length === 0 || t - kpks[0].t / 1000 > KYBER_PREKEY_DAYS * 86400) {
      const newId = (Math.max(0, ...kpks.map((k) => k.id)) % 0xffffff) + 1;
      this.store.newKyberPreKey(newId, t * 1000);
      changed = true;
    }
    (JSON.parse(this.store.kyberPreKeys()) as { id: number; t: number }[]).sort((a, b) => b.t - a.t).slice(3).forEach((k) => this.store.removeKyberPreKey(k.id));
    this.store.dropOldUsedPreKeys(t, USED_PREKEY_GRACE_SECS);
    const fresh = (JSON.parse(this.store.freshPreKeys()) as unknown[]).length;
    if (fresh < ONE_TIME_PREKEYS) {
      let next = this.store.maxPreKeyId();
      for (let i = 0; i < ONE_TIME_PREKEYS - fresh; i++) {
        next = (next % 0xffffff) + 1;
        this.store.newPreKey(next);
      }
      changed = true;
    }
    const lastPublished = Number(this.extra.published ?? 0) || 0;
    if (changed || t - lastPublished > REPUBLISH_DAYS * 86400) this.bundleStale = true;
    this.commit();
    return changed;
  }

  private bodyMessage(npub: string, device: number, body: string): Uint8Array {
    return utf8(`${BUNDLE_DOMAIN}\n${npub}\n${device}\n${body}`);
  }

  /** This device's prekey bundle, signed with the nsec and (inside) with the ratchet identity. */
  ownBundle(secretKey: Uint8Array): NostrEvent {
    const t = this.now();
    const spk = (JSON.parse(this.store.signedPreKeys()) as { id: number; k: string; s: string; t: number }[]).sort((a, b) => b.t - a.t)[0];
    const kpk = (JSON.parse(this.store.kyberPreKeys()) as { id: number; k: string; s: string; t: number }[]).sort((a, b) => b.t - a.t)[0];
    if (!spk || !kpk) throw new Error('call maintain() first');
    const body = JSON.stringify({
      v: 1, ik: b64(this.store.identityPublic()), ikt: this.state.identityCreated,
      reg: this.store.registrationId(), t,
      spk: { id: spk.id, k: spk.k, s: spk.s },
      kpk: { id: kpk.id, k: kpk.k, s: kpk.s },
      pk: JSON.parse(this.store.freshPreKeys()),
      // this device reads mailboxes (see mailboxKey)
      mb: MAILBOX_VERSION,
    });
    return this.signedBundle(secretKey, body, t);
  }

  /** Tells contacts this device no longer takes protected messages (removed). */
  retiredBundle(secretKey: Uint8Array): NostrEvent {
    const t = this.now();
    const body = JSON.stringify({ v: 1, ik: b64(this.store.identityPublic()), ikt: this.state.identityCreated, t, retired: true });
    return this.signedBundle(secretKey, body, t);
  }

  private signedBundle(secretKey: Uint8Array, body: string, t: number): NostrEvent {
    const sig = this.store.sign(this.bodyMessage(publicKeyOf(secretKey), this.state.deviceId, body));
    return sign(secretKey, Kinds.PREKEY_BUNDLE, JSON.stringify({ body, isig: b64(sig) }), [
      ['d', String(this.state.deviceId)],
      ['expiration', String(t + BUNDLE_LIFETIME_DAYS * 86400)],
    ], t);
  }

  /** Called once the bundle from [ownBundle] has reached a relay. */
  bundlePublished(): void {
    this.extra.published = String(this.now());
    this.commit();
    this.bundleStale = false;
  }

  // ------------------------------------------------------------------ other people's bundles

  /** Checks a kind-30443 bundle event (its Nostr id and signature already verified) and keeps it. */
  acceptBundle(ev: NostrEvent): BundleResult {
    if (ev.kind !== Kinds.PREKEY_BUNDLE) return { kind: 'rejected', why: 'kind' };
    const npub = ev.pubkey;
    const device = Number(firstTag(ev, 'd'));
    if (!Number.isInteger(device) || device < 1 || device > 127) return { kind: 'rejected', why: 'device id' };
    const exp = Number(firstTag(ev, 'expiration'));
    if (firstTag(ev, 'expiration') !== undefined && Number.isFinite(exp) && exp < this.now()) return { kind: 'rejected', why: 'expired' };
    let outer: { body?: unknown; isig?: unknown };
    try { outer = JSON.parse(ev.content); } catch { return { kind: 'rejected', why: 'content' }; }
    if (typeof outer.body !== 'string') return { kind: 'rejected', why: 'body' };
    const body = outer.body;
    let isig: Uint8Array;
    try { isig = unb64(String(outer.isig)); } catch { return { kind: 'rejected', why: 'isig' }; }
    let b: Bundle;
    try { b = JSON.parse(body); } catch { return { kind: 'rejected', why: 'body json' }; }
    let ik: Uint8Array;
    try { ik = unb64(String(b.ik)); } catch { return { kind: 'rejected', why: 'identity key' }; }
    if (!SignalStore.verify(ik, this.bodyMessage(npub, device, body), isig)) return { kind: 'rejected', why: 'identity signature' };
    const bt = num(b.t) ?? ev.created_at;
    const retired = b.retired === true;
    const cacheKey = `b:${npub}:${device}`;
    // never go back to an older bundle for the same device
    const cached = this.extra[cacheKey];
    if (cached) {
      try { const ct = num(JSON.parse(cached).t); if (ct !== undefined && bt < ct) return { kind: 'rejected', why: 'older' }; } catch { /* ignore */ }
    }
    const ikB64 = b64(ik);

    if (npub === this.me) {
      const mine = b64(this.store.identityPublic());
      if (ikB64 !== mine) {
        // never switch anything off because of it: anyone with the nsec could publish this
        if (!retired) { this.extra.conflict = '1'; this.commit(); }
        return { kind: 'ownConflict' };
      }
      if (device === this.state.deviceId) {
        // my own bundle echoed back, or another device of mine picked the same device id
        if (num(b.reg) !== this.store.registrationId() && !retired) {
          this.state.deviceId = this.freeDeviceId(npub);
          this.bundleStale = true;
          this.commit();
        }
        return { kind: 'rejected', why: 'own device' };
      }
    }

    let result: BundleResult = { kind: 'accepted' };
    const trusted = this.trustedB64(npub);
    if (npub !== this.me && trusted !== undefined && trusted !== ikB64) {
      if (retired) return { kind: 'rejected', why: 'retired by another identity' };
      // they restored from their backup key or reinstalled: a new identity, visibly
      this.store.setTrusted(npub, ik);
      this.extra[`trustedAt:${npub}`] = String(this.now());
      this.store.deleteAllSessions(npub);
      for (const k of Object.keys(this.extra)) if (k.startsWith(`b:${npub}:`)) delete this.extra[k];
      result = { kind: 'identityChanged' };
    } else if (npub !== this.me && trusted === undefined) {
      this.store.setTrusted(npub, ik);
      this.extra[`trustedAt:${npub}`] = String(this.now());
      result = { kind: 'firstSeen' };
    }
    if (retired) {
      delete this.extra[cacheKey];
      this.store.deleteSession(npub, device);
      // an identity less than a week old can't switch protection off ("new identity, then retire")
      const since = Number(this.extra[`trustedAt:${npub}`] ?? 0) || 0;
      if (this.devicesOf(npub).length === 0 && this.now() - since >= RETIRE_MIN_IDENTITY_AGE_SECS) delete this.extra[`pin:${npub}`];
      this.commit();
      return { kind: 'retired' };
    }
    this.extra[cacheKey] = body;
    this.extra[`pin:${npub}`] = '1';
    this.commit();
    return result;
  }

  private trustedB64(npub: string): string | undefined {
    const t = this.store.trusted(npub);
    return t ? b64(t) : undefined;
  }

  private freeDeviceId(npub: string): number {
    const taken = new Set([...this.devicesOf(npub), this.state.deviceId]);
    const free = [];
    for (let i = 1; i <= 127; i++) if (!taken.has(i)) free.push(i);
    return free.length ? free[randomInt(free.length)] : 1 + randomInt(127);
  }

  /** Devices of [npub] we can send to: from their bundles, plus any we already have a session with. */
  devicesOf(npub: string): number[] {
    const prefix = `b:${npub}:`;
    const fromBundles = Object.keys(this.extra).filter((k) => k.startsWith(prefix)).map((k) => Number(k.slice(prefix.length))).filter(Number.isInteger);
    const all = new Set([...fromBundles, ...Array.from(this.store.sessionDevices(npub))]);
    if (npub === this.me) all.delete(this.state.deviceId);
    return [...all].sort((a, b) => a - b);
  }

  /** [npub] has used protected messages: never fall back to plain NIP-17 quietly. */
  isPinned(npub: string): boolean { return this.extra[`pin:${npub}`] === '1'; }

  canReach(npub: string): boolean { return this.devicesOf(npub).length > 0; }

  trustedIdentityOf(npub: string): Uint8Array | undefined { return this.store.trusted(npub) ?? undefined; }

  ownIdentity(): Uint8Array { return this.store.identityPublic(); }

  // ------------------------------------------------------------------ encrypt / decrypt

  /** Encrypts [inner] (a rumor by me) for every device of [npub]: kind-1443 envelope rumors. Commits. */
  encrypt(npub: string, inner: NostrEvent): NostrEvent[] {
    if (inner.pubkey !== this.me) throw new Error('inner rumor must be mine');
    const plain = pad(utf8(toJson(inner, false)));
    const out: NostrEvent[] = [];
    for (const device of this.devicesOf(npub)) {
      try {
        if (!this.store.hasSession(npub, device, this.nowMs())) {
          const bundle = this.bundleFor(npub, device);
          if (!bundle) continue;
          this.store.processBundle(npub, device, bundle, this.nowMs());
        }
        const ct = JSON.parse(this.store.encrypt(npub, device, plain, this.nowMs())) as { type: string; c: string };
        out.push(unsigned(this.me, Kinds.RATCHET_MESSAGE, ct.c, [
          ['p', npub], ['device', String(device)], ['from', String(this.state.deviceId)], ['type', ct.type],
        ], inner.created_at));
      } catch {
        // a broken bundle or session for one device must not stop the others
        try { this.store.deleteSession(npub, device); } catch { /* ignore */ }
      }
    }
    this.commit();
    return out;
  }

  /** The bundle body for one device, with a one-time prekey picked at random. */
  private bundleFor(npub: string, device: number): string | null {
    const raw = this.extra[`b:${npub}:${device}`];
    if (!raw) return null;
    try {
      const b = JSON.parse(raw) as Bundle;
      const pks = Array.isArray(b.pk) ? b.pk : [];
      const pick = pks.length ? pks[randomInt(pks.length)] : null;
      return JSON.stringify({ reg: b.reg ?? 0, ik: b.ik, spk: b.spk, kpk: b.kpk, pick });
    } catch {
      return null;
    }
  }

  /**
   * Opens a kind-1443 envelope (already out of its gift wrap and seal, so its author is the
   * verified sender). Does not commit: call [commit] after the message has been saved.
   */
  decrypt(envelope: NostrEvent): Opened {
    if (envelope.kind !== Kinds.RATCHET_MESSAGE) return { kind: 'failed', why: 'kind' };
    const target = Number(firstTag(envelope, 'device'));
    if (!Number.isInteger(target)) return { kind: 'failed', why: 'no device' };
    if (target !== this.state.deviceId) return { kind: 'ignore' };
    if (firstTag(envelope, 'p') !== this.me) return { kind: 'ignore' };
    const from = Number(firstTag(envelope, 'from'));
    if (!Number.isInteger(from) || from < 1 || from > 127) return { kind: 'failed', why: 'no sender device' };
    const sender = envelope.pubkey;
    let bytes: Uint8Array;
    try { bytes = unb64(envelope.content); } catch { return { kind: 'failed', why: 'base64' }; }
    this.store.setNow(this.now());
    try {
      let changed = false;
      let plain: Uint8Array;
      if (firstTag(envelope, 'type') === 'prekey') {
        const theirs = b64(SignalStore.prekeyMessageIdentity(bytes));
        const trusted = this.trustedB64(sender);
        if (sender === this.me && theirs !== b64(this.store.identityPublic())) return { kind: 'failed', why: 'not my identity' };
        if (trusted === undefined && sender !== this.me) this.extra[`trustedAt:${sender}`] = String(this.now());
        if (trusted !== undefined && trusted !== theirs) {
          changed = true;
          this.extra[`trustedAt:${sender}`] = String(this.now());
          this.store.deleteAllSessions(sender);
          for (const k of Object.keys(this.extra)) if (k.startsWith(`b:${sender}:`)) delete this.extra[k];
        }
        plain = this.store.decrypt(sender, from, 'prekey', bytes);
        if (sender !== this.me) this.extra[`pin:${sender}`] = '1';
        // a one-time prekey was used: the next bundle leaves it out
        this.bundleStale = true;
      } else {
        plain = this.store.decrypt(sender, from, 'msg', bytes);
      }
      let inner: NostrEvent;
      try { inner = fromJson(fromUtf8(unpad(plain))); } catch { return { kind: 'failed', why: 'inner json' }; }
      // the sealed sender (who signed the seal) must be the author of what's inside
      if (inner.pubkey !== sender || !isValid(inner, false)) return { kind: 'failed', why: 'inner author' };
      return { kind: 'message', inner, identityChanged: changed };
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e);
      if (msg === 'duplicate') return { kind: 'ignore' };
      return { kind: 'failed', why: msg };
    }
  }

  /** Starts over with one device of [npub] after a message from it couldn't be opened (rate-limited). */
  resetSession(npub: string, device: number): boolean {
    const key = `reset:${npub}:${device}`;
    const last = Number(this.extra[key] ?? 0) || 0;
    if (this.now() - last < RESET_INTERVAL_SECS) return false;
    this.extra[key] = String(this.now());
    this.store.deleteSession(npub, device);
    this.commit();
    return true;
  }

  // ------------------------------------------------------------------ mailboxes

  epochOf(t: number): number { return Math.floor(t / MAILBOX_EPOCH_SECS); }

  /** The mailbox for messages to [recipient] in the chat with [pairWith] (either may be me) in [epoch]. */
  mailboxKey(pairWith: string, recipient: string, epoch: number): { secret: Uint8Array; pub: string } | null {
    const peer = pairWith === this.me ? this.store.identityPublic() : this.store.trusted(pairWith);
    if (!peer) return null;
    const shared = this.store.agree(peer);
    const prk = extract(sha256, shared, utf8(MAILBOX_DOMAIN));
    for (let counter = 0; counter < 16; counter++) {
      const sk = expand(sha256, prk, utf8(`${recipient}:${epoch}:${counter}`), 32);
      if (secp256k1.utils.isValidSecretKey(sk)) return { secret: sk, pub: publicKeyOf(sk) };
    }
    return null;
  }

  /** Only a normal ("msg") Signal message to a device whose bundle says it reads mailboxes. */
  mailboxReady(npub: string, envelope: NostrEvent): boolean {
    if (firstTag(envelope, 'type') !== 'msg') return false;
    const device = firstTag(envelope, 'device');
    const raw = this.extra[`b:${npub}:${device}`];
    if (!raw) return false;
    try { return (num(JSON.parse(raw).mb) ?? 0) >= MAILBOX_VERSION; } catch { return false; }
  }

  /** Where to send a protected message for [npub] now: their mailbox's public key. */
  mailboxFor(npub: string): string | null {
    return this.mailboxKey(npub, npub, this.epochOf(this.now()))?.pub ?? null;
  }

  /** Mailbox key → [peer, secret] for every known identity (and mine), [since]'s week to next week. */
  myMailboxes(since: number | null): Map<string, [string, Uint8Array]> {
    const nowEpoch = this.epochOf(this.now());
    const from = Math.max(this.epochOf(since ?? this.now() - 14 * 86400), nowEpoch - MAX_MAILBOX_EPOCHS);
    const out = new Map<string, [string, Uint8Array]>();
    const peers: string[] = [...(JSON.parse(this.store.trustedPeers()) as string[]), this.me];
    for (const peer of peers) {
      for (let e = from; e <= nowEpoch + 1; e++) {
        const k = this.mailboxKey(peer, this.me, e);
        if (k) out.set(k.pub, [peer, k.secret]);
      }
    }
    return out;
  }

  /** For "Link another device": the account identity. */
  exportIdentity(): [Uint8Array, number] {
    return [this.store.identitySerialized(), this.state.identityCreated];
  }
}
