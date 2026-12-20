import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import ItemIcon from '../components/ItemIcon.jsx';

const pct = (v) => `${Math.round((v ?? 0) * 100)}%`;

/** Where a champion's archetypes came from, in words. */
function originText(track) {
  const mine = Object.entries(track.mine ?? {});
  const author = mine.length ? t('track.author', { list: mine.map(([k, n]) => `${n} ${k}`).join(', ') }) : '';
  if (track.origin === 'reais') return t('track.origin.reais', { n: track.builds }) + author;
  return t(`track.origin.${track.origin}`, { n: track.builds }) + author;
}

/** One champion: its lanes, and the editor of its archetypes. */
function TrackRow({ track, names, idOf, max, onSaved }) {
  const [editing, setEditing] = useState(false);
  const [pick, setPick] = useState(track.lanes.map((l) => l.archetype));
  const [error, setError] = useState(null);
  const save = async (list) => {
    setError(null);
    try {
      onSaved(await api.put(`/api/trilho/${encodeURIComponent(track.champion)}`, { arquetipos: list }));
      setEditing(false);
    } catch (e) {
      setError(e.message);
    }
  };
  const toggle = (k) => setPick((p) => (p.includes(k) ? p.filter((x) => x !== k) : p.length >= max ? p : [...p, k]));
  return (
    <>
    <tr>
      <td className="l"><b>{track.champion}</b><div className="muted small">{track.cls ?? '—'}{track.subclass ? ` · ${track.subclass}` : ''}</div></td>
      <td className="l small">{originText(track)}</td>
      <td className="l">
        {!track.lanes.length && <span className="muted">{t('track.none')}</span>}
        {track.lanes.map((l) => (
          <div key={l.archetype} className="track-lane">
            <span className="tag">{names[l.archetype] ?? l.archetype}</span>
            {track.origin !== 'usuario' && <small className="muted"> {pct(l.share)}</small>}
            <span className="track-core" title={t('track.coreHelp')}>
              {l.core.map((n) => <span key={n} title={n}><ItemIcon id={idOf[n]} size={24} /></span>)}
              {l.boots && <span title={l.boots}><ItemIcon id={idOf[l.boots]} size={24} /></span>}
            </span>
            <small className="muted"> {t('track.items', { n: l.items.length, own: l.ownBuilds, all: l.poolBuilds })}</small>
          </div>
        ))}
      </td>
      <td className="l">
        {!editing && (
          <button type="button" className="secondary" onClick={() => { setPick(track.lanes.map((l) => l.archetype)); setEditing(true); }}>{t('track.edit')}</button>
        )}
      </td>
    </tr>
    {editing && (
      <tr>
        <td colSpan={4} className="l">
          <div className="track-edit">
            <span className="muted small">{t('track.pick', { max })}</span>
            <span className="chips">
              {Object.entries(names).map(([k, n]) => (
                <button type="button" key={k} className={pick.includes(k) ? 'active' : ''} aria-pressed={pick.includes(k)} onClick={() => toggle(k)}>{n}</button>
              ))}
            </span>
            <div>
              <button type="button" onClick={() => save(pick)} disabled={!pick.length}>{t('track.save')}</button>{' '}
              {track.origin === 'usuario' && <button type="button" className="secondary" onClick={() => save([])}>{t('track.reset')}</button>}{' '}
              <button type="button" className="secondary" onClick={() => setEditing(false)}>{t('track.cancel')}</button>
            </div>
            {error && <p className="error small">{error}</p>}
          </div>
        </td>
      </tr>
    )}
  </>
  );
}

/** Admin › Trilhos (Rodada 33): each champion's archetypes from the real builds, the core, and the user's correction. */
export default function Tracks({ items }) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [filter, setFilter] = useState('');
  const [origin, setOrigin] = useState('');
  useEffect(() => {
    api.get('/api/trilho').then(setData).catch((e) => setError(e.message));
  }, []);
  const idOf = useMemo(() => Object.fromEntries((items ?? []).map((i) => [i.name, i.id])), [items]);
  if (error) return <div className="main"><p className="error">{error}</p></div>;
  if (!data) return <div className="main"><p className="muted">{t('track.loading')}</p></div>;
  const rows = data.trilhos.filter((tr) => (!filter || tr.champion.toLowerCase().includes(filter.toLowerCase()))
    && (!origin || tr.origin === origin));
  const saved = (tr) => setData((d) => ({ ...d, trilhos: d.trilhos.map((x) => (x.champion === tr.champion ? tr : x)) }));
  return (
    <div className="main">
      <section className="panel">
        <h3>{t('track.title')}</h3>
        <p className="muted small">{t('track.help', { lock: pct(data.trava), min: data.minimo_builds })}</p>
        <div className="row">
          <input placeholder={t('track.filter')} value={filter} onChange={(e) => setFilter(e.target.value)} />{' '}
          <select value={origin} onChange={(e) => setOrigin(e.target.value)}>
            <option value="">{t('track.allOrigins')}</option>
            {['reais', 'subclasse', 'classe', 'usuario', 'sem'].map((o) => <option key={o} value={o}>{t(`track.originName.${o}`)}</option>)}
          </select>
        </div>
        <table className="data">
          <thead><tr><th className="l">{t('track.champion')}</th><th className="l">{t('track.from')}</th><th className="l">{t('track.lanes')}</th><th className="l" /></tr></thead>
          <tbody>
            {rows.map((tr) => <TrackRow key={tr.champion} track={tr} names={data.arquetipos} idOf={idOf} max={3} onSaved={saved} />)}
          </tbody>
        </table>
      </section>
    </div>
  );
}
