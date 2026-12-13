import { Fragment, useEffect, useRef, useState } from 'react';
import { CartesianGrid, ComposedChart, Line, ResponsiveContainer, Scatter, Tooltip, XAxis, YAxis } from 'recharts';
import { api } from '../api.js';
import { t } from '../i18n.js';

const pct = (v, d = 1) => (v == null || Number.isNaN(v) ? '—' : `${(v * 100).toFixed(d).replace('.', ',')}%`);
const f3 = (v) => (v == null || Number.isNaN(v) ? '—' : Number(v).toFixed(3).replace('.', ','));
const iv = (a) => (a ? `${pct(a[0])} – ${pct(a[1])}` : '');
const pp = (v) => (v == null ? '—' : `${v >= 0 ? '+' : ''}${(v * 100).toFixed(1).replace('.', ',')} pp`);

/** The reliability diagram: predicted against observed per bin, the diagonal is a calibrated forecast. */
export function Reliability({ bins, height = 220 }) {
  if (!bins?.length) return null;
  const pts = bins.map((b) => ({ x: b.predicted, y: b.observed, n: b.states, m: b.matches, from: b.from, to: b.to }));
  return (
    <ResponsiveContainer width="100%" height={height}>
      <ComposedChart margin={{ top: 8, right: 16, bottom: 8, left: 0 }}>
        <CartesianGrid strokeDasharray="3 3" />
        <XAxis type="number" dataKey="x" domain={[0, 1]} tickFormatter={(v) => pct(v, 0)} name={t('wp.predicted')} />
        <YAxis type="number" dataKey="y" domain={[0, 1]} tickFormatter={(v) => pct(v, 0)} name={t('wp.observed')} />
        <Tooltip formatter={(v, name) => [typeof v === 'number' && v <= 1 ? pct(v) : v, name]}
          labelFormatter={() => ''}
          content={({ payload }) => {
            const p = payload?.[0]?.payload;
            if (!p || p.n == null) return null;
            return (
              <div className="chart-tip">
                {pct(p.from, 0)}–{pct(p.to, 0)}: {t('wp.predicted')} {pct(p.x)}, {t('wp.observed')} {pct(p.y)}<br />
                {t('wp.binCount', { n: p.n, m: p.m })}
              </div>
            );
          }} />
        <Line data={[{ x: 0, y: 0 }, { x: 1, y: 1 }]} dataKey="y" stroke="#999" strokeDasharray="4 4" dot={false} isAnimationActive={false} />
        <Scatter data={pts} fill="#3b82f6" isAnimationActive={false} />
      </ComposedChart>
    </ResponsiveContainer>
  );
}

function ReportRow({ label, r, thesis }) {
  if (!r) return null;
  return (
    <tr>
      <td className="l">{label}</td>
      <td>{r.states} <small className="muted">({r.matches})</small></td>
      <td>{pct(r.accuracy)} {r.accuracyInterval && <small className="muted">{iv(r.accuracyInterval)}</small>}</td>
      <td>{pct(r.ece, 2)} {r.eceInterval && <small className="muted">{iv(r.eceInterval)}</small>}</td>
      <td>{f3(r.brier)}</td>
      <td>{f3(r.logLoss)}</td>
      {thesis !== undefined && <td className="muted">{thesis}</td>}
    </tr>
  );
}

