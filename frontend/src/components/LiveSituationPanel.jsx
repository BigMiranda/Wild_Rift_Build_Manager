import { useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { teamKey } from '../liveGame.js';
import { downFor, mapOf } from '../liveMap.js';

/** The live game as the situation reads it: the ally's side as team 0, each player's spot, health, items and spells. */
export function situationOf(game, ally, enemy, selected, now) {
  const players = [];
  let allyIndex = -1;
  [[ally, 0], [enemy, 1]].forEach(([side, team]) => {
    (game?.[teamKey(side)]?.players ?? []).forEach((p, i) => {
      if (!p.champion) return;
      const m = mapOf(p);
      if (selected && selected.side === side && selected.index === i) allyIndex = players.length;
      players.push({
        champion: p.champion, team, items: p.items ?? [], level: p.level ?? null, kills: p.kills ?? 0, deaths: p.deaths ?? 0,
        x: m.x, y: m.y, hp: m.hp, noFlash: downFor(m.flashAt, now, 150) > 0, noUlt: downFor(m.ultAt, now, 90) > 0,
      });
    });
  });
  const taken = {};
  (game?.events ?? []).forEach((e) => {
    if (['dragao', 'arauto', 'barao'].includes(e.kind)) taken[e.kind] = Math.max(taken[e.kind] ?? 0, e.t ?? 0);
  });
  // Rodada 27: the gold difference for the predicted WPA, only when the user read every player's gold
  const golds = [[ally, 1], [enemy, -1]].flatMap(([side, sign]) => (game?.[teamKey(side)]?.players ?? [])
    .filter((p) => p.champion).map((p) => (p.gold == null ? null : sign * p.gold)));
  const goldDiff = golds.length && golds.every((g) => g != null) ? golds.reduce((a, b) => a + b, 0) : null;
  return { players, ally: allyIndex, second: now, taken, goldDiff };
}

/**
 * Rodada 23, part 2: "Qual a melhor forma de jogar agora?" for the selected ally: the options ordered by their value for
 * the team in gold equivalent, each with its measured reason and the confidence.
 */
export default function LiveSituationPanel({ game, ally, enemy, selected, now }) {
  const [answer, setAnswer] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const isAlly = selected && selected.side === ally;
  const ask = async () => {
    setBusy(true);
    setError(null);
    try {
      setAnswer(await api.post('/api/draft/situacao', situationOf(game, ally, enemy, selected, now)));
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <section className="panel live-situation">
      <h4>{t('sit.title')}</h4>
      <div className="row">
        <button className="primary" disabled={busy || !isAlly} onClick={ask}>{busy ? t('sit.busy') : t('sit.ask')}</button>
        {!isAlly && <small className="muted">{t('sit.pickAlly')}</small>}
      </div>
      {error && <div className="error">{error}</div>}
      {answer && (
        <>
          <ol className="sit-options">
            {answer.options.map((o) => (
              <li key={o.key} className={o.applies ? '' : 'muted'}>
                <b>{o.name}</b> {o.wpa != null && <span className={o.wpa >= 0 ? 'good' : 'bad'} title={t('live.sit.wpaTitle')}>{o.wpa >= 0 ? '+' : ''}{(o.wpa * 100).toFixed(1).replace('.', ',')} pp </span>}<span className={o.value >= 0 ? 'good' : 'bad'}>{o.wpa != null ? '(' : ''}{o.value >= 0 ? '+' : ''}{Math.round(o.value)}{o.wpa != null ? ` ${t('live.sit.gold')})` : ''}</span>
                <br /><small>{o.why}</small>
              </li>
            ))}
          </ol>
          <p className="small muted">{t('sit.confidence')}: {answer.confidence} · {t('sit.fights', { n: answer.fights })}</p>
          {answer.notes?.length > 0 && <ul className="small muted">{answer.notes.map((n, i) => <li key={i}>{n}</li>)}</ul>}
        </>
      )}
    </section>
  );
}
