import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';

import { loadChampions } from '../championList.js';

export { loadChampions };

const plain = (s) => String(s ?? '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

export { ChampionAvatar } from './ChampionAvatar.jsx';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import ProfileTags, { useProfileFilter } from './ProfileTags.jsx';

/**
 * Unit field of the build: the current champion as a button, opening a searchable grid of every champion (name,
 * title or the name of a passive / ability) plus the other units (ragdoll).
 */
export default function ChampionPicker({ units, value, onChange }) {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [champs, setChamps] = useState([]);
  const input = useRef(null);
  // Rodada 28, part 7: the filters by profile, style and plan (the tags are asked when the grid opens)
  const pf = useProfileFilter(open);
  const tags = pf.tags;
  useEffect(() => { loadChampions().then(setChamps).catch(() => setChamps([])); }, []);
  useEffect(() => {
    if (!open) return undefined;
    setQuery('');
    setTimeout(() => input.current?.focus(), 0);
    const onKey = (e) => { if (e.key === 'Escape') setOpen(false); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open]);

  const byCode = useMemo(() => new Map(champs.map((c) => [c.code, c])), [champs]);
  const entries = useMemo(() => units.map((u) => ({ ...u, champ: byCode.get(u.code) })), [units, byCode]);
  const shown = useMemo(() => {
    const q = plain(query).trim();
    const byProfile = entries.filter((e) => pf.test(e.name));
    if (!q) return byProfile;
    return byProfile.filter((e) => [e.name, e.champ?.titulo, ...(e.champ?.habilidades ?? [])].some((s) => plain(s).includes(q)));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [entries, query, pf.key]);
  const current = entries.find((e) => e.code === value);
  const pick = (code) => { onChange(code); setOpen(false); };

  return (
    <>
      <button type="button" className="champ-pick-btn" onClick={() => setOpen(true)} title={t('picker.change')}>
        <ChampionAvatar name={current?.name} size={26} />
        <span className="champ-pick-name">{current?.name ?? value}</span>
        <span aria-hidden="true">▾</span>
      </button>
      {open && (
        <div className="prep-overlay champ-picker" role="dialog" aria-label={t('picker.title')}>
          <div className="prep-overlay-head">
            <button className="prep-back" onClick={() => setOpen(false)} aria-label={t('prep.back')}>
              <span aria-hidden="true">‹</span> {t('picker.title')}
            </button>
            <input ref={input} className="champ-search" type="search" value={query} placeholder={t('picker.search')}
              aria-label={t('picker.search')} onChange={(e) => setQuery(e.target.value)}
              onKeyDown={(e) => { if (e.key === 'Enter' && shown[0]) pick(shown[0].code); }} />
            {pf.selects}
            <small className="muted">{t('picker.count', { n: shown.length })}</small>
          </div>
          <ul className="champ-grid">
            {shown.map((e) => {
              const hit = query && e.champ?.habilidades?.find((s) => plain(s).includes(plain(query).trim()));
              return (
                <li key={e.code}>
                  <button className={`champ-tile${e.code === value ? ' selected' : ''}`} onClick={() => pick(e.code)}
                    title={e.champ ? `${e.name} — ${e.champ.titulo}\n${e.champ.habilidades.join(' · ')}` : e.name}>
                    <ChampionAvatar name={e.name} size={56} />
                    <span className="champ-tile-name">{e.name}</span>
                    <small className="champ-tile-title">{hit || e.champ?.titulo || ''}</small>
                    {tags?.[e.name] && <ProfileTags champion={e.name} compact still />}
                    {e.champ?.efeitos > 0 && <span className="champ-tile-badge" title={t('champ.effectsCount', { n: e.champ.efeitos })}>{e.champ.efeitos}</span>}
                  </button>
                </li>
              );
            })}
          </ul>
          {!shown.length && <p className="muted">{t('picker.none')}</p>}
        </div>
      )}
    </>
  );
}
