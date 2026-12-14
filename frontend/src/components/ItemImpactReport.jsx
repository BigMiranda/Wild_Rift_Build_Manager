import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import ItemIcon from './ItemIcon.jsx';
import { useTask } from '../tasks.js';

/** The situations, in the backend's order (RealItemImpactModel.DIMENSIONS). */
const DIMS = [
  ['composicao', ['fisica', 'mista', 'magica']],
  ['defesa_inimiga', ['baixa', 'media', 'alta']],
  ['resistencia_inimiga', ['armadura', 'equilibrada', 'magica']],
  ['duracao', ['curta', 'media', 'longa']],
  ['posicao', ['1-2', '3+']],
];
const KINDS = ['dano_fisico', 'dano_magico', 'defesa', 'outros'];

/**
 * How each measure is shown: the value of an effect [mean, se] and its error, and whether a higher value is better.
 * History: dano (pp of the team's damage to champions), dano_ouro (% of damage per gold, the effect is a log ratio),
 * passa (pp of the damage aimed at the player that got through: lower is better), vitoria (pp). Simulation: dano and
 * sofrido (% of the player's own value with the item), vantagem (pp of the side's remaining health).
 */
const METRICS = {
  hist: {
    dano: { show: (v) => [100 * v[0], 100 * v[1]], unit: 'pp', up: true },
    dano_ouro: { show: (v) => [100 * (Math.exp(v[0]) - 1), 100 * v[1] * Math.exp(v[0])], unit: '%', up: true },
    passa: { show: (v) => [100 * v[0], 100 * v[1]], unit: 'pp', up: false },
    vitoria: { show: (v) => [100 * v[0], 100 * v[1]], unit: 'pp', up: true },
  },
  sim: {
    dano: { show: (v) => [v[0], v[1]], unit: '%', up: true },
    sofrido: { show: (v) => [v[0], v[1]], unit: '%', up: false },
    vantagem: { show: (v) => [100 * v[0], 100 * v[1]], unit: 'pp', up: true },
  },
};

const fmt = ([m, se]) => `${m > 0 ? '+' : ''}${m.toFixed(1)} ± ${se.toFixed(1)}`;
/** Past two standard errors: good or bad by the measure's direction; null when within the noise. */
const verdict = (c, spec) => {
  if (!c?.efeito) return null;
  const [m, se] = c.efeito;
  if (!(se > 0) || Math.abs(m) <= 2 * se) return null;
  return (m > 0) === spec.up ? 'good' : 'bad';
};

/** Holders' own value, as the history reads it (the comparison's other side is the class without the item). */
function holders(metric, c) {
  if (c?.portadores == null) return '';
  if (metric === 'dano_ouro') return t('ii.holdersPerGold', { v: Math.round(1000 * Math.exp(c.portadores)) });
  return t('ii.holders', { v: (100 * c.portadores).toFixed(0) });
}

/** The situations where the item did best and worst (by the effect over its error, the strongest first). */
function extremes(metrics, spec) {
  const cells = [];
  for (const [dim, values] of DIMS) {
    for (const v of values) {
      const c = metrics?.[dim]?.[v];
      if (c?.efeito && c.efeito[1] > 0) cells.push({ dim, v, z: c.efeito[0] / c.efeito[1], c });
    }
  }
  if (!cells.length) return [null, null];
  const sign = spec.up ? 1 : -1;
  cells.sort((a, b) => sign * (b.z - a.z));
  return [cells[0], cells[cells.length - 1]];
}

const situation = (x) => (x ? `${t(`ii.dim.${x.dim}`)}: ${t(`ii.val.${x.dim}.${x.v}`)}` : '—');

