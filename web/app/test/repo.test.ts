// Two amend Web users over an in-process relay: protected chat both ways, requests, and a
// reload (lock, unlock) in the middle of the conversation. No network is used.
import 'fake-indexeddb/auto';
import { readFileSync } from 'node:fs';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { nip19 } from 'nostr-tools';
import { schnorr } from '@noble/curves/secp256k1.js';
import { loadSignalSync, SignalStore } from '../src/core/signal';
import { NostrEvent, publicKeyOf } from '../src/core/event';
import { Repo } from '../src/core/repo';
import { Vault, useDatabase } from '../src/core/vault';
import { parseLink } from '../src/core/link';
import { b64url } from '../src/core/bytes';

// ---- an in-memory relay hub, reached through a fake WebSocket
const stored: NostrEvent[] = [];
const sockets = new Set<FakeSocket>();

function matches(ev: NostrEvent, f: Record<string, unknown>): boolean {
  if (Array.isArray(f.kinds) && !f.kinds.includes(ev.kind)) return false;
  if (Array.isArray(f.authors) && !f.authors.includes(ev.pubkey)) return false;
  if (Array.isArray(f['#p']) && !ev.tags.some((t) => t[0] === 'p' && (f['#p'] as string[]).includes(t[1]))) return false;
  if (typeof f.since === 'number' && ev.created_at < f.since) return false;
  return true;
}

class FakeSocket {
  static CONNECTING = 0; static OPEN = 1; static CLOSING = 2; static CLOSED = 3;
  readyState = 0;
  onopen: (() => void) | null = null;
  onmessage: ((m: { data: string }) => void) | null = null;
  onclose: (() => void) | null = null;
  onerror: (() => void) | null = null;
  subs = new Map<string, Record<string, unknown>[]>();
  constructor(readonly url: string) {
    sockets.add(this);
    setTimeout(() => { this.readyState = 1; this.onopen?.(); }, 1);
  }
  private out(msg: unknown[]) { setTimeout(() => { if (this.readyState === 1) this.onmessage?.({ data: JSON.stringify(msg) }); }, 1); }
  send(data: string) {
    const msg = JSON.parse(data);
    if (msg[0] === 'REQ') {
      const [, id, ...filters] = msg;
      this.subs.set(id, filters);
      for (const ev of stored) if (filters.some((f: Record<string, unknown>) => matches(ev, f))) this.out(['EVENT', id, ev]);
      this.out(['EOSE', id]);
    } else if (msg[0] === 'CLOSE') {
      this.subs.delete(msg[1]);
    } else if (msg[0] === 'EVENT') {
      const ev: NostrEvent = msg[1];
      if (!stored.some((e) => e.id === ev.id)) {
        if (ev.kind === 30443) {
          const d = ev.tags.find((t) => t[0] === 'd')?.[1];
          for (let i = stored.length - 1; i >= 0; i--) {
            const o = stored[i];
            if (o.kind === 30443 && o.pubkey === ev.pubkey && o.tags.find((t) => t[0] === 'd')?.[1] === d) stored.splice(i, 1);
          }
        }
        stored.push(ev);
        for (const s of sockets) for (const [id, fs] of s.subs) if (fs.some((f) => matches(ev, f))) s.out(['EVENT', id, ev]);
      }
      this.out(['OK', ev.id, true, '']);
    }
  }
  close() { this.readyState = 3; sockets.delete(this); setTimeout(() => this.onclose?.(), 1); }
}

const wait = async (cond: () => boolean, what: string, ms = 8000) => {
  const end = Date.now() + ms;
  while (!cond()) {
    if (Date.now() > end) throw new Error(`timed out: ${what}`);
    await new Promise((r) => setTimeout(r, 20));
  }
};

function linkCode(): string {
  const sk = schnorr.utils.randomSecretKey();
  return `amend-link:${nip19.nsecEncode(sk)}#fs=${b64url(SignalStore.generateIdentity())}.1700000000`;
}

