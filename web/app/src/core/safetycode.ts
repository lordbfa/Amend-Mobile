// The 60-digit security code, as the Android app's core/crypto/SafetyCode.kt.
import { sha512 } from '@noble/hashes/sha2.js';
import { concat, unhex, utf8 } from './bytes';

const ITERATIONS = 5200;
const VERSION = 'amend-safety-code-v1';
const VERSION_2 = 'amend-safety-code-v2';
export const GROUPS = 12;

/**
 * [a] and [b] are hex public keys in any order. With both people's ratchet identities
 * ([ia] for [a], [ib] for [b]) the code covers those too (v2).
 */
export function safetyCode(a: string, b: string, ia?: Uint8Array | null, ib?: Uint8Array | null): string {
  const x = a.toLowerCase();
  const y = b.toLowerCase();
  const v2 = !!ia && !!ib;
  const [first, second] = x <= y ? [x, y] : [y, x];
  const [firstId, secondId] = x <= y ? [ia, ib] : [ib, ia];
  const fb = concat(unhex(first), v2 ? firstId! : new Uint8Array());
  const sb = concat(unhex(second), v2 ? secondId! : new Uint8Array());
  let h = sha512(concat(utf8(v2 ? VERSION_2 : VERSION), fb, sb));
  for (let i = 0; i < ITERATIONS; i++) h = sha512(concat(h, fb, sb));
  const groups: string[] = [];
  for (let i = 0; i < GROUPS; i++) {
    let v = 0;
    for (let j = 0; j < 5; j++) v = v * 256 + h[i * 5 + j];
    groups.push(String(v % 100_000).padStart(5, '0'));
  }
  return groups.join(' ');
}
