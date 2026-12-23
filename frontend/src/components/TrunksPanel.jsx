import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { navigateFrom } from '../router.js';
import { useBuild } from '../buildContext.jsx';
import ItemIcon from './ItemIcon.jsx';
import Help from './Help.jsx';

const n1 = (v) => (v == null ? '—' : Number(v).toFixed(1).replace('.', ','));

/** Where a trunk came from, in words (the track's origin). */
function originOf(k) {
  if (k.origin === 'reais') return t('trunk.origin.reais', { n: k.ownBuilds });
  return t(`track.origin.${k.origin}`, { n: k.ownBuilds });
}

/** Admin › Campanhas, "Troncos pelo trilho" (Rodada 33): one trunk per archetype of each champion, the suggestion beside it. */
export default function TrunksPanel({ items }) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [names, setNames] = useState('');
  const [suggest, setSuggest] = useState(true);
  const [filter, setFilter] = useState('');
  const timer = useRef(null);
  const { openDraft } = useBuild();
  const load = () => api.get('/api/trilho/troncos').then(setData).catch((e) => setError(e.message));
  useEffect(() => {
    load();
    return () => clearTimeout(timer.current);
  }, []);
  useEffect(() => {
    clearTimeout(timer.current);
    if (data?.tarefa?.running) timer.current = setTimeout(load, 3000);
  }, [data]);
  const idOf = useMemo(() => Object.fromEntries((items ?? []).map((i) => [i.name, i.id])), [items]);
  const start = async (force) => {
    setError(null);
    try {
      const campeoes = names.split(',').map((x) => x.trim()).filter(Boolean);
      await api.post('/api/trilho/troncos', { campeoes, sugestao: suggest, forcar: force });
      load();
    } catch (e) {
      setError(e.message);
    }
  };
  const stop = () => api.post('/api/trilho/troncos/parar').then(load);
  const job = data?.tarefa;
  const rows = (data?.troncos ?? []).filter((c) => !filter || c.champion.toLowerCase().includes(filter.toLowerCase()));
  const open = (k) => { if (openDraft(k.build)) navigateFrom('/build/grafico', null, t('trunk.back')); };
  const icons = (list) => list.map((n, i) => <span key={`${n}${i}`} title={n}><ItemIcon id={idOf[n]} size={26} /></span>);
  return (
    <section className="panel">
      <h2>{t('trunk.title')} <Help text={t('trunk.help')} /></h2>
      <div className="row">
        <label className="inline">{t('trunk.champions')}<input value={names} placeholder={t('trunk.all')} onChange={(e) => setNames(e.target.value)} /></label>
        <label className="check"><input type="checkbox" checked={suggest} onChange={(e) => setSuggest(e.target.checked)} />{t('trunk.suggest')}</label>
        <button type="button" disabled={job?.running} onClick={() => start(false)}>{t('trunk.start')}</button>
        <button type="button" className="secondary" disabled={job?.running} onClick={() => start(true)}>{t('trunk.redo')}</button>
        {job?.running && <button type="button" className="secondary" onClick={stop}>{t('trunk.stop')}</button>}
      </div>
      {job && job.state !== 'parado' && (
        <p className="muted small">
          {t(`trunk.state.${job.state}`)} · {t('trunk.progress', { done: job.done, total: job.total, skipped: job.skipped })}
          {job.current ? ` · ${job.current}` : ''}{job.seconds ? ` · ${Math.round(job.seconds)} s` : ''}{job.error ? ` · ${job.error}` : ''}
        </p>
      )}
      {error && <p className="error small">{error}</p>}
      {!!data?.troncos?.length && (
        <>
          <input placeholder={t('track.filter')} value={filter} onChange={(e) => setFilter(e.target.value)} />
          <div className="table-wrap"><table className="data">
            <thead><tr><th className="l">{t('track.champion')}</th><th className="l">{t('trunk.archetype')}</th><th className="l">{t('trunk.trunk')}</th>
              <th className="l">{t('trunk.suggestion')}</th><th /></tr></thead>
            <tbody>
              {rows.flatMap((c) => c.trunks.map((k, i) => (
                <tr key={`${c.champion}|${k.archetype}`}>
                  <td className="l">{i === 0 ? <b>{c.champion}</b> : ''}</td>
                  <td className="l"><span className="tag">{k.archetypeName}</span><div className="muted small">{originOf(k)}</div></td>
                  <td className="l"><span className="track-core">{icons(k.items)}</span>
                    <div className="muted small">{t('trunk.lock', { pct: Math.round((k.lock?.onTrack ?? 0) * 100) })}{k.total != null ? ` · ${t('trunk.note', { v: n1(k.total) })}` : ''}</div></td>
                  <td className="l small">
                    {!c.measured ? <span className="muted">{t('trunk.notMeasured')}</span>
                      : !k.suggestion ? <span className="muted">{t('trunk.noSuggestion')}</span>
                        : <span className="track-lane">{t('trunk.swap')} <span title={k.suggestion.out}><ItemIcon id={idOf[k.suggestion.out]} size={22} /></span> → <span title={k.suggestion.in}><ItemIcon id={idOf[k.suggestion.in]} size={22} /></span> <small className="muted">+{n1(k.suggestion.delta)}</small></span>}
                  </td>
                  <td><button type="button" className="secondary" onClick={() => open(k)}>{t('trunk.open')}</button></td>
                </tr>
              )))}
            </tbody>
          </table></div>
        </>
      )}
    </section>
  );
}
