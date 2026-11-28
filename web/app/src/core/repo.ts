// amend Web's data and messaging: phase 1 of the Android app's data/AmendRepository.kt
// (one-to-one chats with Full protection and mailboxes, requests, receipts, edits, unsend,
// reactions, disappearing messages). Everything is kept in the encrypted [Vault].
import { Kinds, NostrEvent, amendTag, firstTag, isValid, publicKeyOf, sign, tagValues } from './event';
import { TWO_DAYS, rumor as makeRumor } from './giftwrap';
import { Messenger } from './protocol';
import { DEFAULT_RELAYS, Filter, RelayPool, normalize } from './relay';
import { Ratchet, RatchetState } from './ratchet';
import { SignalStore } from './signal';
import { Vault } from './vault';
import { LinkCode } from './link';
import { safetyCode } from './safetycode';
import { hex, isHex64, nowSeconds, unhex } from './bytes';

export type MessageType = 'text' | 'notice' | 'media' | 'sos' | 'card' | 'unsent' | 'other';
export type Status = 'sending' | 'sent' | 'delivered' | 'seen' | 'failed' | 'received';

export interface ChatMessage {
  id: string;
  peer: string;
  fromMe: boolean;
  text: string;
  createdAt: number;
  type: MessageType;
  status: Status;
  /** for received messages: 1 = delivered receipt sent, 2 = seen */
  receipt?: number;
  replyTo?: string;
  editedAt?: number;
  expiresAt?: number;
  /** pubkey → emoji */
  reactions?: Record<string, string>;
  /** arrived with Full protection (the Signal Protocol inside) */
  secure?: boolean;
  /** for SOS: a map link */
  link?: string;
}

export interface Profile { name: string; about: string; picture: string; updatedAt: number }

export interface Settings {
  relays: string[];
  accepted: string[];
  blocked: string[];
  lastSync: number;
  readReceipts: boolean;
  /** disappearing-message timer per chat (seconds), and when it was last changed */
  disappear: Record<string, number>;
  disappearAt: Record<string, number>;
  /** message id → who unsent it (an unsend can arrive before its message) */
  unsent: Record<string, string>;
  /** keys blocked by amend's safety team (the public moderation list), and its date */
  modBlocked: string[];
  modListAt: number;
  /** under 18: the stranger shield (only accepted people, or chats you started, can reach you) */
  minor: boolean;
}

/** amend's safety team (data/Moderation.kt): a public kind-10000 list of blocked keys. */
export const MODERATOR = '8be50ce80fe302c24bbc4e7813e13da42db35ef9a7436c654f28c1fb5467ecf7';
const MOD_LIST_KIND = 10000;
const SUB_MOD = 'amend-mod';

const DEFAULT_SETTINGS = (): Settings => ({
  relays: [...DEFAULT_RELAYS], accepted: [], blocked: [], lastSync: 0, readReceipts: true,
  disappear: {}, disappearAt: {}, unsent: {}, modBlocked: [], modListAt: 0, minor: false,
});

export type Protection = 'full' | 'basic' | 'unreachable';

const RANK: Record<Status, number> = { failed: -1, sending: 0, received: 0, sent: 1, delivered: 2, seen: 3 };
const UNSEND_WINDOW = 15 * 60;
const MAX_EDIT_CHARS = 8000;
const RECEIPT_MAX_AGE = 7 * 86400;
const SEEN_LIMIT = 20_000;

const SUB_DM = 'dm';
const SUB_META = 'meta';

interface Account { secret: string; pubkey: string; linkedAt: number }

export class Repo {
  private pool!: RelayPool;
  private ratchet!: Ratchet;
  private account!: Account;
  private secret!: Uint8Array;
  settings: Settings = DEFAULT_SETTINGS();
  chats = new Map<string, ChatMessage[]>();
  profiles = new Map<string, Profile>();
  private inbox = new Map<string, string[]>();
  private seen = new Set<string>();
  private messenger!: Messenger;
  private subscribedBoxes = '';
  private listeners = new Set<() => void>();
  private dirtyChats = new Set<string>();
  private saveTimer: ReturnType<typeof setTimeout> | null = null;
  private pendingDelivered = new Map<string, Set<string>>();
  private deliveredTimer: ReturnType<typeof setTimeout> | null = null;
  /** relay → state, for the network screen */
  relayStates = new Map<string, string>();
  onNotify: ((peer: string, m: ChatMessage, request: boolean) => void) | null = null;
  /** every write to the vault, in order (the ratchet state must never be written out of order) */
  private writes: Promise<void> = Promise.resolve();
  /** incoming events, one at a time */
  private inbound: Promise<void> = Promise.resolve();
  private timer: ReturnType<typeof setInterval> | null = null;
  /** locked: nothing is handled or written any more */
  private closed = false;
  /** an edit that arrived before its message: id → [by, at, text] */
  private pendingEdits = new Map<string, [string, number, string]>();