/** One table of items x situations for one measure. */
function ImpactTable({ data, source, metric, cuts }) {
  const spec = METRICS[source][metric];
  const [kind, setKind] = useState('');
  const [search, setSearch] = useState('');
  const [onlyStrong, setOnlyStrong] = useState(false);
  const [limit, setLimit] = useState(40);
  const rows = useMemo(() => {
    const f = search.trim().toLowerCase();
    const out = (data?.itens ?? []).filter((x) => x.metricas?.[metric]?.geral
      && (!kind || x.tipo === kind) && (!f || x.item.toLowerCase().includes(f))
      && (!onlyStrong || verdict(x.metricas[metric].geral, spec)
        || DIMS.some(([d, vs]) => vs.some((v) => verdict(x.metricas[metric]?.[d]?.[v], spec)))));
    const sign = spec.up ? 1 : -1;
    return out.sort((a, b) => sign * (b.metricas[metric].geral.efeito[0] - a.metricas[metric].geral.efeito[0]));
  }, [data, metric, kind, search, onlyStrong, spec]);

  const cell = (c, key) => {
    if (!c) return <td key={key} className="muted">·</td>;
    const v = verdict(c, spec);
    const title = `${t('rr.n')} ${c.n}${source === 'hist' ? ` · ${holders(metric, c)}` : ''}`;
    return <td key={key} className={`ii-cell${v ? ` ${v}` : ' muted'}`} title={title}>{fmt(spec.show(c.efeito))}</td>;
  };

  return (
    <>
      <div className="row small" style={{ gap: 8, flexWrap: 'wrap' }}>
        <select value={kind} onChange={(e) => setKind(e.target.value)}>
          <option value="">{t('ii.allKinds')}</option>
          {KINDS.map((k) => <option key={k} value={k}>{t(`ii.kind.${k}`)}</option>)}
        </select>
        <input type="search" value={search} placeholder={t('ii.search')} onChange={(e) => setSearch(e.target.value)} />
        <label><input type="checkbox" checked={onlyStrong} onChange={(e) => setOnlyStrong(e.target.checked)} /> {t('ii.onlyStrong')}</label>
        <span className="muted">{t('ii.count', { n: rows.length })}</span>
      </div>
      {rows.length === 0 ? <p className="muted small">{t('rr.none')}</p> : (
        <div className="table-wrap"><table className="data ii-table">
          <thead>
            <tr>
              <th className="l" rowSpan={2}>{t('rr.item')}</th>
              <th rowSpan={2}>{t('rr.n')}</th>
              <th rowSpan={2}>{t('ii.overall')}</th>
              {DIMS.map(([d, vs]) => <th key={d} colSpan={vs.length} className="ii-group">{t(`ii.dim.${d}`)}</th>)}
              <th className="l" rowSpan={2}>{t('ii.best')}</th>
              <th className="l" rowSpan={2}>{t('ii.worst')}</th>
            </tr>
            <tr>
              {DIMS.flatMap(([d, vs]) => vs.map((v) => (
                <th key={`${d}${v}`} title={t(`ii.cut.${d}`, cutsOf(d, cuts))}>{t(`ii.val.${d}.${v}`)}</th>
              )))}
            </tr>
          </thead>
          <tbody>
            {rows.slice(0, limit).map((x) => {
              const m = x.metricas[metric];
              const [best, worst] = extremes(m, spec);
              return (
                <tr key={x.item}>
                  <td className="l nowrap"><ItemIcon id={x.id} size={20} /> {x.item} <small className="muted">{t(`ii.kind.${x.tipo}`)}</small></td>
                  <td>{m.geral.n}</td>
                  {cell(m.geral, 'g')}
                  {DIMS.flatMap(([d, vs]) => vs.map((v) => cell(m[d]?.[v], `${d}${v}`)))}
                  <td className="l small">{best && verdict(best.c, spec) === 'good' ? situation(best) : <span className="muted">{situation(best)}</span>}</td>
                  <td className="l small">{worst && verdict(worst.c, spec) === 'bad' ? situation(worst) : <span className="muted">{situation(worst)}</span>}</td>
                </tr>
              );
            })}
          </tbody>
        </table></div>
      )}
      {rows.length > limit && <button type="button" onClick={() => setLimit((n) => n + 40)}>{t('rr.more')}</button>}
    </>
  );
}

function cutsOf(dim, cuts) {
  if (!cuts) return {};
  if (dim === 'defesa_inimiga') return { a: Math.round(cuts.defesa_inimiga?.[0] ?? 0), b: Math.round(cuts.defesa_inimiga?.[1] ?? 0) };
  if (dim === 'duracao') return { a: cuts.duracao?.[0], b: cuts.duracao?.[1] };
  if (dim === 'resistencia_inimiga') return { a: Math.round(100 * (cuts.armadura_min ?? 0.6)), b: Math.round(100 * (cuts.magica_max ?? 0.4)) };
  return {};
}

