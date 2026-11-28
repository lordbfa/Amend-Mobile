// How a rumor becomes gift wraps, and how a gift wrap is opened: the protocol rules of the
// Android app's AmendRepository.wrapsFor / addressFor / handleWrap, without storage or network,
// so the app and the interop test run the same code.
import { Kinds, NostrEvent, isValid, tagValues } from './event';
import { unwrap, wrap } from './giftwrap';
import { Ratchet } from './ratchet';

export type OpenResult =
  | { kind: 'rumor'; rumor: NostrEvent; secure: boolean; identityChanged: boolean }
  /** a protected message that couldn't be opened: start over with that device */
  | { kind: 'failed'; envelope: NostrEvent }
  | { kind: 'none' };

export class Messenger {
  /** mailbox key → [the person it is shared with, its secret key] */
  mailboxes = new Map<string, [string, Uint8Array]>();

  constructor(readonly me: string, private readonly secret: Uint8Array, readonly ratchet: Ratchet) {}

  /** Works out the mailboxes this device reads (since [since]'s week). */
  refreshMailboxes(since: number | null): string[] {
    this.mailboxes = this.ratchet.myMailboxes(since);
    return [...this.mailboxes.keys()].sort();
  }

  /** Who a protected wrap is addressed to: the shared mailbox once that device reads them, else the npub. */
  addressFor(who: string, envelope: NostrEvent): string {
    if (!this.ratchet.mailboxReady(who, envelope)) return who;
    return this.ratchet.mailboxFor(who) ?? who;
  }

  /**
   * A rumor becomes gift wraps for [who] (a contact, or me for my other devices): protected, one
   * wrap per device, when possible; plain NIP-17 only for people who never used protection. An
   * [essential] message (SOS) also goes out plain. Empty: nobody to send to right now.
   */
  wrapsFor(rumor: NostrEvent, who: string, opts: { expiration?: number; essential?: boolean } = {}): NostrEvent[] {
    const mine = who === this.me;
    const pinned = !mine && this.ratchet.isPinned(who);
    const plain = () => wrap(rumor, this.secret, who, { expiration: opts.expiration });
    const protectedWraps = this.ratchet.canReach(who)
      ? this.ratchet.encrypt(who, rumor).map((env) => wrap(env, this.secret, this.addressFor(who, env), { expiration: opts.expiration }))
      : [];
    if (opts.essential) return [...protectedWraps, plain()];
    if (protectedWraps.length) return protectedWraps;
    if (mine) return []; // my other devices: only protected copies
    if (pinned) return []; // someone who has used protection never gets a quiet plain message
    return [plain()];
  }

  /** Is this gift wrap for me (my npub or one of my mailboxes)? */
  isForMe(w: NostrEvent): boolean {
    return tagValues(w, 'p').some((p) => p === this.me || this.mailboxes.has(p));
  }

  /**
   * Opens a gift wrap whose id and signature were already checked. A protected message is
   * decrypted but not committed: call ratchet.commit() after it has been handled.
   */
  open(w: NostrEvent): OpenResult {
    const targets = tagValues(w, 'p');
    const box = targets.includes(this.me) ? undefined : targets.map((t) => this.mailboxes.get(t)).find(Boolean);
    if (!targets.includes(this.me) && !box) return { kind: 'none' };
    let outer: NostrEvent;
    try {
      outer = unwrap(w, box ? box[1] : this.secret, true);
    } catch {
      return { kind: 'none' };
    }
    // a mailbox only ever carries protected messages from the person it is shared with
    if (box && (outer.kind !== Kinds.RATCHET_MESSAGE || outer.pubkey !== box[0])) return { kind: 'none' };
    if (outer.kind !== Kinds.RATCHET_MESSAGE) return { kind: 'rumor', rumor: outer, secure: false, identityChanged: false };
    const opened = this.ratchet.decrypt(outer);
    if (opened.kind === 'ignore') return { kind: 'none' };
    if (opened.kind === 'failed') return { kind: 'failed', envelope: outer };
    return { kind: 'rumor', rumor: opened.inner, secure: true, identityChanged: opened.identityChanged };
  }

  /** Checks a gift wrap from a relay before anything else (id and signature). */
  static valid(w: NostrEvent): boolean {
    return w.kind === Kinds.GIFT_WRAP && isValid(w);
  }
}
