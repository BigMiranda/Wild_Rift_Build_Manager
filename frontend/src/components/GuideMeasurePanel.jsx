import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';
import { PUBLIC } from '../publicMode.js';

const n0 = (v) => (v == null || Number.isNaN(v) ? '—' : Math.round(v).toString());

/** A guide's matrix in numbers: note, robustness, coverage, paths, the worst cases and the suggestions. */
function MatrixView({ m }) {
  return (
    <div className="small">
      <p><b>{t('gm.note')}: {n0(m.note)}</b> · P20 {n0(m.p20)}{m.coreNote != null && ` · ${t('gm.coreAlone')} ${n0(m.coreNote)}`}
        {' · '}{t('gm.fights', { n: m.fights, s: n0(m.seconds) })}</p>
      {m.branchCases > 0 && <p>{t('gm.coverage', { b: m.branchBetter, n: m.branchCases })}</p>}
      {m.coreNote != null && <p>{t('gm.missing', { n: m.missing })}</p>}
      <ul>{Object.entries(m.byPath ?? {}).map(([k, v]) => <li key={k}>{k}: {n0(v)} <span className="muted">({m.casesByPath?.[k]} {t('gm.cases')})</span></li>)}</ul>
      {m.suggestions?.length > 0 && <><b>{t('gm.suggestions')}</b><ul>{m.suggestions.map((s, i) => <li key={i}>{s}</li>)}</ul></>}
      {m.worst?.length > 0 && <><b>{t('gm.worst')}</b><ul>{m.worst.map((s, i) => <li key={i}>{s}</li>)}</ul></>}
    </div>
  );
}

/**
 * Rodada 22, parts 5 and 7: the guide measured on the real cases. The report in the sections of the user's report (each
 * sentence with its number and source), the guide's note (each case reads its own branch; robustness, coverage, "a
 * branch is missing here"), and guides compared on the same cases.
 */
export default function GuideMeasurePanel({ guide, draft, guides = [], builds = [] }) {
  const [job, setJob] = useState(null);
  const [kind, setKind] = useState(null);
  const [budget, setBudget] = useState('rapido');
  const [others, setOthers] = useState([]);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const running = job?.state === 'rodando';
  useTask('medir-guia', running, { label: t('gm.task'), done: job?.done, total: job?.total, path: '/build/guias' });
  useEffect(() => () => clearInterval(timer.current), []);

  const run = async (what) => {
    setError(null);
    setKind(what);
    const body = { guide, base: draft, orcamento: budget };
    if (what === 'comparar') {
      body.guideIds = others.filter((x) => x.startsWith('g')).map((x) => Number(x.slice(1)));
      body.buildIdsAsGuides = others.filter((x) => x.startsWith('b')).map((x) => Number(x.slice(1)));
    }
    try {
      const j = await api.post(`/api/guias/${what}`, body);
      setJob(j);
      clearInterval(timer.current);
      timer.current = setInterval(async () => {
        const now = await api.get(`/api/guias/medida/${j.id}`);
        setJob(now);
        if (now.state !== 'rodando') clearInterval(timer.current);
      }, 2000);
    } catch (e) {
      setError(e.message);
    }
  };
  const r = job?.state === 'pronto' ? job.result : null;
  return (
    <div className="guide-measure">
      <div className="row">
        <label className="field">{t('rc.budget')}
          <select value={budget} onChange={(e) => setBudget(e.target.value)}>
            {['rapido', 'padrao', 'completo'].map((b) => <option key={b} value={b}>{t(`rc.budget.${b}`)}</option>)}
          </select>
        </label>
        <button disabled={running || !guide?.nodes?.length} onClick={() => run('relatorio')}>{t('gm.report')}</button>
        <button disabled={running || !guide?.nodes?.length} onClick={() => run('nota')}>{t('gm.mass')}</button>
        <select multiple size={3} value={others} onChange={(e) => setOthers([...e.target.selectedOptions].map((o) => o.value))} aria-label={t('gm.compareWith')}>
          {guides.filter((g) => g.id !== guide?.id).map((g) => <option key={`g${g.id}`} value={`g${g.id}`}>{t('gm.guide')}: {g.name}</option>)}
          {builds.map((b) => <option key={`b${b.id}`} value={`b${b.id}`}>{t('gm.build')}: {b.name}</option>)}
        </select>
        <button disabled={running || !others.length} onClick={() => run('comparar')}>{t('gm.compare')}</button>
        {running && <span className="muted small">{job.stage} {job.done}/{job.total}</span>}
        {running && <button onClick={() => api.post(`/api/guias/medida/${job.id}/parar`)}>{t('rc.stop')}</button>}
      </div>
      {error && <div className="error">{error}</div>}
      {job?.state === 'erro' && <div className="error">{job.error}</div>}
      {r && kind === 'relatorio' && (
        <div className="guide-report">
          {r.sections.map((s) => (
            <div key={s.title}><h4>{s.title}</h4><ul>{s.sentences.map((x, i) => <li key={i}>{x}</li>)}</ul></div>
          ))}
          <details><summary>{t('gm.matrix')}</summary><MatrixView m={r.matrix} /></details>
        </div>
      )}
      {r && kind === 'nota' && <MatrixView m={r} />}
      {r && kind === 'comparar' && (
        <div className="small">
          <table className="data">
            <thead><tr><th className="l">{t('gm.guide')}</th><th>{t('gm.note')}</th><th>P20</th><th>{t('gm.wins')}</th><th>{t('gm.missingShort')}</th></tr></thead>
            <tbody>{r.matrices.map((m) => <tr key={m.guide}><td className="l">{m.guide}</td><td>{n0(m.note)}</td><td>{n0(m.p20)}</td><td>{r.wins[m.guide] ?? 0}</td><td>{m.missing}</td></tr>)}</tbody>
          </table>
          {r.differ?.length > 0 && <><b>{t('gm.differ')}</b><ul>{r.differ.map((d, i) => <li key={i}>{d}</li>)}</ul></>}
          <p className="muted">{t('gm.fights', { n: r.matrices.reduce((a, m) => a + m.fights, 0), s: n0(r.seconds) })}</p>
        </div>
      )}
      {guide?.id && !PUBLIC && <BranchWpa id={guide.id} />}
    </div>
  );
}

