// The WebAssembly side of the interop test: one command per run, with the store saved to a
// file between runs (so every step also checks that a saved store opens again).
// Usage: node peer.mjs <op> <state-file> [args...]  →  prints one JSON object.
import { readFileSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { SignalStore } = require(process.env.WASM_PKG ?? '../signal-wasm/pkg-node/amend_signal_wasm.js');

const [op, stateFile, ...args] = process.argv.slice(2);
const now = Date.now();
const load = () => SignalStore.load(readFileSync(stateFile, 'utf8'));
const save = (s) => writeFileSync(stateFile, s.save());
const b64 = (u8) => Buffer.from(u8).toString('base64');
const unb64 = (s) => new Uint8Array(Buffer.from(s, 'base64'));
const utf8 = (s) => new TextEncoder().encode(s);

let out;
switch (op) {
  case 'init': {
    // the same keys Android's Ratchet.maintain() makes, and its bundle body (ownBundle)
    const s = new SignalStore(SignalStore.generateIdentity(), Number(args[0]));
    s.setNow(now / 1000);
    const spk = JSON.parse(s.newSignedPreKey(1, now));
    const kpk = JSON.parse(s.newKyberPreKey(1, now));
    for (let i = 1; i <= 3; i++) s.newPreKey(i);
    out = { v: 1, ik: b64(s.identityPublic()), reg: s.registrationId(), t: Math.floor(now / 1000), spk, kpk, pk: JSON.parse(s.freshPreKeys()), mb: 1 };
    save(s);
    break;
  }
  case 'process': {
    const s = load();
    s.processBundle(args[0], Number(args[1]), readFileSync(args[2], 'utf8'), now);
    save(s);
    out = { ok: true, session: s.hasSession(args[0], Number(args[1]), now) };
    break;
  }
  case 'encrypt': {
    const s = load();
    out = JSON.parse(s.encrypt(args[0], Number(args[1]), utf8(args[2]), now));
    save(s);
    break;
  }
  case 'decrypt': {
    const s = load();
    s.setNow(now / 1000);
    try {
      out = { text: new TextDecoder().decode(s.decrypt(args[0], Number(args[1]), args[2], unb64(args[3]))) };
      save(s); // only after the message opened, as on Android
    } catch (e) {
      out = { error: String(e?.message ?? e) };
    }
    break;
  }
  case 'fresh': out = { pk: JSON.parse(load().freshPreKeys()) }; break;
  case 'identity': out = { ik: b64(load().identityPublic()) }; break;
  case 'trusted': out = { ik: b64(load().trusted(args[0]) ?? new Uint8Array()) }; break;
  case 'agree': out = { k: b64(load().agree(unb64(args[0]))) }; break;
  case 'sign': out = { s: b64(load().sign(utf8(args[0]))) }; break;
  case 'verify': out = { ok: SignalStore.verify(unb64(args[0]), utf8(args[1]), unb64(args[2])) }; break;
  case 'prekeyIdentity': out = { ik: b64(SignalStore.prekeyMessageIdentity(unb64(args[0]))) }; break;
  default: throw new Error(`unknown op ${op}`);
}
process.stdout.write(JSON.stringify(out));
