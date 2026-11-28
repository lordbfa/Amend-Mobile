// amend Web: which screen to show (another tab open, welcome and linking, unlock, the app).
import { useEffect, useState } from 'preact/hooks';
import { loadSignal } from '../core/signal';
import { Vault } from '../core/vault';
import { Repo } from '../core/repo';
import { Welcome } from './Welcome';
import { Unlock } from './Unlock';
import { Messenger } from './Messenger';

type Screen =
  | { kind: 'loading' }
  | { kind: 'otherTab' }
  | { kind: 'unsupported'; why: string }
  | { kind: 'welcome' }
  | { kind: 'unlock' }
  | { kind: 'app'; repo: Repo; vault: Vault };

/**
 * One tab at a time: two tabs writing the same Signal Protocol state would fork it and lose
 * messages. The Web Locks API holds the lock for as long as this tab is open.
 */
function holdTabLock(): Promise<boolean> {
  if (!('locks' in navigator)) return Promise.resolve(true);
  return new Promise((resolve) => {
    navigator.locks.request('amend-web-tab', { ifAvailable: true }, (lock) => {
      if (!lock) { resolve(false); return undefined; }
      resolve(true);
      return new Promise<void>(() => {}); // held until the tab closes
    });
  });
}

export function App() {
  const [screen, setScreen] = useState<Screen>({ kind: 'loading' });

  useEffect(() => {
    (async () => {
      if (!window.isSecureContext || !crypto.subtle || !('indexedDB' in window)) {
        setScreen({ kind: 'unsupported', why: 'This browser lacks what amend Web needs (a secure connection, Web Crypto and IndexedDB).' });
        return;
      }
      if (!(await holdTabLock())) { setScreen({ kind: 'otherTab' }); return; }
      try {
        await loadSignal();
      } catch {
        setScreen({ kind: 'unsupported', why: "amend Web's encryption (WebAssembly) couldn't start in this browser." });
        return;
      }
      setScreen({ kind: (await Vault.exists()) ? 'unlock' : 'welcome' });
    })();
  }, []);

  const opened = (vault: Vault, repo: Repo) => {
    repo.start();
    setScreen({ kind: 'app', repo, vault });
  };

  switch (screen.kind) {
    case 'loading':
      return <div class="center"><div class="muted">Opening amend…</div></div>;
    case 'otherTab':
      return (
        <div class="center"><div class="card">
          <h2>amend is open in another tab</h2>
          <p class="muted">Use that tab, or close it and reload this one. Only one tab at a time can use your keys.</p>
        </div></div>
      );
    case 'unsupported':
      return <div class="center"><div class="card"><h2>Can't run here</h2><p class="muted">{screen.why}</p></div></div>;
    case 'welcome':
      return <Welcome onLinked={opened} />;
    case 'unlock':
      return <Unlock onUnlocked={opened} onWiped={() => setScreen({ kind: 'welcome' })} />;
    case 'app':
      return (
        <Messenger
          repo={screen.repo}
          onLock={async () => { await screen.repo.close(); screen.vault.lock(); setScreen({ kind: 'unlock' }); }}
          onUnlinked={() => setScreen({ kind: 'welcome' })}
        />
      );
  }
}
