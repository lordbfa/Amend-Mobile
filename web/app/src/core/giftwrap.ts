// Private messages (NIP-17) in gift wraps (NIP-59), as the Android app's core/nostr/GiftWrap.kt.
//   rumor (unsigned) → seal (kind 13, signed by the sender) → gift wrap (kind 1059, one-time key)
import { v2 as nip44 } from 'nostr-tools/nip44';
import { schnorr } from '@noble/curves/secp256k1.js';
import { Kinds, NostrEvent, fromJson, isValid, sign, toJson, unsigned } from './event';
import { nowSeconds, randomInt } from './bytes';

export const TWO_DAYS = 2 * 24 * 60 * 60;

const randomPast = (now: number) => now - randomInt(TWO_DAYS);

export const rumor = (senderPub: string, kind: number, content: string, tags: string[][], createdAt = nowSeconds()): NostrEvent =>
  unsigned(senderPub, kind, content, tags, createdAt);

export interface WrapOptions {
  now?: number;
  ephemeral?: boolean;
  /** NIP-40: relays that honour it delete the wrap after this time (disappearing messages). */
  expiration?: number;
}

/** Seal + wrap one rumor for one recipient (an npub, or a mailbox key). */
export function wrap(r: NostrEvent, senderSecret: Uint8Array, recipientPub: string, opts: WrapOptions = {}): NostrEvent {
  const now = opts.now ?? nowSeconds();
  const sealKey = nip44.utils.getConversationKey(senderSecret, recipientPub);
  const seal = sign(senderSecret, Kinds.SEAL, nip44.encrypt(toJson(r, false), sealKey), [], opts.ephemeral ? now : randomPast(now));
  if (seal.pubkey !== r.pubkey) throw new Error('rumor author must be the sender');
  const oneTime = schnorr.utils.randomSecretKey();
  const wrapKey = nip44.utils.getConversationKey(oneTime, recipientPub);
  const tags: string[][] = [['p', recipientPub]];
  if (opts.expiration) tags.push(['expiration', String(opts.expiration)]);
  return sign(oneTime, opts.ephemeral ? Kinds.EPHEMERAL_GIFT_WRAP : Kinds.GIFT_WRAP, nip44.encrypt(toJson(seal), wrapKey), tags, opts.ephemeral ? now : randomPast(now));
}

/** Opens a gift wrap with [secret] (my nsec, or a mailbox key). Returns the verified rumor. */
export function unwrap(w: NostrEvent, secret: Uint8Array, wrapVerified = false): NostrEvent {
  if (w.kind !== Kinds.GIFT_WRAP && w.kind !== Kinds.EPHEMERAL_GIFT_WRAP) throw new Error('not a gift wrap');
  if (!wrapVerified && !isValid(w)) throw new Error('invalid gift wrap signature');
  if (w.content.length > 400_000) throw new Error('gift wrap too large');
  const seal = fromJson(nip44.decrypt(w.content, nip44.utils.getConversationKey(secret, w.pubkey)));
  if (seal.kind !== Kinds.SEAL || !isValid(seal)) throw new Error('invalid seal');
  const r = fromJson(nip44.decrypt(seal.content, nip44.utils.getConversationKey(secret, seal.pubkey)));
  // the seal's signer must be the rumor's author, otherwise someone is impersonating
  if (r.pubkey !== seal.pubkey) throw new Error('rumor author does not match seal signer');
  if (!isValid(r, false)) throw new Error('rumor id mismatch');
  return r;
}
