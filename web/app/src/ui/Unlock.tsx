// Returning visit: the password opens the vault.
import { useState } from 'preact/hooks';
import { Vault } from '../core/vault';
import { Repo } from '../core/repo';

export function Unlock({ onUnlocked, onWiped }: { onUnlocked: (v: Vault, r: Repo) => void; onWiped: () => void }) {
  const [pw, setPw] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [confirmWipe, setConfirmWipe] = useState(false);

  const submit = async (e: Event) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      const vault = await Vault.unlock(pw);
      onUnlocked(vault, await Repo.open(vault));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
      setBusy(false);
    }
  };

  return (
    <div class="center"><form class="card" onSubmit={submit}>
      <div class="brand"><img src="/icon.svg" alt="" /> amend Web</div>
      <h2 style={{ marginTop: '12px' }}>Enter your password</h2>
      <input class="field" type="password" autocomplete="current-password" autofocus value={pw} onInput={(e) => setPw((e.target as HTMLInputElement).value)} aria-label="Password" />
      {error ? <div class="error">{error}</div> : null}
      <div class="row" style={{ marginTop: '16px' }}>
        <button type="button" class="btn ghost small" onClick={() => setConfirmWipe(true)} disabled={busy}>Forgot it?</button>
        <div class="spacer" />
        <button type="submit" class="btn" disabled={busy || !pw}>{busy ? 'Opening…' : 'Open'}</button>
      </div>
      {confirmWipe ? (
        <div class="note">
          The password can't be recovered. You can remove amend Web from this browser and link it again from your phone.
          Messages kept only in this browser will be gone.
          <div class="row end" style={{ marginTop: '10px' }}>
            <button type="button" class="btn ghost small" onClick={() => setConfirmWipe(false)}>Cancel</button>
            <button type="button" class="btn danger small" onClick={async () => { await Vault.wipe(); onWiped(); }}>Remove from this browser</button>
          </div>
        </div>
      ) : null}
    </form></div>
  );
}