const PW = 'correct horse battery';
const repos: Repo[] = [];

async function user(db: string, code: string): Promise<{ repo: Repo; vault: Vault }> {
  useDatabase(db);
  const vault = await Vault.create(PW);
  const repo = await Repo.link(vault, parseLink(code));
  repo.start();
  repos.push(repo);
  return { repo, vault };
}

const texts = (r: Repo, peer: string) => (r.chats.get(peer) ?? []).filter((m) => m.type === 'text').map((m) => m.text);

beforeAll(() => {
  loadSignalSync(readFileSync(new URL('../src/wasm/pkg-web/amend_signal_wasm_bg.wasm', import.meta.url)));
  (globalThis as unknown as { WebSocket: unknown }).WebSocket = FakeSocket;
});

afterAll(() => { for (const r of repos) r.stop(); });

describe('two amend Web users over a relay', () => {
  it('chat with full protection, accept a request, survive a reload', async () => {
    const codeA = linkCode();
    const codeB = linkCode();
    const a = await user('amend-test-a', codeA);
    const b = await user('amend-test-b', codeB);
    const pubA = publicKeyOf(parseLink(codeA).secretKey);
    const pubB = publicKeyOf(parseLink(codeB).secretKey);

    // A opens a chat with B and waits for B's protection keys (bundle) to arrive
    a.repo.startChat(nip19.npubEncode(pubB), (s) => { const d = nip19.decode(s); return d.type === 'npub' ? d.data : null; });
    await wait(() => a.repo.protectionOf(pubB) === 'full', "A gets B's bundle");

    await a.repo.sendText(pubB, 'hello B 🌱');
    expect(a.repo.chats.get(pubB)!.at(-1)!.status).toBe('sent');
    await wait(() => texts(b.repo, pubA).includes('hello B 🌱'), 'B receives');
    const got = b.repo.chats.get(pubA)!.find((m) => m.text === 'hello B 🌱')!;
    expect(got.secure).toBe(true);
    expect(b.repo.isAccepted(pubA)).toBe(false); // a message request

    b.repo.accept(pubA);
    await b.repo.sendText(pubA, 'hi A');
    await wait(() => texts(a.repo, pubB).includes('hi A'), 'A receives the reply');
    // as on Android, a request gets no receipts; once accepted, opening the chat says "seen"
    await b.repo.markSeen(pubA);
    await wait(() => a.repo.chats.get(pubB)!.find((m) => m.text === 'hello B 🌱')!.status === 'seen', 'A sees "seen"');

    // A locks and opens again: the ratchet must have been saved in order
    await a.repo.close();
    a.vault.lock();
    useDatabase('amend-test-a');
    const vault2 = await Vault.unlock(PW);
    const a2 = await Repo.open(vault2);
    a2.start();
    repos.push(a2);
    expect(texts(a2, pubB)).toEqual(['hello B 🌱', 'hi A']);

    await b.repo.sendText(pubA, 'after your reload');
    await wait(() => texts(a2, pubB).includes('after your reload'), 'A (reopened) receives');
    await a2.sendText(pubB, 'still here');
    await wait(() => texts(b.repo, pubA).includes('still here'), 'B receives from the reopened A');

    // edits and unsend reach the other side
    const mine = a2.chats.get(pubB)!.find((m) => m.text === 'still here')!;
    await a2.edit(pubB, mine.id, 'still here, edited');
    await wait(() => texts(b.repo, pubA).includes('still here, edited'), 'B sees the edit');
    await a2.unsend(pubB, mine.id);
    await wait(() => b.repo.chats.get(pubA)!.some((m) => m.id === mine.id && m.type === 'unsent'), 'B sees the unsend');

    // the protected messages went to mailboxes once both sides had written
    const toMailbox = stored.filter((e) => e.kind === 1059 && !e.tags.some((t) => t[0] === 'p' && (t[1] === pubA || t[1] === pubB)));
    expect(toMailbox.length).toBeGreaterThan(0);
  }, 60_000);
});
