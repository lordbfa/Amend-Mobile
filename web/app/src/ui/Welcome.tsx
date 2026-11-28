// First visit: what amend Web is, then link it to the phone and choose a password.
import { useEffect, useRef, useState } from 'preact/hooks';
import jsQR from 'jsqr';
import { LinkCode, parseLink } from '../core/link';
import { Vault } from '../core/vault';
import { Repo } from '../core/repo';

type Step = 'intro' | 'code' | 'password';

export function Welcome({ onLinked }: { onLinked: (v: Vault, r: Repo) => void }) {
  const [step, setStep] = useState<Step>('intro');
  const [code, setCode] = useState<LinkCode | null>(null);

  if (step === 'intro') return <Intro next={() => setStep('code')} />;
  if (step === 'code' || !code) return <LinkStep onCode={(c) => { setCode(c); setStep('password'); }} back={() => setStep('intro')} />;
  return <PasswordStep code={code} onLinked={onLinked} back={() => setStep('code')} />;
}

function Brand() {
  return <div class="brand"><img src="/icon.svg" alt="" /> amend Web</div>;
}

function Intro({ next }: { next: () => void }) {
  return (
    <div class="center"><div class="card">
      <Brand />
      <h1>Your amend chats, in the browser</h1>
      <p class="muted">amend Web becomes another device of your account, like a second phone. Messages are end-to-end encrypted here too, with Full protection.</p>
      <div class="note">
        <strong>Before you link:</strong> this browser will hold your account's secret key and protection keys,
        encrypted with a password you choose. A phone keeps them in hardware; a browser can't, so use amend Web
        only on a computer you trust. Old messages don't come over: only new ones arrive here.
      </div>
      <div class="row end"><button class="btn" onClick={next}>Link with my phone</button></div>
    </div></div>
  );
}

function LinkStep({ onCode, back }: { onCode: (c: LinkCode) => void; back: () => void }) {
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const [scanning, setScanning] = useState(false);

  const use = (value: string) => {
    try {
      const c = parseLink(value);
      if (!c.identity) throw new Error('Turn on Full protection on your phone first (Settings → Security & transparency), then show the code again.');
      onCode(c);
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    }
  };

  return (
    <div class="center"><div class="card">
      <Brand />
      <h2 style={{ marginTop: '12px' }}>Link with your phone</h2>
      <ol class="steps">
        <li>On your phone, open amend and go to <strong>You → Link another phone</strong>.</li>
        <li>Scan the code with this computer's camera, or copy the code text and paste it here.</li>
      </ol>
      {scanning ? <Scanner onResult={(v) => { setScanning(false); use(v); }} onError={(m) => { setScanning(false); setError(m); }} /> : null}
      <label class="lbl" for="code">Link code</label>
      <textarea id="code" class="field mono" rows={3} value={text} onInput={(e) => setText((e.target as HTMLTextAreaElement).value)} placeholder="amend-link:nsec1…" autocomplete="off" spellcheck={false} />
      {error ? <div class="error">{error}</div> : null}
      <div class="row" style={{ marginTop: '16px' }}>
        <button class="btn ghost" onClick={back}>Back</button>
        <div class="spacer" />
        <button class="btn ghost" onClick={() => { setError(''); setScanning(!scanning); }}>{scanning ? 'Stop camera' : 'Scan with camera'}</button>
        <button class="btn" disabled={!text.trim()} onClick={() => use(text)}>Continue</button>
      </div>
    </div></div>
  );
}

/** Reads a QR code from the camera (nothing leaves the browser). */
function Scanner({ onResult, onError }: { onResult: (v: string) => void; onError: (m: string) => void }) {
  const video = useRef<HTMLVideoElement>(null);
  useEffect(() => {
    let stream: MediaStream | null = null;
    let raf = 0;
    let done = false;
    const canvas = document.createElement('canvas');
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    (async () => {
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' }, audio: false });
      } catch {
        onError("The camera couldn't be opened. Paste the code instead.");
        return;
      }
      const v = video.current!;
      v.srcObject = stream;
      await v.play();
      const tick = () => {
        if (done) return;
        if (v.videoWidth && ctx) {
          canvas.width = v.videoWidth;
          canvas.height = v.videoHeight;
          ctx.drawImage(v, 0, 0);
          const img = ctx.getImageData(0, 0, canvas.width, canvas.height);
          const qr = jsQR(img.data, img.width, img.height);
          if (qr?.data?.startsWith('amend-link:')) { done = true; onResult(qr.data); return; }
        }
        raf = requestAnimationFrame(tick);
      };
      tick();
    })();
    return () => { done = true; cancelAnimationFrame(raf); stream?.getTracks().forEach((t) => t.stop()); };
  }, []);
  return <div class="video-box"><video ref={video} muted playsInline /></div>;
}

function PasswordStep({ code, onLinked, back }: { code: LinkCode; onLinked: (v: Vault, r: Repo) => void; back: () => void }) {
  const [pw, setPw] = useState('');
  const [pw2, setPw2] = useState('');
  const [age, setAge] = useState<'adult' | 'teen' | ''>('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const submit = async (e: Event) => {
    e.preventDefault();
    setError('');
    if (pw.length < 8) { setError('Use at least 8 characters.'); return; }
    if (pw !== pw2) { setError("The passwords don't match."); return; }
    if (!age) { setError('Choose your age group.'); return; }
    setBusy(true);
    try {
      const vault = await Vault.create(pw);
      const repo = await Repo.link(vault, code, age === 'teen');
      onLinked(vault, repo);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
      setBusy(false);
    }
  };

  return (
    <div class="center"><form class="card" onSubmit={submit}>
      <Brand />
      <h2 style={{ marginTop: '12px' }}>Choose a password for this browser</h2>
      <p class="muted small">It encrypts everything amend Web keeps here. You'll enter it each time you open amend Web. It isn't sent anywhere and can't be recovered: if you forget it, link the browser again.</p>
      <label class="lbl" for="pw">Password</label>
      <input id="pw" class="field" type="password" autocomplete="new-password" value={pw} onInput={(e) => setPw((e.target as HTMLInputElement).value)} />
      <label class="lbl" for="pw2">Repeat it</label>
      <input id="pw2" class="field" type="password" autocomplete="new-password" value={pw2} onInput={(e) => setPw2((e.target as HTMLInputElement).value)} />
      <label class="lbl">Your age</label>
      <div class="row small">
        <label><input type="radio" name="age" checked={age === 'adult'} onChange={() => setAge('adult')} /> 18 or older</label>
        <label><input type="radio" name="age" checked={age === 'teen'} onChange={() => setAge('teen')} /> 13 to 17</label>
      </div>
      <p class="muted small">Under 18, only people you accept can message you. The answer stays in this browser. amend isn't for children under 13.</p>
      {error ? <div class="error">{error}</div> : null}
      <div class="row" style={{ marginTop: '16px' }}>
        <button type="button" class="btn ghost" onClick={back} disabled={busy}>Back</button>
        <div class="spacer" />
        <button type="submit" class="btn" disabled={busy}>{busy ? 'Linking…' : 'Link this browser'}</button>
      </div>
    </form></div>
  );
}
