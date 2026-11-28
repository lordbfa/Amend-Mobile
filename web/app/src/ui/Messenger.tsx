// The app: chat list (chats and requests), a chat, and settings.
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { nip19 } from 'nostr-tools';
import { ChatMessage, Repo } from '../core/repo';

function useRepo(repo: Repo): number {
  const [tick, setTick] = useState(0);
  useEffect(() => repo.subscribe(() => setTick((t) => t + 1)), [repo]);
  return tick;
}

const HUES = [150, 200, 30, 280, 340, 100, 250, 10];
function Avatar({ peer, name }: { peer: string; name: string }) {
  const hue = HUES[parseInt(peer.slice(0, 2), 16) % HUES.length];
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => { if (ref.current) ref.current.style.background = `hsl(${hue} 45% 42%)`; }, [hue]);
  return <div class="avatar" ref={ref}>{(name.trim()[0] ?? '?').toUpperCase()}</div>;
}

const npubOf = (hex: string) => nip19.npubEncode(hex);
const time = (t: number) => new Date(t * 1000).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
const day = (t: number) => new Date(t * 1000).toLocaleDateString([], { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' });

export function Messenger({ repo, onLock, onUnlinked }: { repo: Repo; onLock: () => void; onUnlinked: () => void }) {
  useRepo(repo);
  const [open, setOpen] = useState<string | null>(null);
  const [tab, setTab] = useState<'chats' | 'requests'>('chats');
  const [sheet, setSheet] = useState<'new' | 'settings' | null>(null);

  // notifications while the tab is in the background
  useEffect(() => {
    repo.onNotify = (peer, m, request) => {
      if (document.visibilityState === 'visible' && peer === open) return;
      if ('Notification' in window && Notification.permission === 'granted') {
        const n = new Notification(request ? 'New message request' : repo.displayName(peer), {
          body: request ? `${repo.displayName(peer)} wants to chat` : m.type === 'text' ? m.text.slice(0, 120) : 'New message',
          tag: peer, icon: '/icon.svg',
        });
        n.onclick = () => { window.focus(); setOpen(peer); n.close(); };
      }
    };
    return () => { repo.onNotify = null; };
  }, [repo, open]);

  const peers = [...repo.chats.keys()].sort((a, b) => lastAt(repo, b) - lastAt(repo, a));
  const chats = peers.filter((p) => repo.isAccepted(p));
  const requests = peers.filter((p) => !repo.isAccepted(p) && (repo.chats.get(p)?.length ?? 0) > 0);
  const shown = tab === 'chats' ? chats : requests;
  const unreadTotal = chats.reduce((n, p) => n + repo.unreadCount(p), 0);

  useEffect(() => { document.title = unreadTotal ? `(${unreadTotal}) amend Web` : 'amend Web'; }, [unreadTotal]);

  return (
    <div class={'shell' + (open ? ' chat-open' : '')}>
      <aside class="side">
        <div class="side-head">
          <div class="brand"><img src="/icon.svg" alt="" /> amend</div>
          <div class="spacer" />
          <button class="icon-btn" title="New chat" aria-label="New chat" onClick={() => setSheet('new')}>✎</button>
          <button class="icon-btn" title="Settings" aria-label="Settings" onClick={() => setSheet('settings')}>⚙</button>
        </div>
        <div class="tabs">
          <button class={'tab' + (tab === 'chats' ? ' on' : '')} onClick={() => setTab('chats')}>Chats</button>
          <button class={'tab' + (tab === 'requests' ? ' on' : '')} onClick={() => setTab('requests')}>
            Requests{requests.length ? ` (${requests.length})` : ''}
          </button>
        </div>
        <div class="list">
          {shown.length === 0 ? (
            <div class="empty">{tab === 'chats' ? 'No chats yet. New messages arrive here; start one with ✎.' : 'No message requests.'}</div>
          ) : shown.map((p) => {
            const last = [...(repo.chats.get(p) ?? [])].reverse().find((m) => m.type !== 'notice');
            const unread = repo.unreadCount(p);
            return (
              <div class={'item' + (p === open ? ' on' : '')} key={p} onClick={() => setOpen(p)}>
                <Avatar peer={p} name={repo.displayName(p)} />
                <div class="meta">
                  <div class="name">{repo.displayName(p)}</div>
                  <div class="last">{last ? (last.fromMe ? 'You: ' : '') + preview(last) : 'No messages yet'}</div>
                </div>
                {unread && tab === 'chats' ? <span class="badge">{unread}</span> : null}
              </div>
            );
          })}
        </div>
      </aside>
      <main class="main">
        {open ? <Chat key={open} repo={repo} peer={open} back={() => setOpen(null)} /> : (
          <div class="placeholder"><div>
            <p><strong>amend Web</strong></p>
            <p class="small">Messages are end-to-end encrypted. This browser is a linked device of your account.</p>
          </div></div>
        )}
      </main>
      {sheet === 'new' ? <NewChat repo={repo} close={() => setSheet(null)} opened={(p) => { setSheet(null); setTab('chats'); setOpen(p); }} /> : null}
      {sheet === 'settings' ? <Settings repo={repo} close={() => setSheet(null)} onLock={onLock} onUnlinked={onUnlinked} /> : null}
    </div>
  );
}

const lastAt = (repo: Repo, p: string) => repo.chats.get(p)?.at(-1)?.createdAt ?? 0;

function preview(m: ChatMessage): string {
  if (m.type === 'unsent') return 'Message unsent';
  if (m.type === 'sos') return '🆘 SOS';
  return m.text.replace(/\s+/g, ' ').slice(0, 80);
}

function Chat({ repo, peer, back }: { repo: Repo; peer: string; back: () => void }) {
  useRepo(repo);
  const [text, setText] = useState('');
  const [replyTo, setReplyTo] = useState<ChatMessage | null>(null);
  const [editing, setEditing] = useState<ChatMessage | null>(null);
  const [menu, setMenu] = useState<'code' | null>(null);
  const list = useRef<HTMLDivElement>(null);
  const messages = repo.chats.get(peer) ?? [];
  const accepted = repo.isAccepted(peer);
  const prot = repo.protectionOf(peer);
  const byId = useMemo(() => new Map(messages.map((m) => [m.id, m])), [messages]);

  useEffect(() => {
    list.current?.scrollTo({ top: list.current.scrollHeight });
    if (document.visibilityState === 'visible') void repo.markSeen(peer);
  }, [messages.length, peer]);

  useEffect(() => {
    const onVis = () => { if (document.visibilityState === 'visible') void repo.markSeen(peer); };
    document.addEventListener('visibilitychange', onVis);
    return () => document.removeEventListener('visibilitychange', onVis);
  }, [peer]);

  const send = async () => {
    const body = text.trim();
    if (!body) return;
    setText('');
    if (editing) { await repo.edit(peer, editing.id, body); setEditing(null); return; }
    const r = replyTo?.id;
    setReplyTo(null);
    await repo.sendText(peer, body, r);
  };

  let lastDay = '';
  return (
    <>
      <div class="chat-head">
        <button class="icon-btn" aria-label="Back" onClick={back}>←</button>
        <Avatar peer={peer} name={repo.displayName(peer)} />
        <div class="meta">
          <div class="name">{repo.displayName(peer)}</div>
          <div class={'prot ' + prot}>
            {prot === 'full' ? '🔒 Fully protected' : prot === 'basic' ? 'Not fully protected: their app doesn\'t support it yet' : "⚠ Can't reach their protection keys"}
          </div>
        </div>
        <button class="btn ghost small" onClick={() => setMenu('code')}>Security code</button>
      </div>
      <div class="msgs" ref={list}>
        {messages.map((m) => {
          const d = day(m.createdAt);
          const sep = d !== lastDay ? <div class="day">{(lastDay = d)}</div> : null;
          return (
            <>
              {sep}
              <Bubble key={m.id} m={m} quoted={m.replyTo ? byId.get(m.replyTo) : undefined} repo={repo}
                onReply={() => { setEditing(null); setReplyTo(m); }}
                onEdit={() => { setReplyTo(null); setEditing(m); setText(m.text); }} />
            </>
          );
        })}
      </div>
      {!accepted ? (
        <div class="request-bar">
          <p class="small" style={{ margin: '0 0 8px' }}><strong>{repo.displayName(peer)}</strong> wants to chat. They won't know you've seen their messages until you accept.</p>
          <div class="row">
            <button class="btn" onClick={() => repo.accept(peer)}>Accept</button>
            <button class="btn ghost" onClick={() => { repo.block(peer); back(); }}>Block</button>
            <button class="btn ghost" onClick={() => { repo.deleteChat(peer); back(); }}>Delete</button>
          </div>
        </div>
      ) : prot === 'unreachable' ? (
        <div class="request-bar small">Messages can't be sent right now: none of their devices' protection keys can be found. amend won't fall back to a less protected message. Try again later.</div>
      ) : (
        <div>
          {replyTo || editing ? (
            <div class="request-bar small row">
              <div class="spacer">{editing ? 'Editing your message' : `Replying to: ${preview(replyTo!)}`}</div>
              <button class="icon-btn" aria-label="Cancel" onClick={() => { setReplyTo(null); setEditing(null); setText(''); }}>✕</button>
            </div>
          ) : null}
          <div class="composer">
            <textarea class="field" rows={1} placeholder="Message" value={text}
              onInput={(e) => setText((e.target as HTMLTextAreaElement).value)}
              onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); void send(); } }} />
            <button class="btn" onClick={() => void send()} disabled={!text.trim()}>{editing ? 'Save' : 'Send'}</button>
          </div>
        </div>
      )}
      {menu === 'code' ? <SecurityCode repo={repo} peer={peer} close={() => setMenu(null)} /> : null}
    </>
  );
}

