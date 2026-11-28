import 'fake-indexeddb/auto';
import { readFileSync } from 'node:fs';
import { beforeAll, describe, expect, it } from 'vitest';
import { getEventHash } from 'nostr-tools/pure';
import { schnorr } from '@noble/curves/secp256k1.js';
import { loadSignalSync, SignalStore } from '../src/core/signal';
import { Ratchet, RatchetState, pad, unpad } from '../src/core/ratchet';
import { Kinds, computeId, isValid, publicKeyOf, sign } from '../src/core/event';
import { rumor, unwrap, wrap } from '../src/core/giftwrap';
import { safetyCode } from '../src/core/safetycode';
import { parseLink } from '../src/core/link';
import { Vault } from '../src/core/vault';
import { b64url } from '../src/core/bytes';
import { nip19 } from 'nostr-tools';

beforeAll(() => {
  loadSignalSync(readFileSync(new URL('../src/wasm/pkg-web/amend_signal_wasm_bg.wasm', import.meta.url)));
});

function device(secret: Uint8Array, identity: Uint8Array, created = 1_700_000_000) {
  const me = publicKeyOf(secret);
  const state: RatchetState = Ratchet.createState(identity, created);
  let saved = 0;
  const r = new Ratchet(me, SignalStore.load(state.signal), state, () => { saved++; });
  r.maintain();
  return { me, secret, r, saves: () => saved };
}

describe('events', () => {
  it('computes ids like NIP-01 for ordinary text', () => {
    const pk = publicKeyOf(schnorr.utils.randomSecretKey());
    const ev = { pubkey: pk, created_at: 1700000000, kind: 14, tags: [['p', pk], ['e', 'x']], content: 'হ্যালো "world"\n\ttab 🌱' };
    expect(computeId(ev.pubkey, ev.created_at, ev.kind, ev.tags, ev.content)).toBe(getEventHash(ev));
  });

  it('signs and verifies', () => {
    const ev = sign(schnorr.utils.randomSecretKey(), 1, 'hi');
    expect(isValid(ev)).toBe(true);
    expect(isValid({ ...ev, content: 'hj' })).toBe(false);
  });
});

describe('gift wraps', () => {
  it('round-trips and rejects a forged author', () => {
    const a = schnorr.utils.randomSecretKey();
    const b = schnorr.utils.randomSecretKey();
    const r = rumor(publicKeyOf(a), Kinds.CHAT_MESSAGE, 'hello', [['p', publicKeyOf(b)]]);
    const w = wrap(r, a, publicKeyOf(b));
    expect(unwrap(w, b).content).toBe('hello');
    expect(w.created_at).toBeLessThanOrEqual(Math.floor(Date.now() / 1000));
    const forged = rumor(publicKeyOf(b), Kinds.CHAT_MESSAGE, 'not me', []);
    expect(() => wrap(forged, a, publicKeyOf(b))).toThrow();
  });
});