/**
 * Rodada 27, part 2: each branch of the guide against the core by forks (the same match up to the purchase where the
 * branch leaves, then each copy its way): "this branch is worth +X pp of victory".
 */
function BranchWpa({ id }) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const load = () => api.get(`/api/vitoria/guia/${id}`).then(setData).catch((e) => setError(e.message));
  useEffect(() => {
    load();
    return () => clearTimeout(timer.current);
  }, [id]);
  useEffect(() => {
    clearTimeout(timer.current);
    if (data?.job?.running) timer.current = setTimeout(load, 4000);
  }, [data]);
  const start = () => api.post(`/api/vitoria/guia/${id}`).then(load).catch((e) => setError(e.message));
  const res = data?.resultado;
  const pp = (v) => (v == null || Number.isNaN(v) ? '—' : `${v >= 0 ? '+' : ''}${(v * 100).toFixed(1).replace('.', ',')} pp`);
  return (
    <div className="panel-sub">
      <h4>{t('gm.wpa')} <small className="muted">{t('gm.wpaHelp')}</small></h4>
      <div className="row">
        <button disabled={data?.job?.running} onClick={start}>{t('gm.wpaRun')}</button>
        {data?.job?.running && <span className="muted small">{data.job.champion}: {data.job.done}/{data.job.total}</span>}
      </div>
      {error && <div className="error">{error}</div>}
      {data?.job?.error && !data.job.running && <div className="error">{data.job.error}</div>}
      {res && (
        <table className="data small">
          <thead><tr><th className="l">{t('gm.wpaBranch')}</th><th>ΔWPA</th><th>{t('gm.wpaEnd')}</th><th>{t('gm.cases')}</th></tr></thead>
          <tbody>{(res.ramos ?? []).map((b) => (
            <tr key={b.ramo} title={b.frase}>
              <td className="l">{b.ramo}: {(b.quando ?? []).join(', ') || '—'}</td>
              <td className={b.delta_wpa?.[0] > 0 ? 'good' : 'bad'}>{pp(b.delta_wpa?.[0])} <small className="muted">± {pp(b.delta_wpa?.[1]).replace('+', '')}</small></td>
              <td>{pp(b.delta_fim?.[0])}</td><td>{b.casos}</td>
            </tr>
          ))}</tbody>
        </table>
      )}
      {res && <p className="muted small">{t('gm.wpaNote', { m: res.ramos?.[0]?.minutos ?? '', lane: res.rota })}</p>}
    </div>
  );
}
