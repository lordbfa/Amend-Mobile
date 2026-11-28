// "Link another device": the code the phone shows (You → Link another phone).
//   amend-link:<nsec1…>#fs=<base64url ratchet identity>.<created seconds>
import { nip19 } from 'nostr-tools';
import { unb64url } from './bytes';

export const LINK_PREFIX = 'amend-link:';

export interface LinkCode {
  secretKey: Uint8Array;
  /** the account's ratchet identity (serialized IdentityKeyPair) and when it was made */
  identity: Uint8Array | null;
  identityCreated: number;
}

export function parseLink(text: string): LinkCode {
  const t = text.trim();
  if (!t.startsWith(LINK_PREFIX)) throw new Error("That isn't an amend link code.");
  const rest = t.slice(LINK_PREFIX.length);
  const [nsec, fs] = rest.split('#fs=');
  let secretKey: Uint8Array;
  try {
    const d = nip19.decode(nsec.trim());
    if (d.type !== 'nsec') throw new Error();
    secretKey = d.data as Uint8Array;
  } catch {
    throw new Error("The link code's key can't be read.");
  }
  let identity: Uint8Array | null = null;
  let identityCreated = 0;
  if (fs) {
    const [id, created] = fs.split('.');
    try {
      identity = unb64url(id);
      identityCreated = Number(created) || 0;
    } catch {
      identity = null;
    }
  }
  return { secretKey, identity, identityCreated };
}
