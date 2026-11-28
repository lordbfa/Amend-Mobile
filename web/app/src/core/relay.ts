// Nostr relays over WebSocket: subscriptions, publishing with OK replies, NIP-42 login, and
// reconnecting with backoff. As the Android app's net/Relay.kt and RelayPool.kt.
import { NostrEvent, fromRelay } from './event';

export type Filter = Record<string, unknown>;

export interface PublishResult { url: string; accepted: boolean; message: string }

export type RelayState = 'connecting' | 'online' | 'offline';

export const DEFAULT_RELAYS = [
  'wss://nos.lol',
  'wss://relay.primal.net',
  'wss://nostr.mom',
  'wss://nostr-pub.wellorder.net',
  'wss://offchain.pub',
  'wss://auth.nostr1.com', // private-message inbox relay (NIP-42 auth)
];

/** Always TLS: a ws:// address becomes wss://. */
export function normalize(url: string): string {
  const u = url.trim();
  if (!u) return '';
  return ('wss://' + u.replace(/^wss?:\/\//, '')).replace(/\/+$/, '');
}

const MAX_MESSAGE_CHARS = 2_000_000;

export interface RelayHooks {
  onEvent(relay: string, sub: string, ev: NostrEvent): void;
  onEose(relay: string, sub: string): void;
  onState(relay: string, state: RelayState): void;
  /** Signs a NIP-42 login event (kind 22242) for [relay]. */
  auth(challenge: string, relay: string): NostrEvent | null;
}

export class Relay {
  private ws: WebSocket | null = null;
  private subs = new Map<string, Filter[]>();
  private pending = new Map<string, { json: string; done: (r: PublishResult) => void }>();
  private attempt = 0;
  private timer: ReturnType<typeof setTimeout> | null = null;
  private wanted = false;
  private authed = false;
  state: RelayState = 'offline';

  constructor(readonly url: string, private readonly hooks: RelayHooks) {}

  connect(): void {
    this.wanted = true;
    if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) return;
    this.setState('connecting');
    let ws: WebSocket;
    try {
      ws = new WebSocket(this.url);
    } catch {
      this.scheduleRetry();
      return;
    }
    this.ws = ws;
    ws.onopen = () => {
      this.attempt = 0;
      this.authed = false;
      this.setState('online');
      for (const [id, f] of this.subs) this.sendReq(id, f);
      for (const p of this.pending.values()) this.send(p.json);
    };
    ws.onmessage = (m) => this.handle(typeof m.data === 'string' ? m.data : '');
    ws.onclose = () => {
      if (this.ws === ws) this.ws = null;
      this.setState('offline');
      if (this.wanted) this.scheduleRetry();
    };
    ws.onerror = () => { /* onclose follows */ };
  }

  disconnect(): void {
    this.wanted = false;
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    this.ws?.close();
    this.ws = null;
    this.setState('offline');
  }

  /** Retries now instead of waiting (the network came back). */
  retryNow(): void {
    if (!this.wanted || this.state !== 'offline') return;
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    this.connect();
  }

  private scheduleRetry(): void {
    if (this.timer) return;
    const delay = Math.min(60_000, 1000 * 2 ** Math.min(this.attempt++, 6)) * (0.75 + Math.random() / 2);
    this.timer = setTimeout(() => { this.timer = null; if (this.wanted) this.connect(); }, delay);
  }

  private setState(s: RelayState): void {
    if (this.state === s) return;
    this.state = s;
    this.hooks.onState(this.url, s);
  }

  private send(json: string): void {
    if (this.ws?.readyState === WebSocket.OPEN) this.ws.send(json);
  }

  private sendReq(id: string, filters: Filter[]): void {
    this.send(JSON.stringify(['REQ', id, ...filters]));
  }

  subscribe(id: string, filters: Filter[]): void {
    this.subs.set(id, filters);
    this.sendReq(id, filters);
  }

  unsubscribe(id: string): void {
    if (this.subs.delete(id)) this.send(JSON.stringify(['CLOSE', id]));
  }

  publish(ev: NostrEvent, timeoutMs = 10_000): Promise<PublishResult> {
    const json = JSON.stringify(['EVENT', ev]);
    return new Promise((resolve) => {
      const done = (r: PublishResult) => {
        clearTimeout(t);
        this.pending.delete(ev.id);
        resolve(r);
      };
      const t = setTimeout(() => done({ url: this.url, accepted: false, message: 'timeout' }), timeoutMs);
      this.pending.set(ev.id, { json, done });
      this.send(json);
    });
  }

  private handle(text: string): void {
    if (!text || text.length > MAX_MESSAGE_CHARS) return;
    let msg: unknown[];
    try {
      msg = JSON.parse(text);
    } catch {
      return;
    }
    if (!Array.isArray(msg)) return;
    switch (msg[0]) {
      case 'EVENT': {
        const ev = fromRelay(msg[2]);
        if (ev && typeof msg[1] === 'string' && this.subs.has(msg[1])) this.hooks.onEvent(this.url, msg[1], ev);
        break;
      }
      case 'EOSE':
        if (typeof msg[1] === 'string') this.hooks.onEose(this.url, msg[1]);
        break;
      case 'OK': {
        const p = typeof msg[1] === 'string' ? this.pending.get(msg[1]) : undefined;
        if (!p) break;
        const message = String(msg[3] ?? '');
        if (msg[2] !== true && message.startsWith('auth-required') && !this.authed) break; // resent after login
        p.done({ url: this.url, accepted: msg[2] === true, message });
        break;
      }
      case 'AUTH': {
        if (typeof msg[1] !== 'string') break;
        const ev = this.hooks.auth(msg[1], this.url);
        if (!ev) break;
        this.send(JSON.stringify(['AUTH', ev]));
        this.authed = true;
        // ask again for what the relay refused before the login
        setTimeout(() => {
          for (const [id, f] of this.subs) this.sendReq(id, f);
          for (const p of this.pending.values()) this.send(p.json);
        }, 500);
        break;
      }
      case 'CLOSED':
        // "auth-required": answered by the AUTH flow above
        break;
    }
  }
}

/** Relays used together: publish to all, read from all. */
export class RelayPool {
  private relays = new Map<string, Relay>();
  private subs = new Map<string, Filter[]>();
  private online = false;

  constructor(private readonly hooks: RelayHooks) {}

  urls(): string[] { return [...this.relays.keys()].sort(); }

  states(): { url: string; state: RelayState }[] {
    return this.urls().map((url) => ({ url, state: this.relays.get(url)!.state }));
  }

  setRelays(urls: string[]): void {
    const wanted = new Set(urls.map(normalize).filter(Boolean));
    for (const [url, r] of this.relays) if (!wanted.has(url)) { r.disconnect(); this.relays.delete(url); }
    for (const url of wanted) {
      if (this.relays.has(url)) continue;
      const r = new Relay(url, this.hooks);
      for (const [id, f] of this.subs) r.subscribe(id, f);
      this.relays.set(url, r);
      if (this.online) r.connect();
    }
  }

  connect(): void { this.online = true; for (const r of this.relays.values()) r.connect(); }
  disconnect(): void { this.online = false; for (const r of this.relays.values()) r.disconnect(); }
  retryNow(): void { if (this.online) for (const r of this.relays.values()) r.retryNow(); }

  subscribe(id: string, filters: Filter[]): void {
    this.subs.set(id, filters);
    for (const r of this.relays.values()) r.subscribe(id, filters);
  }

  unsubscribe(id: string): void {
    this.subs.delete(id);
    for (const r of this.relays.values()) r.unsubscribe(id);
  }

  onlineCount(): number { return [...this.relays.values()].filter((r) => r.state === 'online').length; }

  /** Publishes to every pool relay plus [extra] (e.g. the recipient's inbox relays), connected just for this. */
  async publish(ev: NostrEvent, extra: string[] = []): Promise<PublishResult[]> {
    const temp = [...new Set(extra.map(normalize))].filter((u) => u && !this.relays.has(u)).map((u) => {
      const r = new Relay(u, { ...this.hooks, onEvent: () => {}, onEose: () => {}, onState: () => {} });
      r.connect();
      return r;
    });
    try {
      return await Promise.all([...this.relays.values(), ...temp].map((r) => r.publish(ev)));
    } finally {
      for (const r of temp) r.disconnect();
    }
  }
}