  private constructor(private readonly vault: Vault) {}

  get me(): string { return this.account.pubkey; }

  // ---------------------------------------------------------------- setup

  /** Links this browser as a new device of the account in [code]. */
  static async link(vault: Vault, code: LinkCode, minor = false): Promise<Repo> {
    if (!code.identity) throw new Error('Turn on Full protection on your phone (Settings → Security & transparency), then show the link code again.');
    const pubkey = publicKeyOf(code.secretKey);
    const state = Ratchet.createState(code.identity, code.identityCreated);
    await vault.put('account', { secret: hex(code.secretKey), pubkey, linkedAt: nowSeconds() } satisfies Account);
    await vault.put('ratchet', state);
    await vault.put('settings', { ...DEFAULT_SETTINGS(), minor });
    return Repo.open(vault);
  }

  /** Opens what's in an unlocked vault. */
  static async open(vault: Vault): Promise<Repo> {
    const r = new Repo(vault);
    const account = await vault.get<Account>('account');
    const state = await vault.get<RatchetState>('ratchet');
    if (!account || !state) throw new Error('Nothing linked in this browser.');
    r.account = account;
    r.secret = unhex(account.secret);
    const store = SignalStore.load(state.signal);
    r.ratchet = new Ratchet(account.pubkey, store, state, (s) => {
      // a copy as it is now, written after everything queued before it
      const snapshot: RatchetState = JSON.parse(JSON.stringify(s));
      void r.enqueue(() => vault.put('ratchet', snapshot));
    });
    r.messenger = new Messenger(account.pubkey, r.secret, r.ratchet);
    r.settings = { ...DEFAULT_SETTINGS(), ...((await vault.get<Settings>('settings')) ?? {}) };
    for (const [k, v] of Object.entries((await vault.get<Record<string, Profile>>('profiles')) ?? {})) r.profiles.set(k, v);
    for (const [k, v] of Object.entries((await vault.get<Record<string, string[]>>('inbox')) ?? {})) r.inbox.set(k, v);
    for (const id of (await vault.get<string[]>('seen')) ?? []) r.seen.add(id);
    for (const key of await vault.keys('chat:')) {
      const msgs = await vault.get<ChatMessage[]>(key);
      if (msgs) r.chats.set(key.slice(5), msgs);
    }
    return r;
  }

