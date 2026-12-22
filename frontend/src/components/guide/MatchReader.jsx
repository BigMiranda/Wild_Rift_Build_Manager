import { useEffect, useRef, useState } from 'react';
import { api } from '../../api.js';
import { t } from '../../i18n.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import Icon from './GuideIcons.jsx';
import { ChampionSearch } from './GuideMenus.jsx';

const EMPTY = { opponent: [null], enemies: [null, null, null, null], allies: [null, null, null, null] };

/**
 * "Ler numa partida": the champions of a match, and the guide answers each of its conditions with them (the server reads
 * them as the simulated match does). `onAnswers` gets condition id -> yes / no; what is not told yet is left out.
 */
export default function MatchReader({ guide, onAnswers, onChampions }) {
  const [match, setMatch] = useState(EMPTY);
  const [slot, setSlot] = useState(null);   // [row, index]
  const [error, setError] = useState(null);
  const give = useRef(onAnswers);
  give.current = onAnswers;
  const all = Object.values(match).flat().filter(Boolean);
  useEffect(() => { onChampions?.(all); }, [JSON.stringify(match)]); // eslint-disable-line react-hooks/exhaustive-deps
  const key = JSON.stringify([match, guide.nodes]);
  useEffect(() => {
    if (!all.length) return undefined;
    let live = true;
    const timer = setTimeout(() => {
      const opponent = match.opponent[0];
      const allies = match.allies.filter(Boolean);
      api.post('/api/guides/respostas', {
        guide: { unitCode: guide.unitCode, nodes: guide.nodes },
        draft: { adversario: opponent, inimigos: [opponent, ...match.enemies].filter(Boolean), aliados: allies.length ? allies : null },
      }).then((a) => { if (live) { setError(null); give.current(a); } }).catch((e) => live && setError(e.message));
    }, 200);
    return () => { live = false; clearTimeout(timer); };
  }, [key]); // eslint-disable-line react-hooks/exhaustive-deps
  const set = (row, i, name) => { setMatch((m) => ({ ...m, [row]: m[row].map((x, k) => (k === i ? name : x)) })); setSlot(null); };

  return (
    <div className="gd-match">
      <p className="gm-none">{t('g.matchHelp')}</p>
      <div className="gd-teams">
        {Object.keys(EMPTY).map((row) => (
          <div key={row}><h6>{t(`g.match.${row}`)}</h6>
            <div className="gd-slots">
              {match[row].map((name, i) => (
                <button key={i} type="button" className={`gd-slot${slot?.[0] === row && slot[1] === i ? ' open' : ''}`} title={name ?? t('g.match.pick')} aria-label={name ?? t('g.match.pick')}
                  onClick={() => (name ? set(row, i, null) : setSlot([row, i]))}>
                  {name ? <ChampionAvatar name={name} size={36} /> : <Icon name="plus" size={14} />}
                </button>
              ))}
            </div>
          </div>
        ))}
        {all.length > 0 && <button type="button" className="gm-link" onClick={() => { setMatch(EMPTY); setSlot(null); }}>{t('g.match.clear')}</button>}
      </div>
      {slot && <div className="gd-pick"><ChampionSearch key={slot.join()} taken={all} onPick={(n) => set(slot[0], slot[1], n)} /></div>}
      {error && <p className="gd-error">{error}</p>}
    </div>
  );
}