function ByMinute({ reports }) {
  const keys = Object.keys(reports ?? {});
  if (!keys.length) return null;
  const windows = reports[keys[0]].byMinute.map((w) => w.minutes);
  return (
    <table className="data">
      <thead><tr><th className="l">{t('wp.minutes')}</th>{keys.map((k) => <th key={k}>{t(`wp.kind.${k}`)}</th>)}</tr></thead>
      <tbody>
        {windows.map((w, i) => (
          <tr key={w}>
            <td className="l">{w}</td>
            {keys.map((k) => {
              const x = reports[k].byMinute[i];
              return <td key={k}>{x ? <>{pct(x.accuracy)} <small className="muted">({x.states}, ECE {pct(x.ece, 1)})</small></> : '—'}</td>;
            })}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/** Rodada 27: the win probability w(x), its evaluation and its calibration with the real matches. */
export default function WinProbability() {
  const [s, setS] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [count, setCount] = useState(400);
  const timer = useRef(null);

  const load = () => api.get('/api/vitoria').then(setS).catch((e) => setError(e.message));
  useEffect(() => {
    load();
    return () => clearTimeout(timer.current);
  }, []);
  useEffect(() => {
    clearTimeout(timer.current);
    if (s?.geracao?.running) timer.current = setTimeout(load, 3000);
  }, [s]);

  const generate = () => api.post(`/api/vitoria/gerar?partidas=${count}`).then(load).catch((e) => setError(e.message));
  const fit = () => {
    setBusy(true);
    api.post('/api/vitoria/ajustar').then(load).catch((e) => setError(e.message)).finally(() => setBusy(false));
  };

  const d = s?.dados;
  const g = s?.geracao;
  const a = s?.ajuste;
  const sim = a?.simulado;
  const real = a?.real;
  const thesis = a?.tese;
  return (
    <div className="wp-page">
      <h2>{t('wp.title')}</h2>
      <p className="muted">{t('wp.intro')}</p>
      {error && <p className="error">{error}</p>}

      <section className="panel">
        <h3>{t('wp.data')}</h3>
        {d && <p>{t('wp.dataLine', { sim: d.partidas_simuladas, decided: d.partidas_simuladas_decididas, real: d.partidas_reais })}</p>}
        <div className="row">
          <input type="number" min={10} max={5000} value={count} onChange={(e) => setCount(Number(e.target.value))} style={{ width: 90 }} />
          <button type="button" disabled={g?.running} onClick={generate}>{t('wp.generate')}</button>
          <button type="button" disabled={busy || g?.running} onClick={fit}>{busy ? t('wp.fitting') : t('wp.fit')}</button>
        </div>
        {g?.running && <p className="muted">{t('wp.generating', { done: g.done, total: g.total })}</p>}
        {!g?.running && g?.seconds != null && <p className="muted small">{t('wp.generated', { n: g.done, kept: g.kept, s: Math.round(g.seconds), per: g.secondsPerMatch?.toFixed(2) })}</p>}
        {g?.error && <p className="error">{g.error}</p>}
        <p className="muted small">{t('wp.features')}</p>
      </section>

      {a?.aviso && <p className="muted">{a.aviso}</p>}

      {sim?.teste && (
        <section className="panel">
          <h3>{t('wp.sim')}</h3>
          <p className="muted small">{t('wp.simLine', { states: sim.estados, matches: sim.partidas, train: sim.estados_ajuste, test: sim.estados_teste, chosen: t(`wp.kind.${sim.escolhido}`) })}</p>
          <table className="data">
            <thead><tr><th className="l">{t('wp.model')}</th><th>{t('wp.states')}</th><th>{t('wp.accuracy')}</th><th>ECE</th><th>Brier</th><th>{t('wp.logLoss')}</th><th>{t('wp.thesis')}</th></tr></thead>
            <tbody>
              {Object.entries(sim.teste).map(([k, r]) => <ReportRow key={k} label={t(`wp.kind.${k}`)} r={r} thesis="" />)}
              {thesis && <tr className="muted"><td className="l">{t('wp.thesisRow')}</td><td>—</td><td>{pct(thesis.acuracia)}</td><td>{pct(thesis.ece, 2)}</td><td /><td /><td>{t('wp.thesisNote')}</td></tr>}
            </tbody>
          </table>
          <h4>{t('wp.byMinute')}</h4>
          <ByMinute reports={sim.teste} />
          <h4>{t('wp.reliability')} ({t(`wp.kind.${sim.escolhido}`)})</h4>
          <Reliability bins={sim.teste[sim.escolhido]?.reliability} />
          {sim.pesos_logistica && (
            <>
              <h4>{t('wp.weights')}</h4>
              <table className="data">
                <tbody>
                  {Object.entries(sim.pesos_logistica).map(([k, v]) => <tr key={k}><td className="l">{t(`wp.f.${k}`)}</td><td>{f3(v)}</td></tr>)}
                </tbody>
              </table>
              <p className="muted small">{t('wp.weightsNote')}</p>
            </>
          )}
        </section>
      )}

      {real && (
        <section className="panel">
          <h3>{t('wp.real')}</h3>
          <p className="muted small">{t('wp.realLine', { states: real.estados, matches: real.partidas })}</p>
          {real.aviso ? <p className="muted">{real.aviso}</p> : (
            <>
              <table className="data">
                <thead><tr><th className="l">{t('wp.model')}</th><th>{t('wp.states')}</th><th>{t('wp.accuracy')}</th><th>ECE</th><th>Brier</th><th>{t('wp.logLoss')}</th></tr></thead>
                <tbody>
                  <ReportRow label={t('wp.realMin')} r={real.w_real} />
                  <ReportRow label={t('wp.simOnReal')} r={real.w_simulado} />
                  <ReportRow label={t('wp.simOnRealPlatt')} r={real.w_simulado_platt} />
                </tbody>
              </table>
              <div className="wp-grid2">
                <div><h4>{t('wp.realMin')}</h4><Reliability bins={real.w_real?.reliability} height={200} /></div>
                <div><h4>{t('wp.simOnReal')}</h4><Reliability bins={real.w_simulado?.reliability} height={200} /></div>
              </div>
              <p className="muted small">{t('wp.binsNote')}</p>
              {real.com_2k_de_ouro && (
                <>
                  <h4>{t('wp.at2k')}</h4>
                  <table className="data">
                    <thead><tr><th className="l">{t('wp.minute')}</th><th>{t('wp.realMin')}</th><th>{t('wp.simReduced')}</th></tr></thead>
                    <tbody>
                      {real.com_2k_de_ouro.map((e) => <tr key={e.minuto}><td className="l">{e.minuto}</td><td>{pct(e.real)}</td><td>{pct(e.simulado)}</td></tr>)}
                    </tbody>
                  </table>
                </>
              )}
            </>
          )}
        </section>
      )}
      <WinForks s={s} reload={load} setError={setError} />
    </div>
  );
}

/** Parts 2 and 3: the thesis case by forks (the first item by the lane opponent's damage type). */
function WinForks({ s, reload, setError }) {
  const job = s?.tese;
  const results = s?.tese_resultados ?? {};
  const timer = useRef(null);
  useEffect(() => {
    clearTimeout(timer.current);
    if (job?.running) timer.current = setTimeout(reload, 4000);
    return () => clearTimeout(timer.current);
  }, [job?.running, job?.done]);
  const start = (c) => api.post(`/api/vitoria/tese?campeao=${encodeURIComponent(c)}`).then(reload).catch((e) => setError(e.message));
  if (!s) return null;
  return (
    <section className="panel">
      <h3>{t('wp.fork')}</h3>
      <p className="muted small">{t('wp.forkHelp')}</p>
      <div className="row">
        {(s.tese_campeoes ?? []).map((c) => (
          <button key={c} type="button" disabled={job?.running || !s.ajuste?.modelo} onClick={() => start(c)}>{t('wp.thesisRun', { c })}</button>
        ))}
        {!s.ajuste?.modelo && <small className="muted">{t('wp.needModel')}</small>}
      </div>
      {job?.running && <p className="muted">{t('wp.thesisRunning', { c: job.champion, done: job.done, total: job.total })}</p>}
      {job?.error && <p className="error">{job.error}</p>}
      {Object.entries(results).map(([c, r]) => <ThesisTable key={c} r={r} />)}
    </section>
  );
}

function ThesisTable({ r }) {
  const minutes = Object.keys(r.tabela?.[0]?.wpa ?? {});
  const k = minutes[minutes.length - 1];
  // a group is the damage type, or (split case) the type x health-scaling cell
  const group = (x) => x.celula ?? x.tipo;
  const groups = Object.keys(r.adversarios ?? {});
  const best = {};
  for (const g of groups) {
    const rows = (r.tabela ?? []).filter((x) => group(x) === g);
    if (rows.length) best[g] = rows.reduce((a, b) => ((b.pareado?.[0] ?? b.wpa?.[k]?.[0] ?? -9) > (a.pareado?.[0] ?? a.wpa?.[k]?.[0] ?? -9) ? b : a)).item;
  }
  const se = (v) => (v == null || Number.isNaN(v) ? '' : `± ${(v * 100).toFixed(1).replace('.', ',')}`);
  const fmt2 = (v) => (v == null ? '—' : v.toFixed(2).replace('.', ','));
  const groupName = (g) => (g.includes('_') ? t('wp.cell', { type: t(`wp.type.${g.split('_')[0]}`), health: t(`wp.health.${g.split('_')[1]}`) }) : t(`wp.type.${g}`));
  return (
    <div className="panel-sub">
      <h4>{r.campeao} <small className="muted">{t('wp.thesisMeta', { lane: r.rota, at: (r.casos?.[0]?.minuto_decisao ?? 0).toFixed(1).replace('.', ','), w0: pp(r.w0_diferenca_max), s: Math.round(r.segundos ?? 0), per: (r.segundos_por_copia ?? 0).toFixed(1).replace('.', ',') })}</small></h4>
      {r.separar_vida
        ? <p className="muted small">{t('wp.thesisCells', { keys: (r.vida_campos ?? []).join(', ') })} {groups.map((g) => `${groupName(g)}: ${(r.adversarios[g] ?? []).join(', ') || '—'}`).join('. ')}.</p>
        : <p className="muted small">{t('wp.thesisOpp', { f: (r.adversarios?.fisico ?? []).join(', ') || '—', m: (r.adversarios?.magico ?? []).join(', ') || '—' })}</p>}
      <table className="data">
        <thead><tr><th className="l">{t('wp.damageType')}</th><th className="l">{t('wp.item')}</th><th>{t('wp.popularity')}</th>
          {minutes.map((m) => <th key={m}>ΔW {m}</th>)}<th>{t('wp.endDelta')}</th><th title={t('wp.pairedHelp')}>{t('wp.paired', { k })}</th><th title={t('wp.pairedHelp')}>{t('wp.pairedEnd')}</th><th>W0</th><th>{t('wp.winRate')}</th><th>{t('wp.cases')}</th><th title={t('wp.seedsHelp')}>{t('wp.seeds')}</th></tr></thead>
        <tbody>
          {(r.tabela ?? []).map((x) => (
            <tr key={`${group(x)}|${x.item}`}>
              <td className="l">{groupName(group(x))}</td>
              <td className={`l${best[group(x)] === x.item ? ' wp-best' : ''}`}>{x.item}</td>
              <td>{pct(x.popularidade, 0)}</td>
              {minutes.map((m) => <td key={m}>{pp(x.wpa?.[m]?.[0])} <small className="muted">{se(x.wpa?.[m]?.[1])}</small></td>)}
              <td>{pp(x.fim?.[0])} <small className="muted">{se(x.fim?.[1])}</small></td>
              <td><b>{pp(x.pareado?.[0])}</b> <small className="muted">{se(x.pareado?.[1])}</small></td>
              <td>{pp(x.pareado_fim?.[0])} <small className="muted">{se(x.pareado_fim?.[1])}</small></td>
              <td>{pct(x.w0)}</td><td>{pct(x.vitoria)}</td><td>{x.casos}</td><td>{x.sementes_para_alvo ?? '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {r.separar_vida
        ? <p className="muted small">{t('wp.agreementCells', { list: groups.map((g) => `${groupName(g)} ${fmt2(r.concordancia?.[g])}`).join(', ') })}</p>
        : <p className="muted small">{t('wp.agreement', { f: fmt2(r.concordancia?.fisico), m: fmt2(r.concordancia?.magico) })}</p>}
      {r.separacao?.length > 0 && <ThesisSplit rows={r.separacao} k={k} se={se} />}
    </div>
  );
}

/** The split case read as 2 x 2 per item: the type's effect and the health scaling's, apart (paired measures). */
function ThesisSplit({ rows, k, se }) {
  const cols = ['tipo', 'vida', 'vida_no_fisico', 'vida_no_magico'];
  // a difference counts as clear past two standard errors
  const cell = (v) => {
    if (!v) return <td>—</td>;
    const clear = Math.abs(v[0]) > 2 * v[1];
    return <td className={clear ? 'wp-best' : undefined}>{pp(v[0])} <small className="muted">{se(v[1])}</small></td>;
  };
  return (
    <>
      <h4>{t('wp.split')}</h4>
      <p className="muted small">{t('wp.splitHelp')}</p>
      <table className="data">
        <thead>
          <tr><th className="l" rowSpan={2}>{t('wp.item')}</th><th rowSpan={2}>{t('wp.popularity')}</th>
            <th colSpan={4}>{t('wp.paired', { k })}</th><th colSpan={4}>{t('wp.pairedEnd')}</th></tr>
          <tr>{[0, 1].map((i) => cols.map((c) => <th key={`${i}${c}`} title={t(`wp.split.${c}Help`)}>{t(`wp.split.${c}`)}</th>))}</tr>
        </thead>
        <tbody>
          {rows.map((x) => (
            <tr key={x.item}>
              <td className="l">{x.item}</td><td>{pct(x.popularidade, 0)}</td>
              {cols.map((c) => <Fragment key={`w${c}`}>{cell(x.pareado?.[c])}</Fragment>)}
              {cols.map((c) => <Fragment key={`e${c}`}>{cell(x.pareado_fim?.[c])}</Fragment>)}
            </tr>
          ))}
        </tbody>
      </table>
    </>
  );
}

export { pct, pp };
