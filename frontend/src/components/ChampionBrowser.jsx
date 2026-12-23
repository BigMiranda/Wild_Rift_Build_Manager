import { useState } from 'react';
import { t } from '../i18n.js';
import { search } from '../championPage.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import PlaceIcon from './PlaceIcon.jsx';

const LANES = ['Barão', 'Selva', 'Meio', 'Dragão', 'Suporte'];

/** The search by name and lane over the champions of `/api/campeoes`; `children(list, searching)` draws the result. */
export function ChampionSearch({ list, autoFocus = false, onEnter, children }) {
  const [text, setText] = useState('');
  const [lane, setLane] = useState(null);
  const shown = search(list, text, lane);
  return (
    <>
      <div className="cb-tools">
        <label className="cb-search">
          <PlaceIcon name="busca" />
          <input type="search" value={text} autoFocus={autoFocus} placeholder={t('home.search')} aria-label={t('home.search')}
            onChange={(e) => setText(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter' && shown[0]) onEnter?.(shown[0]); }} />
        </label>
        <div className="seg" role="group" aria-label={t('home.any')}>
          {LANES.map((l) => (
            <button key={l} type="button" aria-pressed={lane === l} onClick={() => setLane(lane === l ? null : l)}>{t(`lane.${l}`)}</button>
          ))}
        </div>
      </div>
      {shown.length === 0 ? <p className="muted">{t('home.none')}</p> : children(shown, !!text || !!lane)}
    </>
  );
}

/** Champions to mark (the enemies): portraits that stay pressed. */
export function ChampionToggles({ list, picked, max, onToggle }) {
  return (
    <ul className="cb-grid small">
      {list.map((c) => {
        const on = picked.includes(c.codigo);
        return (
          <li key={c.codigo}>
            <button type="button" className="cb-tile" aria-pressed={on} disabled={!on && picked.length >= max} onClick={() => onToggle(c.codigo)}>
              <ChampionAvatar name={c.nome} size={52} />
              <span className="cb-name">{c.nome}</span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}