const REACTIONS = ['❤️', '👍', '😂', '🌱', '😮'];

function Bubble({ m, quoted, repo, onReply, onEdit }: { m: ChatMessage; quoted?: ChatMessage; repo: Repo; onReply: () => void; onEdit: () => void }) {
  if (m.type === 'notice') return <div class="bubble notice">{m.text}</div>;
  const reacts = Object.values(m.reactions ?? {});
  const status = m.fromMe ? ({ sending: '…', sent: '✓', delivered: '✓✓', seen: '✓✓ seen', failed: '⚠ not sent', received: '' } as const)[m.status] : '';
  return (
    <div class={'bubble' + (m.fromMe ? ' me' : '') + (m.type === 'unsent' ? ' unsent' : '') + (m.type === 'sos' ? ' sos' : '')}>
      {quoted ? <div class="quote">{preview(quoted)}</div> : null}
      {m.text}
      {m.link ? <div><a href={m.link} target="_blank" rel="noopener noreferrer">Open the location on a map</a></div> : null}
      <div class="time">{m.editedAt ? 'edited · ' : ''}{time(m.createdAt)} {status}</div>
      {reacts.length ? <div class="reacts">{reacts.join('')}</div> : null}
      {m.type !== 'unsent' ? (
        <div class="actions">
          {REACTIONS.map((r) => <button key={r} title={`React ${r}`} onClick={() => void repo.react(m.peer, m.id, m.reactions?.[repo.me] === r ? '-' : r)}>{r}</button>)}
          <button title="Reply" onClick={onReply}>↩</button>
          {repo.canEdit(m) ? <button title="Edit" onClick={onEdit}>✎</button> : null}
          {repo.canUnsend(m) ? <button title="Unsend" onClick={() => void repo.unsend(m.peer, m.id)}>🗑</button> : null}
        </div>
      ) : null}
    </div>
  );
}

