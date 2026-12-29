import { useEffect, useState } from 'react';
import { currentLang, t } from '../../i18n.js';
import { countdown, secondsLeft } from '../../obsScene.js';
import '../../pages/obs.css';

/** What the scene shows outside a match: the account's ranks in the build's place, and the pause over everything. */

const num = (v) => Number(v).toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR');

/** The account's two ranked queues (tier, points, the season's wins and losses) and "in queue", in a row or stacked. */
export function Ranks({ w, h, account, queueing }) {
  const queues = ['ranqueada', 'lendaria'].map((k) => [k, account?.filas?.[k]]).filter(([, q]) => q);
  const row = w / h >= 2.2;
  const cells = queues.length + (queueing ? 0.6 : 0);
  const u = row ? Math.min(h / 100, w / (Math.max(1, cells) * 560)) : Math.min(w / 380, h / (Math.max(1, cells) * 190));
  return (
    <div className={`ob ob-elos${row ? '' : ' standing'}`} style={{ '--u': `${u}px` }}>
      {queues.map(([k, q]) => (
        <div key={k} className="ob-elo">
          <p><small>{t(`air.q.${k}`)}</small><strong>{q.rotulo ?? '—'}</strong></p>
          <p>
            {q.vitorias != null && <span className="ob-saldo"><b>{q.exato ? '' : '~'}{t('air.wins', { n: q.vitorias })}</b> <i>{q.exato ? '' : '~'}{t('air.losses', { n: q.derrotas })}</i></span>}
            <small>{[q.pontos != null && t('air.points', { n: num(q.pontos) }), q.vitorias_pct != null && t('air.rate', { n: q.vitorias_pct })].filter(Boolean).join(' · ')}</small>
          </p>
        </div>
      ))}
      {queueing && <span className="ob-fila"><i />{t('air.queueing')}</span>}
    </div>
  );
}

/** The seconds left until `until`, drawn again only when they change. */
export function useSecondsLeft(until) {
  const [left, setLeft] = useState(() => secondsLeft(until, Date.now()));
  useEffect(() => {
    const read = () => setLeft(secondsLeft(until, Date.now()));
    read();
    const h = setInterval(read, 200);
    return () => clearInterval(h);
  }, [until]);
  return left;
}

/** The pause: a sentence and the time left; once it is over, "back any moment" until the user comes back. */
export function Pause({ x = 0, y = 0, w, h, until, text }) {
  const left = useSecondsLeft(until);
  return (
    <div className="ob ob-pausa" style={{ inset: 'auto', left: x, top: y, width: w, height: h, '--u': `${Math.min(h / 100, w / 130)}px` }}>
      {left > 0 ? <><p>{text.trim() || t('air.pauseText')}</p><strong>{countdown(left)}</strong></> : <p className="over">{t('air.backNow')}</p>}
    </div>
  );
}