/** The simulation's job and its table: fought on the backend, match by match, resumable. */
function Simulated() {
  const [r, setR] = useState(null);
  const [error, setError] = useState(null);
  const [metric, setMetric] = useState('vantagem');
  const reload = () => api.get('/api/partidas-reais/relatorios/itens-simulados').then(setR).catch((e) => setError(e.message));
  useEffect(() => { reload(); }, []);
  const running = !!r?.estado?.running;
  useEffect(() => {
    if (!running) return undefined;
    const id = setInterval(reload, 5000);
    return () => clearInterval(id);
  }, [running]);
  useTask('itens-simulados', running, {
    label: t('ii.simTask'), done: r?.estado?.done, total: r?.estado?.total, path: '/partidas/relatorios',
  });
  const act = (path) => api.post(path, {}).then(reload).catch((e) => setError(e.message));
  if (error) return <div className="error">{error}</div>;
  if (!r) return <p className="muted">{t('end.reading')}</p>;
  const left = r.faltam ?? 0;
  const eta = r.segundos_por_partida ? Math.round((left * r.segundos_por_partida) / 60) : null;
  return (
    <>
      <p className="small">
        {t('ii.simStatus', { done: r.simuladas, total: r.partidas, out: r.fora, left, seeds: r.sementes })}
        {r.segundos_por_partida != null && ` ${t('ii.simPace', { s: r.segundos_por_partida, eta: eta ?? '—' })}`}
      </p>
      <div className="row small" style={{ gap: 8 }}>
        {running ? (
          <>
            <progress max={r.estado.total || 1} value={r.estado.done} />
            <span>{r.estado.done}/{r.estado.total}{r.estado.current ? ` · #${r.estado.current}` : ''}</span>
            <button type="button" disabled={r.estado.stopping} onClick={() => act('/api/partidas-reais/relatorios/itens-simulados/parar')}>
              {r.estado.stopping ? t('ii.stopping') : t('ii.stop')}
            </button>
          </>
        ) : (
          <>
            <button type="button" className="primary" disabled={left === 0} onClick={() => act('/api/partidas-reais/relatorios/itens-simulados')}>
              {r.simuladas > 0 ? t('ii.simResume', { n: left }) : t('ii.simStart', { n: left })}
            </button>
            {r.simuladas > 0 && (
              <button type="button" onClick={() => { if (window.confirm(t('ii.simRedoConfirm'))) act('/api/partidas-reais/relatorios/itens-simulados?refazer=true'); }}>
                {t('ii.simRedo')}
              </button>
            )}
          </>
        )}
      </div>
      {r.estado?.error && <div className="error">{r.estado.error}</div>}
      {r.itens?.length > 0 && (
        <>
          <MetricPicker source="sim" metric={metric} setMetric={setMetric} />
          <ImpactTable data={r} source="sim" metric={metric} cuts={r.cortes} />
        </>
      )}
    </>
  );
}

function MetricPicker({ source, metric, setMetric }) {
  return (
    <div className="row small" role="radiogroup" style={{ gap: 12, flexWrap: 'wrap', margin: '8px 0' }}>
      {Object.keys(METRICS[source]).map((m) => (
        <label key={m}><input type="radio" checked={metric === m} onChange={() => setMetric(m)} /> {t(`ii.metric.${source}.${m}`)}</label>
      ))}
      <span className="muted">{t(`ii.metricHelp.${source}.${metric}`)}</span>
    </div>
  );
}

/**
 * Partidas › Relatórios, the items' impact: first from the match history (each item against the same class without
 * it, overall and in each situation), then from the simulations (each real match fought without the item).
 */
export default function ItemImpactReport({ data }) {
  const [metric, setMetric] = useState('dano');
  const [tab, setTab] = useState('hist');
  return (
    <section className="panel">
      <h3>{t('ii.title')}</h3>
      <p className="muted small">{t('ii.help')}</p>
      <div className="row" style={{ gap: 6 }}>
        <button type="button" className={tab === 'hist' ? 'primary' : ''} onClick={() => setTab('hist')}>{t('ii.fromHistory')}</button>
        <button type="button" className={tab === 'sim' ? 'primary' : ''} onClick={() => setTab('sim')}>{t('ii.fromSims')}</button>
      </div>
      {tab === 'hist' ? (
        <>
          <p className="muted small">{t('ii.histHelp', { n: data?.jogadores ?? 0 })}</p>
          <MetricPicker source="hist" metric={metric} setMetric={setMetric} />
          <ImpactTable data={data} source="hist" metric={metric} cuts={data?.cortes} />
        </>
      ) : (
        <>
          <p className="muted small">{t('ii.simHelp')}</p>
          <Simulated />
        </>
      )}
      <p className="muted small">{t('ii.legend')}</p>
    </section>
  );
}