function SecurityCode({ repo, peer, close }: { repo: Repo; peer: string; close: () => void }) {
  const code = useMemo(() => repo.safetyCode(peer), [peer]);
  return (
    <div class="sheet-bg" onClick={close}><div class="sheet" onClick={(e) => e.stopPropagation()}>
      <h2>Security code with {repo.displayName(peer)}</h2>
      <p class="muted small">Compare it with the code on their phone (in their chat with you, Security code). If all 60 digits match, nobody is in between.</p>
      <div class="code">{code.split(' ').map((g, i) => <span key={i}>{g}</span>)}</div>
      <p class="mono muted">{npubOf(peer)}</p>
      <div class="row end"><button class="btn" onClick={close}>Done</button></div>
    </div></div>
  );
}

function NewChat({ repo, close, opened }: { repo: Repo; close: () => void; opened: (p: string) => void }) {
  const [id, setId] = useState('');
  const [error, setError] = useState('');
  const go = () => {
    try {
      opened(repo.startChat(id, (s) => {
        try { const d = nip19.decode(s.replace(/^nostr:/, '')); return d.type === 'npub' ? (d.data as string) : d.type === 'nprofile' ? d.data.pubkey : null; } catch { return null; }
      }));
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    }
  };
  return (
    <div class="sheet-bg" onClick={close}><div class="sheet" onClick={(e) => e.stopPropagation()}>
      <h2>New chat</h2>
      <label class="lbl" for="npub">Their amend ID</label>
      <input id="npub" class="field mono" placeholder="npub1…" value={id} autofocus onInput={(e) => setId((e.target as HTMLInputElement).value)} onKeyDown={(e) => { if (e.key === 'Enter') go(); }} />
      {error ? <div class="error">{error}</div> : null}
      <div class="row end" style={{ marginTop: '16px' }}>
        <button class="btn ghost" onClick={close}>Cancel</button>
        <button class="btn" onClick={go} disabled={!id.trim()}>Open chat</button>
      </div>
    </div></div>
  );
}

