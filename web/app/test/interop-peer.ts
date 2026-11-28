// The web side of web/interop's AndroidInterop test: amend Web's real protocol code (Ratchet port,
// gift wraps, mailboxes, Messenger) driven one command at a time, its state saved to a file.
// Built with esbuild for Node in CI. Usage: node web-peer.mjs <op> <state-file> [args...]
import { readFileSync, writeFileSync } from 'node:fs';
import { loadSignalSync, SignalStore } from '../src/core/signal';
import { Ratchet, RatchetState } from '../src/core/ratchet';
import { Messenger } from '../src/core/protocol';
import { Kinds, NostrEvent, fromJson, isValid, toJson } from '../src/core/event';
import { rumor } from '../src/core/giftwrap';
import { safetyCode } from '../src/core/safetycode';
import { b64, unb64url, unhex } from '../src/core/bytes';
import { publicKeyOf } from '../src/core/event';

loadSignalSync(readFileSync(process.env.WASM_FILE!));

interface Saved { secret: string; state: RatchetState }

const [op, file, ...args] = process.argv.slice(2);
let saved: Saved | null = op === 'link' ? null : JSON.parse(readFileSync(file, 'utf8'));

function open(s: Saved) {
  const secret = unhex(s.secret);
  const me = publicKeyOf(secret);
  const ratchet = new Ratchet(me, SignalStore.load(s.state.signal), s.state, (st) => { s.state = st; });
  return { me, secret, ratchet, messenger: new Messenger(me, secret, ratchet) };
}

let out: unknown;
switch (op) {
  case 'link': {
    // a new device of the account in the phone's link code: nsec + #fs=<identity>.<created>
    saved = { secret: args[0], state: Ratchet.createState(unb64url(args[1]), Number(args[2])) };
    const { ratchet, secret } = open(saved);
    ratchet.maintain();
    out = JSON.parse(toJson(ratchet.ownBundle(secret)));
    break;
  }
  case 'bundle': {
    const { ratchet, secret } = open(saved!);
    out = JSON.parse(toJson(ratchet.ownBundle(secret)));
    break;
  }
  case 'accept': {
    const { ratchet } = open(saved!);
    const ev = fromJson(readFileSync(args[0], 'utf8'));
    out = { valid: isValid(ev), result: isValid(ev) ? ratchet.acceptBundle(ev).kind : 'invalid' };
    break;
  }
  case 'send': {
    const { me, messenger } = open(saved!);
    const r = rumor(me, Kinds.CHAT_MESSAGE, args[1], [['p', args[0]]]);
    const wraps = messenger.wrapsFor(r, args[0]).map((w) => JSON.parse(toJson(w)));
    const self = messenger.wrapsFor(r, me).map((w) => JSON.parse(toJson(w)));
    out = { rumor: r.id, wraps, self };
    break;
  }
  case 'open': {
    const { ratchet, messenger } = open(saved!);
    messenger.refreshMailboxes(null);
    const w: NostrEvent = fromJson(readFileSync(args[0], 'utf8'));
    if (!isValid(w)) { out = { kind: 'invalid' }; break; }
    const res = messenger.open(w);
    if (res.kind === 'rumor') {
      ratchet.commit();
      out = { kind: 'rumor', content: res.rumor.content, author: res.rumor.pubkey, secure: res.secure, id: res.rumor.id };
    } else out = { kind: res.kind };
    break;
  }
  case 'safety': {
    const { me, ratchet } = open(saved!);
    const theirs = ratchet.trustedIdentityOf(args[0]);
    out = { code: safetyCode(me, args[0], theirs ? ratchet.ownIdentity() : null, theirs ?? null) };
    break;
  }
  case 'identity': {
    const { ratchet } = open(saved!);
    out = { ik: b64(ratchet.ownIdentity()), device: ratchet.deviceId };
    break;
  }
  default:
    throw new Error(`unknown op ${op}`);
}
writeFileSync(file, JSON.stringify(saved));
process.stdout.write(JSON.stringify(out));