  subscribe(fn: () => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private changed(): void { for (const fn of this.listeners) fn(); }

  private enqueue(fn: () => Promise<void>): Promise<void> {
    if (this.closed) return this.writes;
    const next = this.writes.then(fn, fn).catch((e) => console.warn('amend: write failed', e));
    this.writes = next;
    return next;
  }

  /** Waits until everything written so far is in the vault. */
  flush(): Promise<void> { return this.writes; }

  start(): void {
    this.pool = new RelayPool({
      onEvent: (relay, sub, ev) => {
        this.inbound = this.inbound.then(() => this.handleIncoming(relay, sub, ev)).catch((e) => console.warn('amend: event not handled', e));
      },
      onEose: (_relay, sub) => {
        if (sub === SUB_DM) { this.settings.lastSync = nowSeconds(); this.saveSoon(); }
      },
      onState: (relay, state) => { this.relayStates.set(relay, state); this.changed(); },
      auth: (challenge, relay) => sign(this.secret, Kinds.CLIENT_AUTH, '', [['relay', relay], ['challenge', challenge]]),
    });
    this.pool.setRelays(this.relayList());
    this.pool.subscribe(SUB_DM, this.dmFilters());
    this.pool.subscribe(SUB_MOD, [{ kinds: [MOD_LIST_KIND], authors: [MODERATOR], limit: 1 }]);
    this.resubscribeMeta();
    this.pool.connect();
    void this.maintainRatchet(true);
    // new week, new mailboxes; disappearing messages
    this.timer = setInterval(() => { this.syncMailboxSubscription(); this.dropExpired(); void this.maintainRatchet(); }, 60_000);
  }

  stop(): void {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    this.pool?.disconnect();
  }

  /** Lock: stop, finish writing, and forget the keys held in memory. */
  async close(): Promise<void> {
    this.stop();
    if (this.saveTimer) clearTimeout(this.saveTimer);
    if (this.deliveredTimer) clearTimeout(this.deliveredTimer);
    this.saveTimer = this.deliveredTimer = null;
    await this.inbound;
    await this.save();
    await this.flush();
    this.closed = true;
    try { this.ratchet.store.free(); } catch { /* already freed */ }
    this.secret.fill(0);
  }

  private relayList(): string[] {
    return [...new Set([...this.settings.relays, ...DEFAULT_RELAYS, ...(this.inbox.get(this.me) ?? [])].map(normalize))];
  }

  // ---------------------------------------------------------------- subscriptions

  private dmFilters(): Filter[] {
    const since = this.settings.lastSync ? this.settings.lastSync - TWO_DAYS - 600 : null;
    const boxes = this.messenger.refreshMailboxes(since);
    this.subscribedBoxes = boxes.join(',');
    const targets: string[][] = [[this.me]];
    for (let i = 0; i < boxes.length; i += 100) targets.push(boxes.slice(i, i + 100));
    return targets.map((ps) => {
      const f: Filter = { kinds: [Kinds.GIFT_WRAP], '#p': ps };
      if (since !== null) f.since = since; else f.limit = 1000;
      return f;
    });
  }

  private syncMailboxSubscription(): void {
    const since = this.settings.lastSync ? this.settings.lastSync - TWO_DAYS - 600 : null;
    const boxes = [...this.ratchet.myMailboxes(since).keys()].sort().join(',');
    if (boxes !== this.subscribedBoxes) this.pool.subscribe(SUB_DM, this.dmFilters());
  }

  private resubscribeMeta(): void {
    const authors = [...new Set([...this.chats.keys(), ...this.settings.accepted, this.me])].filter(isHex64);
    this.pool.subscribe(SUB_META, [{ kinds: [Kinds.METADATA, Kinds.DM_RELAYS, Kinds.PREKEY_BUNDLE], authors }]);
  }

  // ---------------------------------------------------------------- incoming

  private async handleIncoming(_relay: string, sub: string, ev: NostrEvent): Promise<void> {
    if (this.closed) return;
    try {
      if (ev.kind === Kinds.GIFT_WRAP && sub === SUB_DM) await this.handleWrap(ev);
      else if (sub === SUB_MOD) this.applyModerationList(ev);
      else if (sub === SUB_META && isValid(ev)) {
        if (ev.kind === Kinds.METADATA) this.handleMetadata(ev);
        else if (ev.kind === Kinds.DM_RELAYS) this.handleInboxRelays(ev);
        else if (ev.kind === Kinds.PREKEY_BUNDLE) this.handleBundle(ev);
      }
    } catch (e) {
      console.warn('amend: event not handled', e);
    }
  }

  private applyModerationList(e: NostrEvent): void {
    if (e.kind !== MOD_LIST_KIND || e.pubkey !== MODERATOR || !isValid(e)) return;
    if (e.created_at <= this.settings.modListAt || e.created_at > nowSeconds() + 15 * 60) return;
    this.settings.modBlocked = tagValues(e, 'p').map((p) => p.toLowerCase()).filter((p) => isHex64(p) && p !== MODERATOR).slice(0, 50_000);
    this.settings.modListAt = e.created_at;
    for (const p of this.settings.modBlocked) this.chats.delete(p);
    this.saveSoon();
    this.changed();
  }

  private handleMetadata(ev: NostrEvent): void {
    const old = this.profiles.get(ev.pubkey);
    if (old && old.updatedAt >= ev.created_at) return;
    try {
      const m = JSON.parse(ev.content);
      const url = typeof m.picture === 'string' && m.picture.startsWith('https://') ? m.picture : '';
      this.profiles.set(ev.pubkey, {
        name: String(m.display_name || m.name || '').slice(0, 60),
        about: String(m.about ?? '').slice(0, 300),
        picture: url,
        updatedAt: ev.created_at,
      });
      void this.vault.put('profiles', Object.fromEntries(this.profiles));
      this.changed();
    } catch { /* not JSON */ }
  }

  private handleInboxRelays(ev: NostrEvent): void {
    const urls = tagValues(ev, 'relay').map(normalize).filter((u) => u.startsWith('wss://')).slice(0, 6);
    if (!urls.length) return;
    this.inbox.set(ev.pubkey, urls);
    void this.vault.put('inbox', Object.fromEntries(this.inbox));
    if (ev.pubkey === this.me) this.pool.setRelays(this.relayList());
  }

  private handleBundle(ev: NostrEvent): void {
    const res = this.ratchet.acceptBundle(ev);
    if (res.kind === 'identityChanged') this.onIdentityChanged(ev.pubkey);
    this.syncMailboxSubscription();
    this.changed();
  }

  private async handleWrap(w: NostrEvent): Promise<void> {
    if (this.seen.has(w.id)) return;
    // check the id and signature before remembering the id (a forged copy must not hide the real one)
    if (!Messenger.valid(w)) return;
    // addressed to me or one of my mailboxes; checked before the id is remembered
    if (!this.messenger.isForMe(w)) return;
    this.seen.add(w.id);
    const res = this.messenger.open(w);
    if (res.kind === 'none') return;
    if (res.kind === 'failed') { this.onRatchetFailure(res.envelope); return; }
    if (res.identityChanged) this.onIdentityChanged(res.rumor.pubkey);
    this.handleRumor(res.rumor, res.secure);
    if (res.secure) {
      // as on Android: the message is saved first, then the advanced ratchet
      await this.save();
      this.ratchet.commit();
      await this.flush();
      this.syncMailboxSubscription();
    } else {
      this.saveSoon();
    }
  }

  private handleRumor(r: NostrEvent, secure: boolean): void {
    const fromMe = r.pubkey === this.me;
    const participants = [...new Set([...tagValues(r, 'p').map((p) => p.toLowerCase()), r.pubkey])].filter(isHex64);
    if (participants.length >= 3) return; // shared gardens: phase 2
    const peer = fromMe ? (tagValues(r, 'p').find((p) => p !== this.me) ?? this.me) : r.pubkey;
    if (!isHex64(peer)) return;
    if (this.settings.blocked.includes(peer)) return;
    if (!fromMe && this.settings.modBlocked.includes(r.pubkey)) return;
    // stranger shield (under 18): only people you've accepted, or chats you started, can reach you
    if (this.settings.minor && !fromMe && !this.isAccepted(peer)) return;
    const expiresAt = Number(firstTag(r, 'expiration') ?? 0) || 0;
    if (expiresAt > 0 && expiresAt <= nowSeconds()) return;
    const base = { peer, fromMe, createdAt: r.created_at, status: (fromMe ? 'sent' : 'received') as Status, secure, expiresAt: expiresAt || undefined };

    switch (r.kind) {
      case Kinds.EDIT: {
        const text = r.content.slice(0, MAX_EDIT_CHARS);
        const target = firstTag(r, 'e');
        if (target && text.trim()) this.applyEdit(peer, target, r.pubkey, r.created_at, text);
        return;
      }
      case Kinds.DELETION: {
        if (firstTag(r, 'k') === String(Kinds.STORY)) return;
        for (const id of tagValues(r, 'e')) this.applyUnsend(peer, id, r.pubkey, r.created_at);
        return;
      }
      case Kinds.REACTION: {
        const target = firstTag(r, 'e');
        if (target) this.applyReaction(peer, target, r.pubkey, r.content);
        return;
      }
      case Kinds.RECEIPT:
        if (!fromMe) this.applyReceipt(peer, r);
        return;
      case Kinds.FILE_MESSAGE: {
        const caption = firstTag(r, 'amend-caption')?.slice(0, 1000);
        this.add({ ...base, id: r.id, type: 'media', text: caption ? `📎 ${caption}` : '📎 A photo, video or file. Open it on your phone for now.', replyTo: firstTag(r, 'e') });
        return;
      }
      case Kinds.CHAT_MESSAGE: {
        // SOS: ["amend","sos","start"|"update"|"stop"] + ["amend-loc","lat,lon,accuracy"] (data/Sos.kt)
        const sos = amendTag(r, 'sos');
        if (sos !== undefined) {
          const loc = firstTag(r, 'amend-loc')?.split(',');
          const lat = Number(loc?.[0]);
          const lon = Number(loc?.[1]);
          const link = loc && Number.isFinite(lat) && Number.isFinite(lon) && Math.abs(lat) <= 90 && Math.abs(lon) <= 180
            ? `https://www.openstreetmap.org/?mlat=${lat}&mlon=${lon}#map=17/${lat}/${lon}` : undefined;
          if (sos === 'update') {
            // a location update refreshes the latest SOS card instead of adding a message
            const last = [...(this.chats.get(peer) ?? [])].reverse().find((m) => m.type === 'sos' && m.fromMe === fromMe);
            if (last && link) this.update(peer, (m) => (m.id === last.id ? { ...m, link } : m));
            return;
          }
          this.add({ ...base, id: r.id, type: 'sos', text: r.content, link });
          return;
        }
        // live location shares (["amend","live",…]): shown when the web gets maps, later
        if (amendTag(r, 'live') !== undefined) return;
        const disappear = amendTag(r, 'disappear');
        if (disappear !== undefined) this.setDisappearLocal(peer, Number(disappear) || 0, r.created_at);
        if (disappear !== undefined || amendTag(r, 'group') !== undefined) {
          this.add({ ...base, id: r.id, type: 'notice', text: r.content, receipt: 2 });
          return;
        }
        const card = amendTag(r, 'card') ?? amendTag(r, 'achievement') ?? amendTag(r, 'proof');
        this.add({ ...base, id: r.id, type: card ? 'card' : 'text', text: r.content, replyTo: firstTag(r, 'e') });
        return;
      }
      default:
        return; // stories, instants, calls, eco stats: later phases
    }
  }

  private add(m: ChatMessage): void {
    const list = this.chats.get(m.peer) ?? [];
    if (list.some((x) => x.id === m.id)) return;
    const author = m.fromMe ? this.me : m.peer;
    // this message was unsent before it reached us
    if (this.settings.unsent[m.id] === author) m = { ...m, type: 'unsent', text: 'Message unsent' };
    // an edit that arrived before the message itself
    const early = this.pendingEdits.get(m.id);
    if (early) {
      this.pendingEdits.delete(m.id);
      const [by, at, text] = early;
      if (by === author && m.type === 'text' && at - m.createdAt <= UNSEND_WINDOW + 300) m = { ...m, text, editedAt: at };
    }
    list.push(m);
    list.sort((a, b) => a.createdAt - b.createdAt);
    const isNew = !this.chats.has(m.peer);
    this.chats.set(m.peer, list);
    this.dirtyChats.add(m.peer);
    if (isNew) this.resubscribeMeta();
    if (!m.fromMe && m.type !== 'notice') {
      const request = !this.isAccepted(m.peer);
      this.onNotify?.(m.peer, m, request);
      if (!request) this.queueDelivered(m);
    }
    this.changed();
  }

  private update(peer: string, fn: (m: ChatMessage) => ChatMessage): void {
    const list = this.chats.get(peer);
    if (!list) return;
    this.chats.set(peer, list.map(fn));
    this.dirtyChats.add(peer);
    this.changed();
  }

  private applyEdit(peer: string, id: string, by: string, at: number, text: string): void {
    if (!this.chats.get(peer)?.some((m) => m.id === id)) { this.pendingEdits.set(id, [by, at, text]); return; }
    this.update(peer, (m) => {
      if (m.id !== id) return m;
      const author = m.fromMe ? this.me : m.peer;
      if (author === by && m.type === 'text' && at - m.createdAt <= UNSEND_WINDOW + 300 && at >= (m.editedAt ?? 0)) return { ...m, text, editedAt: at };
      return m;
    });
  }

  private applyUnsend(peer: string, id: string, by: string, at: number): void {
    this.settings.unsent[id] = by;
    this.update(peer, (m) => {
      if (m.id !== id) return m;
      const author = m.fromMe ? this.me : m.peer;
      return author === by && at - m.createdAt <= UNSEND_WINDOW + 300 && m.type !== 'unsent'
        ? { ...m, type: 'unsent', text: 'Message unsent', reactions: undefined, replyTo: undefined }
        : m;
    });
  }

  private setDisappearLocal(peer: string, secs: number, at: number): void {
    // history can arrive out of order: only a newer change wins
    if ((this.settings.disappearAt[peer] ?? 0) > at) return;
    if (secs > 0) this.settings.disappear[peer] = secs; else delete this.settings.disappear[peer];
    this.settings.disappearAt[peer] = at;
    this.saveSoon();
  }

  /** The chat's disappearing-message timer in seconds (0 = off). */
  disappearOf(peer: string): number { return this.settings.disappear[peer] ?? 0; }

  private applyReaction(peer: string, id: string, by: string, emoji: string): void {
    // the first character as the user sees it (as Android's BreakIterator); "-" removes
    const t = emoji.trim().slice(0, 64);
    const e = t === '-' || !t ? t : ([...new Intl.Segmenter().segment(t)][0]?.segment ?? '');
    this.update(peer, (m) => {
      if (m.id !== id) return m;
      const reactions = { ...(m.reactions ?? {}) };
      if (!e || e === '-') delete reactions[by]; else reactions[by] = e;
      return { ...m, reactions };
    });
  }

  private applyReceipt(peer: string, r: NostrEvent): void {
    const type = amendTag(r, 'receipt');
    const status: Status | null = type === 'delivered' ? 'delivered' : type === 'seen' ? 'seen' : null;
    if (!status) return;
    const ids = new Set(tagValues(r, 'e'));
    const until = Number(firstTag(r, 'amend-until') ?? 0) || 0;
    this.update(peer, (m) => {
      const hit = m.fromMe && (ids.has(m.id) || (status === 'seen' && until > 0 && m.createdAt <= until && RANK[m.status] >= 1));
      return hit && RANK[status] > RANK[m.status] ? { ...m, status } : m;
    });
  }

  private onIdentityChanged(peer: string): void {
    if (peer === this.me) return;
    const now = nowSeconds();
    this.add({
      id: `fs-change-${peer}-${now}`, peer, fromMe: false, createdAt: now, type: 'notice', status: 'received', receipt: 2,
      text: "Security code changed: they set up amend again or on a new phone. Compare security codes if you're unsure.",
    });
  }

  private onRatchetFailure(envelope: NostrEvent): void {
    const from = Number(firstTag(envelope, 'from'));
    if (!Number.isInteger(from) || !this.ratchet.resetSession(envelope.pubkey, from)) return;
    // a tiny protected message starts a fresh session on their side too
    const sender = envelope.pubkey;
    const ping = makeRumor(this.me, Kinds.RATCHET_RESET, '', [['p', sender]]);
    const pings = this.wrapsFor(ping, sender);
    for (const w of pings) this.seen.add(w.id);
    void this.flush().then(() => { for (const w of pings) void this.pool.publish(w, this.inboxFor(sender)); });
    if (sender === this.me) return;
    this.add({
      id: `fs-fail-${envelope.id}`, peer: sender, fromMe: false, createdAt: envelope.created_at, type: 'notice', status: 'received', receipt: 2,
      text: "A message couldn't be decrypted in this browser. Ask them to send it again.",
    });
  }

  // ---------------------------------------------------------------- sending

  private inboxFor(peer: string): string[] { return this.inbox.get(peer) ?? DEFAULT_RELAYS; }

  private wrapsFor(r: NostrEvent, who: string, expiration?: number): NostrEvent[] {
    return this.messenger.wrapsFor(r, who, { expiration });
  }

  private async publishRumor(peer: string, r: NostrEvent, expiration?: number): Promise<number> {
    const ws = this.wrapsFor(r, peer, expiration);
    const toSelf = peer !== this.me ? this.wrapsFor(r, this.me, expiration) : [];
    for (const w of [...ws, ...toSelf]) this.seen.add(w.id);
    // the ratchet state that made these is written before any of them leaves
    await this.flush();
    for (const w of toSelf) void this.pool.publish(w, this.inboxFor(this.me));
    if (!ws.length) return 0;
    const counts = await Promise.all(ws.map(async (w) => (await this.pool.publish(w, this.inboxFor(peer))).filter((x) => x.accepted).length));
    return Math.min(...counts);
  }

  protectionOf(peer: string): Protection {
    if (this.ratchet.canReach(peer)) return 'full';
    return this.ratchet.isPinned(peer) ? 'unreachable' : 'basic';
  }

  async sendText(peer: string, text: string, replyTo?: string): Promise<void> {
    const body = text.trim();
    if (!body) return;
    const tags: string[][] = [['p', peer]];
    if (replyTo) tags.push(['e', replyTo]);
    // disappearing messages: the chat's timer, as on Android (sendRumor)
    const timer = this.disappearOf(peer);
    const expiresAt = timer > 0 ? nowSeconds() + timer : undefined;
    if (expiresAt) tags.push(['expiration', String(expiresAt)]);
    const r = makeRumor(this.me, Kinds.CHAT_MESSAGE, body, tags);
    if (!this.isAccepted(peer)) this.accept(peer);
    this.add({ id: r.id, peer, fromMe: true, text: body, createdAt: r.created_at, type: 'text', status: 'sending', replyTo, expiresAt, secure: this.protectionOf(peer) === 'full' });
    let n = 0;
    try { n = await this.publishRumor(peer, r, expiresAt); } catch { n = 0; }
    this.update(peer, (m) => (m.id === r.id ? { ...m, status: n > 0 ? 'sent' : 'failed' } : m));
    this.saveSoon();
  }

  canEdit(m: ChatMessage): boolean { return m.fromMe && m.type === 'text' && nowSeconds() - m.createdAt <= UNSEND_WINDOW; }
  canUnsend(m: ChatMessage): boolean { return m.fromMe && m.type !== 'unsent' && m.type !== 'notice' && nowSeconds() - m.createdAt <= UNSEND_WINDOW; }

  async edit(peer: string, id: string, newText: string): Promise<boolean> {
    const text = newText.trim().slice(0, MAX_EDIT_CHARS);
    const m = this.chats.get(peer)?.find((x) => x.id === id);
    if (!m || !this.canEdit(m) || !text || text === m.text) return false;
    const now = nowSeconds();
    this.applyEdit(peer, id, this.me, now, text);
    const r = makeRumor(this.me, Kinds.EDIT, text, [['p', peer], ['e', id], ['amend', 'edit']], now);
    this.saveSoon();
    return (await this.publishRumor(peer, r, m.expiresAt)) > 0;
  }

  async unsend(peer: string, id: string): Promise<boolean> {
    const m = this.chats.get(peer)?.find((x) => x.id === id);
    if (!m || !this.canUnsend(m)) return false;
    this.applyUnsend(peer, id, this.me, nowSeconds());
    const r = makeRumor(this.me, Kinds.DELETION, '', [['p', peer], ['e', id], ['k', '14']]);
    this.saveSoon();
    return (await this.publishRumor(peer, r)) > 0;
  }

  async react(peer: string, id: string, emoji: string): Promise<void> {
    this.applyReaction(peer, id, this.me, emoji);
    const r = makeRumor(this.me, Kinds.REACTION, emoji, [['e', id], ['p', peer], ['k', '14']]);
    this.saveSoon();
    await this.publishRumor(peer, r);
  }

  // ---------------------------------------------------------------- receipts

  private wantsReceipt(m: ChatMessage): boolean {
    return !m.fromMe && this.isAccepted(m.peer) && m.createdAt > nowSeconds() - RECEIPT_MAX_AGE;
  }

  private queueDelivered(m: ChatMessage): void {
    if (!this.wantsReceipt(m) || (m.receipt ?? 0) >= 1) return;
    const set = this.pendingDelivered.get(m.peer) ?? new Set();
    set.add(m.id);
    this.pendingDelivered.set(m.peer, set);
    this.deliveredTimer ??= setTimeout(() => { this.deliveredTimer = null; void this.flushDelivered(); }, 1500);
  }

  private async flushDelivered(): Promise<void> {
    const batch = [...this.pendingDelivered];
    this.pendingDelivered.clear();
    for (const [peer, ids] of batch) {
      if ((await this.sendReceipt(peer, 'delivered', [...ids])) > 0) this.markReceipt(peer, ids, 1);
    }
  }

  private async sendReceipt(peer: string, type: string, ids: string[], until?: number): Promise<number> {
    const tags: string[][] = [['p', peer], ...ids.slice(0, 100).map((id) => ['e', id]), ['amend', 'receipt', type]];
    if (until) tags.push(['amend-until', String(until)]);
    const ws = this.wrapsFor(makeRumor(this.me, Kinds.RECEIPT, '', tags), peer);
    for (const w of ws) this.seen.add(w.id);
    await this.flush();
    const counts = await Promise.all(ws.map(async (w) => (await this.pool.publish(w, this.inboxFor(peer))).filter((x) => x.accepted).length));
    return Math.max(0, ...counts);
  }

  private markReceipt(peer: string, ids: Set<string>, level: number): void {
    this.update(peer, (m) => (ids.has(m.id) && (m.receipt ?? 0) < level ? { ...m, receipt: level } : m));
    this.saveSoon();
  }

  /** While a chat is on screen: tells the friend their messages were seen. */
  async markSeen(peer: string): Promise<void> {
    if (!this.isAccepted(peer)) return; // requests: nothing is sent until accepted
    const unseen = (this.chats.get(peer) ?? []).filter((m) => !m.fromMe && (m.receipt ?? 0) < 2);
    if (!unseen.length) return;
    const toSend = unseen.filter((m) => this.wantsReceipt(m) && m.type !== 'notice');
    if (this.settings.readReceipts && toSend.length) {
      const sent = await this.sendReceipt(peer, 'seen', toSend.slice(-100).map((m) => m.id), Math.max(...toSend.map((m) => m.createdAt)));
      if (sent === 0) return;
    }
    this.markReceipt(peer, new Set(unseen.map((m) => m.id)), 2);
  }

  unreadCount(peer: string): number {
    return (this.chats.get(peer) ?? []).filter((m) => !m.fromMe && (m.receipt ?? 0) < 2 && m.type !== 'notice').length;
  }

  // ---------------------------------------------------------------- requests, people

  isAccepted(peer: string): boolean {
    return this.settings.accepted.includes(peer) || (this.chats.get(peer) ?? []).some((m) => m.fromMe && m.type !== 'notice');
  }

  accept(peer: string): void {
    if (!this.settings.accepted.includes(peer)) this.settings.accepted.push(peer);
    this.saveSoon();
    this.changed();
  }

  block(peer: string): void {
    if (!this.settings.blocked.includes(peer)) this.settings.blocked.push(peer);
    this.chats.delete(peer);
    this.dirtyChats.add(peer);
    this.saveSoon();
    this.changed();
  }

  deleteChat(peer: string): void {
    this.chats.delete(peer);
    this.dirtyChats.add(peer);
    this.saveSoon();
    this.changed();
  }

  displayName(peer: string): string {
    const p = this.profiles.get(peer);
    if (p?.name) return p.name;
    return peer.slice(0, 8) + '…' + peer.slice(-4);
  }

  safetyCode(peer: string): string {
    const theirs = this.ratchet.trustedIdentityOf(peer);
    const mine = this.ratchet.ownIdentity();
    return safetyCode(this.me, peer, theirs ? mine : null, theirs ?? null);
  }

  /** Opens a chat with someone by npub or hex key. Returns the hex key. */
  startChat(id: string, decode: (s: string) => string | null): string {
    const hexKey = isHex64(id.trim().toLowerCase()) ? id.trim().toLowerCase() : decode(id.trim());
    if (!hexKey || !isHex64(hexKey)) throw new Error("That isn't an amend ID.");
    if (hexKey === this.me) throw new Error("That's your own ID.");
    if (!this.chats.has(hexKey)) this.chats.set(hexKey, []);
    this.accept(hexKey);
    this.resubscribeMeta();
    return hexKey;
  }

  // ---------------------------------------------------------------- keys and saving

  private async maintainRatchet(force = false): Promise<void> {
    this.ratchet.maintain();
    if (!force && !this.ratchet.bundleStale) return;
    const ev = this.ratchet.ownBundle(this.secret);
    const relays = [...new Set([...this.settings.relays, ...DEFAULT_RELAYS, ...this.inboxFor(this.me)])];
    try {
      const results = await this.pool.publish(ev, relays);
      if (results.some((r) => r.accepted)) this.ratchet.bundlePublished();
    } catch { /* next round */ }
  }

  /** Removes this browser from the account: tells contacts, then deletes everything here. */
  async unlink(): Promise<void> {
    try { await this.pool.publish(this.ratchet.retiredBundle(this.secret), [...DEFAULT_RELAYS, ...this.inboxFor(this.me)]); } catch { /* best effort */ }
    this.stop();
    await this.flush();
    this.vault.lock();
    await Vault.wipe();
  }

  private dropExpired(): void {
    const now = nowSeconds();
    for (const [peer, list] of this.chats) {
      const keep = list.filter((m) => !m.expiresAt || m.expiresAt > now);
      if (keep.length !== list.length) { this.chats.set(peer, keep); this.dirtyChats.add(peer); }
    }
    this.saveSoon();
    this.changed();
  }

  private saveSoon(): void {
    if (this.closed) return;
    this.saveTimer ??= setTimeout(() => { this.saveTimer = null; void this.save(); }, 400);
  }

  /** Queues a write of settings, seen ids and changed chats (copies as they are now). */
  save(): Promise<void> {
    const ids = [...this.seen];
    if (ids.length > SEEN_LIMIT) this.seen = new Set(ids.slice(-SEEN_LIMIT));
    const settings: Settings = JSON.parse(JSON.stringify(this.settings));
    const seen = [...this.seen];
    const chats = [...this.dirtyChats].map((peer) => [peer, this.chats.get(peer)] as const);
    this.dirtyChats.clear();
    return this.enqueue(async () => {
      await this.vault.put('settings', settings);
      await this.vault.put('seen', seen);
      for (const [peer, list] of chats) {
        if (list) await this.vault.put(`chat:${peer}`, list);
        else await this.vault.remove(`chat:${peer}`);
      }
    });
  }

  /** For the "This browser" screen. */
  deviceInfo(): { deviceId: number; linkedAt: number } {
    return { deviceId: this.ratchet.deviceId, linkedAt: this.account.linkedAt };
  }
}
