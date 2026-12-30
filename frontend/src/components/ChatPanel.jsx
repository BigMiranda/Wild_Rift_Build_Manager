import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { api, asset } from '../api.js';
import { EMPTY, heard, nameColor } from '../chat.js';
import { t } from '../i18n.js';
import './chat.css';

/** The chat as it comes. */
export function useChat(on = true) {
  const [chat, setChat] = useState(EMPTY);
  useEffect(() => {
    if (!on) return undefined;
    const source = new EventSource(asset('/api/aovivo/chat/mensagens'));     // it connects again by itself
    source.onmessage = (e) => { const said = JSON.parse(e.data); setChat((now) => heard(now, said)); };
    return () => source.close();
  }, [on]);
  return chat;
}

const emote = (id) => `https://static-cdn.jtvnw.net/emoticons/v2/${encodeURIComponent(id)}/default/dark/2.0`;

/** The messages, the newest at the bottom; where the user has scrolled up, it stays. */
export function Messages({ list }) {
  const box = useRef(null);
  const low = useRef(true);
  useLayoutEffect(() => { if (low.current && box.current) box.current.scrollTop = box.current.scrollHeight; }, [list]);
  return (
    <ol className="chat-lista" ref={box} onScroll={(e) => { const b = e.currentTarget; low.current = b.scrollHeight - b.scrollTop - b.clientHeight < 40; }}>
      {list.map((m) => (
        <li key={m.id}>
          <i className={m.de} title={m.de === 'twitch' ? 'Twitch' : 'YouTube'}>{m.de === 'twitch' ? 'T' : 'Y'}</i>
          {m.selos.map((s) => <em key={s} title={t(`chat.b.${s}`)}>{t(`chat.bs.${s}`)}</em>)}
          <b style={{ color: nameColor(m.cor, m.autor) }}>{m.autor}</b>
          <span>{m.partes.map((p, i) => (p.emote ? <img key={i} src={emote(p.emote)} alt={p.nome} title={p.nome} /> : <span key={i}>{p.texto}</span>))}</span>
        </li>
      ))}
    </ol>
  );
}

/** Twitch's and YouTube's chats together, in the Ao vivo (docs/ao-vivo-estudio.md). */
export default function ChatPanel() {
  const { mensagens, estado } = useChat();
  const [error, setError] = useState(null);
  const [write, setWrite] = useState({});
  if (!estado) return <section className="panel chat"><h4>{t('chat.title')}</h4></section>;
  const send = (patch) => api.post('/api/aovivo/chat', patch).then(() => setError(null)).catch((e) => setError(e.message));
  const field = (k) => ({
    value: write[k] ?? estado[k], onChange: (e) => setWrite((w) => ({ ...w, [k]: e.target.value })),
    onBlur: () => { if (write[k] != null && write[k] !== estado[k]) send({ [k]: write[k] }); },
    onKeyDown: (e) => { if (e.key === 'Enter') e.currentTarget.blur(); },
  });
  const line = (k, stage, why) => estado[k] && <span role="status" className={why ? 'se-warn' : 'muted'}>{k === 'twitch' ? 'Twitch' : 'YouTube'}: {why ?? t(`chat.s.${stage}`)}</span>;
  const none = !estado.twitch && !estado.youtube;
  return (
    <section className="panel chat" aria-label={t('chat.title')}>
      <header>
        <h4>{t('chat.title')}</h4>
        <button type="button" className={estado.ligado ? 'active' : 'primary'} aria-pressed={estado.ligado} disabled={none && !estado.ligado} onClick={() => send({ ligado: !estado.ligado })}>{t(estado.ligado ? 'chat.on' : 'chat.off')}</button>
      </header>
      {estado.ligado && <p className="small chat-estado">{line('twitch', estado.estadoTwitch, estado.avisoTwitch)} {line('youtube', estado.estadoYoutube, estado.avisoYoutube)}</p>}
      {estado.ligado && (mensagens.length ? <Messages list={mensagens} /> : <p className="muted small">{t('chat.quiet')}</p>)}
      <details open={none || undefined}>
        <summary>{t('chat.how')}</summary>
        <div className="chat-como">
          <label>{t('chat.twitch')} <input {...field('twitch')} placeholder="meucanal" spellCheck={false} maxLength={200} /></label>
          <label>{t('chat.youtube')} <input {...field('youtube')} placeholder="@meucanal" spellCheck={false} maxLength={200} /></label>
          <label><input type="checkbox" checked={estado.limpo} onChange={(e) => send({ limpo: e.target.checked })} /> {t('chat.clean')}</label>
          {!estado.chave && (
            <div className="small muted">
              <p>{t('chat.key')}</p>
              <ol><li>{t('chat.key1')}</li><li>{t('chat.key2')}</li><li>{t('chat.key3')}</li></ol>
            </div>
          )}
          {estado.chave && estado.youtube && <p className="small muted">{t('chat.quota', { n: estado.cota })}</p>}
        </div>
      </details>
      {error && <p className="se-warn small">{error}</p>}
    </section>
  );
}