function Settings({ repo, close, onLock, onUnlinked }: { repo: Repo; close: () => void; onLock: () => void; onUnlinked: () => void }) {
  useRepo(repo);
  const [confirm, setConfirm] = useState(false);
  const [notif, setNotif] = useState(typeof Notification !== 'undefined' ? Notification.permission : 'denied');
  const info = repo.deviceInfo();
  return (
    <div class="sheet-bg" onClick={close}><div class="sheet" onClick={(e) => e.stopPropagation()}>
      <h2>Settings</h2>
      <label class="lbl">Your amend ID</label>
      <div class="mono">{npubOf(repo.me)}</div>

      <div class="toggle">
        <span>Read receipts</span>
        <input type="checkbox" checked={repo.settings.readReceipts} onChange={(e) => { repo.settings.readReceipts = (e.target as HTMLInputElement).checked; void repo.save(); }} />
      </div>
      <div class="toggle">
        <span>Notifications while amend Web is open</span>
        {notif === 'granted' ? <span class="muted small">On</span> : (
          <button class="btn ghost small" onClick={async () => setNotif(await Notification.requestPermission())} disabled={notif === 'denied'}>
            {notif === 'denied' ? 'Blocked in the browser' : 'Turn on'}
          </button>
        )}
      </div>

      <label class="lbl">Relays</label>
      {[...repo.relayStates].sort().map(([url, st]) => (
        <div class="relay" key={url}><span><span class={'dot ' + st} />{url.replace('wss://', '')}</span><span class="muted">{st}</span></div>
      ))}

      <label class="lbl">This browser</label>
      <p class="small muted" style={{ margin: 0 }}>Device {info.deviceId}, linked {new Date(info.linkedAt * 1000).toLocaleDateString()}. Your keys are kept here encrypted with your password.</p>

      <div class="row" style={{ marginTop: '18px' }}>
        <button class="btn ghost" onClick={onLock}>Lock now</button>
        <div class="spacer" />
        <button class="btn danger" onClick={() => setConfirm(true)}>Unlink this browser</button>
      </div>
      {confirm ? (
        <div class="note">
          This removes amend Web from this browser: your keys and the messages kept here are deleted, and your contacts are told this device is gone. Your phone keeps working.
          <div class="row end" style={{ marginTop: '10px' }}>
            <button class="btn ghost small" onClick={() => setConfirm(false)}>Cancel</button>
            <button class="btn danger small" onClick={async () => { await repo.unlink(); onUnlinked(); }}>Unlink</button>
          </div>
        </div>
      ) : null}
      <div class="row end" style={{ marginTop: '14px' }}><button class="btn" onClick={close}>Done</button></div>
    </div></div>
  );
}