describe('protected chats (two web devices)', () => {
  it('first message, reply, mailboxes and the security code', () => {
    const aSecret = schnorr.utils.randomSecretKey();
    const bSecret = schnorr.utils.randomSecretKey();
    const A = device(aSecret, SignalStore.generateIdentity());
    const B = device(bSecret, SignalStore.generateIdentity());

    expect(B.r.acceptBundle(A.r.ownBundle(aSecret)).kind).toBe('firstSeen');
    expect(B.r.canReach(A.me)).toBe(true);
    expect(B.r.isPinned(A.me)).toBe(true);

    // B → A: a first (prekey) message to A's npub
    const inner = rumor(B.me, Kinds.CHAT_MESSAGE, 'first 🌱', [['p', A.me]]);
    const envs = B.r.encrypt(A.me, inner);
    expect(envs).toHaveLength(1);
    expect(envs[0].tags.find((t) => t[0] === 'type')?.[1]).toBe('prekey');
    const opened = A.r.decrypt(unwrap(wrap(envs[0], bSecret, A.me), aSecret));
    expect(opened.kind).toBe('message');
    if (opened.kind === 'message') expect(opened.inner.content).toBe('first 🌱');
    A.r.commit();
    expect(A.r.isPinned(B.me)).toBe(true);

    // A answers: a normal message; A has B's identity now, so the mailbox keys agree
    A.r.acceptBundle(B.r.ownBundle(bSecret));
    const reply = A.r.encrypt(B.me, rumor(A.me, Kinds.CHAT_MESSAGE, 'reply', [['p', B.me]]))[0];
    expect(reply.tags.find((t) => t[0] === 'type')?.[1]).toBe('msg');
    const epoch = A.r.epochOf(Math.floor(Date.now() / 1000));
    expect(A.r.mailboxKey(B.me, B.me, epoch)!.pub).toBe(B.r.mailboxKey(A.me, B.me, epoch)!.pub);
    expect(A.r.mailboxReady(B.me, reply)).toBe(true);
    const box = A.r.mailboxFor(B.me)!;
    const mine = B.r.myMailboxes(null);
    expect(mine.has(box)).toBe(true);
    const viaBox = unwrap(wrap(reply, aSecret, box), mine.get(box)![1]);
    const o2 = B.r.decrypt(viaBox);
    expect(o2.kind === 'message' && o2.inner.content).toBe('reply');

    // a message seen again is ignored
    expect(B.r.decrypt(viaBox).kind).toBe('ignore');

    // both sides get the same 60-digit code, and it covers the ratchet identities
    const codeA = safetyCode(A.me, B.me, A.r.ownIdentity(), A.r.trustedIdentityOf(B.me));
    const codeB = safetyCode(B.me, A.me, B.r.ownIdentity(), B.r.trustedIdentityOf(A.me));
    expect(codeA).toBe(codeB);
    expect(codeA).not.toBe(safetyCode(A.me, B.me));
    expect(codeA.split(' ')).toHaveLength(12);
  });

  it('a stolen nsec alone cannot add a device (bundle signed by another identity)', () => {
    const aSecret = schnorr.utils.randomSecretKey();
    const A = device(aSecret, SignalStore.generateIdentity());
    const B = device(schnorr.utils.randomSecretKey(), SignalStore.generateIdentity());
    B.r.acceptBundle(A.r.ownBundle(aSecret));
    const thief = device(aSecret, SignalStore.generateIdentity());
    expect(B.r.acceptBundle(thief.r.ownBundle(aSecret)).kind).toBe('identityChanged');
    // ...which is visible (a security code change), never silent
  });

  it('a second device of the same account shares the identity', () => {
    const aSecret = schnorr.utils.randomSecretKey();
    const identity = SignalStore.generateIdentity();
    const phone = device(aSecret, identity);
    const web = device(aSecret, identity);
    expect(phone.r.acceptBundle(web.r.ownBundle(aSecret)).kind).not.toBe('ownConflict');
    expect(phone.r.canReach(phone.me)).toBe(true);
  });
});

describe('padding', () => {
  it('pads to 160-byte blocks and back', () => {
    for (const n of [0, 1, 159, 160, 500]) {
      const m = new Uint8Array(n).fill(7);
      const p = pad(m);
      expect(p.length % 160).toBe(0);
      expect(unpad(p)).toEqual(m);
    }
  });
});

describe('link code', () => {
  it('reads the phone link code', () => {
    const sk = schnorr.utils.randomSecretKey();
    const id = SignalStore.generateIdentity();
    const code = parseLink(`amend-link:${nip19.nsecEncode(sk)}#fs=${b64url(id)}.1700000000`);
    expect(code.secretKey).toEqual(sk);
    expect(code.identity).toEqual(id);
    expect(code.identityCreated).toBe(1700000000);
    expect(() => parseLink('hello')).toThrow();
  });
});

describe('vault', () => {
  it('encrypts records and refuses a wrong password', async () => {
    const v = await Vault.create('correct horse battery');
    await v.put('x', { a: 1 });
    expect(await v.get('x')).toEqual({ a: 1 });
    v.lock();
    await expect(Vault.unlock('wrong password!')).rejects.toThrow('Wrong password.');
    const v2 = await Vault.unlock('correct horse battery');
    expect(await v2.get('x')).toEqual({ a: 1 });
    v2.lock();
  }, 60_000);
});
