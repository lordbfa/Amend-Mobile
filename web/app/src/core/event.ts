// Nostr events, with the event id computed exactly as the Android app does (NIP-01 escaping).
import { schnorr } from '@noble/curves/secp256k1.js';
import { sha256 } from '@noble/hashes/sha2.js';
import { hex, isHex64, unhex, utf8, nowSeconds } from './bytes';

export interface NostrEvent {
  id: string;
  pubkey: string;
  created_at: number;
  kind: number;
  tags: string[][];
  content: string;
  sig?: string;
}

export const Kinds = {
  METADATA: 0,
  TEXT_NOTE: 1,
  DELETION: 5,
  REACTION: 7,
  SEAL: 13,
  CHAT_MESSAGE: 14,
  FILE_MESSAGE: 15,
  RECEIPT: 1405,
  ECO_STATS: 1406,
  EDIT: 1407,
  STORY: 1408,
  STORY_VIEW: 1409,
  INSTANT_OPENED: 1410,
  GIFT_WRAP: 1059,
  EPHEMERAL_GIFT_WRAP: 21059,
  CALL_SIGNAL: 25050,
  DM_RELAYS: 10050,
  RATCHET_MESSAGE: 1443,
  PREKEY_BUNDLE: 30443,
  RATCHET_RESET: 1444,
  CLIENT_AUTH: 22242,
} as const;

/** NIP-01 string escaping, as Android's Json.write(nip01 = true): only \n \" \\ \r \t \b \f. */
function quote(s: string): string {
  let out = '"';
  for (const c of s) {
    switch (c) {
      case '"': out += '\\"'; break;
      case '\\': out += '\\\\'; break;
      case '\n': out += '\\n'; break;
      case '\r': out += '\\r'; break;
      case '\t': out += '\\t'; break;
      case '\b': out += '\\b'; break;
      case '\f': out += '\\f'; break;
      default: out += c;
    }
  }
  return out + '"';
}

export function serializeForId(pubkey: string, createdAt: number, kind: number, tags: string[][], content: string): string {
  const t = '[' + tags.map((tag) => '[' + tag.map(quote).join(',') + ']').join(',') + ']';
  return `[0,${quote(pubkey)},${createdAt},${kind},${t},${quote(content)}]`;
}

export function computeId(pubkey: string, createdAt: number, kind: number, tags: string[][], content: string): string {
  return hex(sha256(utf8(serializeForId(pubkey, createdAt, kind, tags, content))));
}

export function unsigned(pubkey: string, kind: number, content: string, tags: string[][], createdAt = nowSeconds()): NostrEvent {
  return { id: computeId(pubkey, createdAt, kind, tags, content), pubkey, created_at: createdAt, kind, tags, content };
}

export function sign(secretKey: Uint8Array, kind: number, content: string, tags: string[][] = [], createdAt = nowSeconds()): NostrEvent {
  const pubkey = publicKeyOf(secretKey);
  const id = computeId(pubkey, createdAt, kind, tags, content);
  const sig = hex(schnorr.sign(unhex(id), secretKey));
  return { id, pubkey, created_at: createdAt, kind, tags, content, sig };
}

export const publicKeyOf = (secretKey: Uint8Array): string => hex(schnorr.getPublicKey(secretKey));

/** The id matches the content, and (if [requireSignature]) the signature is the author's. */
export function isValid(ev: NostrEvent, requireSignature = true): boolean {
  if (!isHex64(ev.pubkey) || !isHex64(ev.id)) return false;
  if (!Number.isSafeInteger(ev.created_at) || !Number.isSafeInteger(ev.kind)) return false;
  if (!Array.isArray(ev.tags) || !ev.tags.every((t) => Array.isArray(t) && t.every((x) => typeof x === 'string'))) return false;
  if (typeof ev.content !== 'string') return false;
  if (computeId(ev.pubkey, ev.created_at, ev.kind, ev.tags, ev.content) !== ev.id) return false;
  if (!requireSignature) return true;
  if (typeof ev.sig !== 'string' || !/^[0-9a-f]{128}$/.test(ev.sig)) return false;
  try {
    return schnorr.verify(unhex(ev.sig), unhex(ev.id), unhex(ev.pubkey));
  } catch {
    return false;
  }
}

export const tagValues = (ev: NostrEvent, name: string): string[] =>
  ev.tags.filter((t) => t.length >= 2 && t[0] === name).map((t) => t[1]);

export const firstTag = (ev: NostrEvent, name: string): string | undefined => tagValues(ev, name)[0];

/** amend's own tags look like ["amend", name, value]. */
export const amendTag = (ev: NostrEvent, name: string): string | undefined =>
  ev.tags.find((t) => t.length >= 3 && t[0] === 'amend' && t[1] === name)?.[2];

/** JSON for an event; without "sig" for a rumor. */
export function toJson(ev: NostrEvent, includeSig = true): string {
  const o: Record<string, unknown> = { id: ev.id, pubkey: ev.pubkey, created_at: ev.created_at, kind: ev.kind, tags: ev.tags, content: ev.content };
  if (includeSig && ev.sig) o.sig = ev.sig;
  return JSON.stringify(o);
}

export function fromJson(json: string): NostrEvent {
  const o = JSON.parse(json);
  if (typeof o !== 'object' || o === null) throw new Error('not an event');
  const ev: NostrEvent = {
    id: String(o.id ?? ''), pubkey: String(o.pubkey ?? ''), created_at: Number(o.created_at),
    kind: Number(o.kind), tags: o.tags, content: o.content,
  };
  if (typeof o.sig === 'string') ev.sig = o.sig;
  return ev;
}

export function fromRelay(o: unknown): NostrEvent | null {
  if (typeof o !== 'object' || o === null) return null;
  try {
    return fromJson(JSON.stringify(o));
  } catch {
    return null;
  }
}
