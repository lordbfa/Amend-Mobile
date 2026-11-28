// Everything amend Web keeps lives in IndexedDB, encrypted with AES-256-GCM under a key made
// from the user's password (PBKDF2-SHA256). The key is non-extractable and only in memory while
// unlocked. Each record is bound to its name (AAD), so records can't be swapped around.
import { utf8, fromUtf8 } from './bytes';

let DB = 'amend-web';

/** For tests: several vaults side by side. */
export function useDatabase(name: string): void { DB = name; }
const STORE = 'kv';
const META = 'meta';
export const PBKDF2_ITERATIONS = 600_000;
const CHECK = 'amend-web-vault-v1';

/** WebCrypto wants buffers backed by a plain ArrayBuffer. */
const buf = (u: Uint8Array) => u as Uint8Array<ArrayBuffer>;

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => {
      req.result.createObjectStore(STORE);
      req.result.createObjectStore(META);
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

function tx<T>(db: IDBDatabase, store: string, mode: IDBTransactionMode, fn: (s: IDBObjectStore) => IDBRequest<T> | void): Promise<T | undefined> {
  return new Promise((resolve, reject) => {
    const t = db.transaction(store, mode);
    const req = fn(t.objectStore(store));
    t.oncomplete = () => resolve(req ? (req.result as T) : undefined);
    t.onerror = () => reject(t.error);
    t.onabort = () => reject(t.error);
  });
}

interface Meta { salt: Uint8Array; iterations: number; check: Uint8Array }

async function deriveKey(password: string, salt: Uint8Array, iterations: number): Promise<CryptoKey> {
  const base = await crypto.subtle.importKey('raw', buf(utf8(password)), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', hash: 'SHA-256', salt: buf(salt), iterations },
    base,
    { name: 'AES-GCM', length: 256 },
    false, // never extractable
    ['encrypt', 'decrypt'],
  );
}

async function seal(key: CryptoKey, name: string, plain: Uint8Array): Promise<Uint8Array> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: buf(utf8(name)) }, key, buf(plain)));
  const out = new Uint8Array(12 + ct.length);
  out.set(iv);
  out.set(ct, 12);
  return out;
}

async function open(key: CryptoKey, name: string, sealed: Uint8Array): Promise<Uint8Array> {
  const pt = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: buf(sealed.slice(0, 12)), additionalData: buf(utf8(name)) }, key, buf(sealed.slice(12)));
  return new Uint8Array(pt);
}

export class Vault {
  private constructor(private readonly db: IDBDatabase, private key: CryptoKey | null) {}

  /** Whether amend Web has been set up in this browser. */
  static async exists(): Promise<boolean> {
    const db = await openDb();
    const m = await tx<Meta>(db, META, 'readonly', (s) => s.get('vault'));
    db.close();
    return !!m;
  }

  /** Makes a new vault (replacing any old one) protected by [password]. */
  static async create(password: string): Promise<Vault> {
    if (password.length < 8) throw new Error('Use at least 8 characters.');
    const db = await openDb();
    await tx(db, STORE, 'readwrite', (s) => s.clear());
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const key = await deriveKey(password, salt, PBKDF2_ITERATIONS);
    const meta: Meta = { salt, iterations: PBKDF2_ITERATIONS, check: await seal(key, CHECK, utf8(CHECK)) };
    await tx(db, META, 'readwrite', (s) => s.put(meta, 'vault'));
    return new Vault(db, key);
  }

  /** Opens the vault; throws on a wrong password. */
  static async unlock(password: string): Promise<Vault> {
    const db = await openDb();
    const meta = await tx<Meta>(db, META, 'readonly', (s) => s.get('vault'));
    if (!meta) throw new Error('Nothing set up in this browser yet.');
    const key = await deriveKey(password, meta.salt, meta.iterations);
    try {
      if (fromUtf8(await open(key, CHECK, meta.check)) !== CHECK) throw new Error();
    } catch {
      db.close();
      throw new Error('Wrong password.');
    }
    return new Vault(db, key);
  }

  /** Deletes everything amend Web keeps in this browser. */
  static async wipe(): Promise<void> {
    await new Promise<void>((resolve, reject) => {
      const req = indexedDB.deleteDatabase(DB);
      req.onsuccess = () => resolve();
      req.onerror = () => reject(req.error);
      req.onblocked = () => resolve();
    });
  }

  get unlocked(): boolean { return this.key !== null; }

  /** Forgets the key: nothing can be read until the password is entered again. */
  lock(): void {
    this.key = null;
    this.db.close();
  }

  private k(): CryptoKey {
    if (!this.key) throw new Error('locked');
    return this.key;
  }

  async put(name: string, value: unknown): Promise<void> {
    const sealed = await seal(this.k(), name, utf8(JSON.stringify(value)));
    await tx(this.db, STORE, 'readwrite', (s) => s.put(sealed, name));
  }

  async get<T>(name: string): Promise<T | undefined> {
    const sealed = await tx<Uint8Array>(this.db, STORE, 'readonly', (s) => s.get(name));
    if (!sealed) return undefined;
    return JSON.parse(fromUtf8(await open(this.k(), name, sealed))) as T;
  }

  async remove(name: string): Promise<void> {
    await tx(this.db, STORE, 'readwrite', (s) => s.delete(name));
  }

  async keys(prefix = ''): Promise<string[]> {
    const all = (await tx<IDBValidKey[]>(this.db, STORE, 'readonly', (s) => s.getAllKeys())) ?? [];
    return all.map(String).filter((k) => k.startsWith(prefix));
  }
}
