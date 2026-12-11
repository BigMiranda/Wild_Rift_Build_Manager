import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';

const num = (v, d = 1) => (v == null || Number.isNaN(v) ? '—' : Number(v).toFixed(d).replace('.', ','));
const signed = (v, d = 1) => (v == null || Number.isNaN(v) ? '—' : `${v >= 0 ? '+' : '−'}${num(Math.abs(v), d)}`);
const secs = (s) => (s == null ? '—' : s >= 90 ? t('imp.minutes', { m: num(s / 60, 1) }) : t('imp.seconds', { s: num(s, 0) }));
const tone = (v) => (v == null ? '' : v > 0.05 ? 'good' : v < -0.05 ? 'bad' : '');
const KINDS = ['direto', 'indireto', 'segunda_ordem', 'pedido'];
const PARTS = ['indice_defensivo', 'indice_ofensivo', 'duelos', 'habilidades', 'nota'];

/** The changes of the seeds, grouped by thing. */
function Changes({ changes }) {
  if (!changes?.length) return <p className="muted">{t('imp.noChanges')}</p>;
  const by = {};
  changes.forEach((c) => { (by[`${c.kind}|${c.name}`] ??= []).push(c); });
  return (
    <table className="data">
      <thead><tr><th className="l">{t('imp.kind')}</th><th className="l">{t('imp.name')}</th><th className="l">{t('imp.what')}</th></tr></thead>
      <tbody>
        {Object.entries(by).map(([k, list]) => (
          <tr key={k}><td className="l">{t(`imp.k.${list[0].kind}`)}</td><td className="l">{list[0].name}</td>
            <td className="l small">{list.slice(0, 6).map((c, i) => (
              <div key={i}><code>{c.file}</code> {c.path}: {c.before ?? '∅'} → {c.after ?? '∅'}</div>
            ))}{list.length > 6 && <div className="muted">{t('imp.more', { n: list.length - 6 })}</div>}</td></tr>
        ))}
      </tbody>
    </table>
  );
}

function Affected({ affected }) {
  if (!affected?.length) return <p className="muted">{t('imp.nobody')}</p>;
  return (
    <div className="row" style={{ gap: 24, alignItems: 'flex-start', flexWrap: 'wrap' }}>
      {KINDS.map((k) => {
        const l = affected.filter((a) => a.kind === k);
        if (!l.length) return null;
        return (
          <div key={k}><h4>{t(`imp.a.${k}`)} ({l.length})</h4>
            <ul className="small">{l.map((a) => <li key={a.champion}>{a.champion} <span className="muted">· {a.because.join('; ')}</span></li>)}</ul></div>
        );
      })}
    </div>
  );
}

function Ranking({ rows, calibrated }) {
  if (!rows?.length) return <p className="muted">{t('imp.nobody')}</p>;
  return (
    <table className="data">
      <thead><tr><th>#</th><th className="l">{t('imp.champion')}</th><th>{t('imp.kind')}</th><th>{t('imp.force')}</th>
        {PARTS.map((p) => <th key={p}>{t(`imp.p.${p}`)}</th>)}
        <th>{calibrated ? t('imp.predWin') : t('imp.predRaw')}</th><th className="l">{t('imp.why')}</th></tr></thead>
      <tbody>
        {rows.map((r, i) => (
          <tr key={r.champion}>
            <td>{i + 1}</td>
            <td className="l">{r.champion}{r.redoCampaign && <span title={t('imp.redoHelp')}> ⟳</span>}
              <div className="muted small">{r.buildSource}</div></td>
            <td className="small">{t(`imp.a.${r.kind}`)}</td>
            <td className={tone(r.force)}><b>{signed(r.force)}</b></td>
            {PARTS.map((p) => <td key={p} className={tone(r.parts?.[p])}>{signed(r.parts?.[p])}</td>)}
            <td>{calibrated ? signed(r.predictedWin, 2) : signed(r.force)}</td>
            <td className="l small">{r.phrase}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function Items({ items }) {
  if (!items?.length) return <p className="muted">{t('imp.noItems')}</p>;
  return (
    <table className="data">
      <thead><tr><th className="l">{t('imp.item')}</th><th>{t('imp.cost')}</th><th>{t('imp.statGold')}</th><th>{t('imp.passiveGold')}</th>
        <th>{t('imp.effective')}</th><th>{t('imp.deltaEffective')}</th><th className="l">{t('imp.valuedIn')}</th></tr></thead>
      <tbody>
        {items.map((m) => (
          <tr key={m.item}>
            <td className="l">{m.item}</td>
            <td>{m.antes?.cost ?? '—'} → {m.depois?.cost ?? '—'}</td>
            <td>{num(m.antes?.statGold, 0)} → {num(m.depois?.statGold, 0)}</td>
            <td>{num(m.antes?.passiveGold, 0)} → {num(m.depois?.passiveGold, 0)}</td>
            <td>{num(m.antes?.effective, 0)} → {num(m.depois?.effective, 0)}</td>
            <td className={tone(m.deltaOuroEfetivo)}><b>{signed(m.deltaOuroEfetivo, 0)}</b></td>
            <td className="l small">{m.campeao ?? t('imp.statsOnly')}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function Runes({ runes }) {
  if (!runes?.length) return <p className="muted">{t('imp.noRunes')}</p>;
  return (
    <table className="data">
      <thead><tr><th className="l">{t('imp.name')}</th><th>{t('imp.kind')}</th><th className="l">{t('imp.what')}</th><th className="l">{t('imp.users')}</th>
        <th>{t('imp.usersForce')}</th></tr></thead>
      <tbody>
        {runes.map((r) => (
          <tr key={`${r.tipo}|${r.nome}`}>
            <td className="l">{r.nome}</td><td>{t(`imp.k.${r.tipo}`)}</td>
            <td className="l small">{r.mudancas.map((c, i) => <div key={i}>{c.path}: {c.before ?? '∅'} → {c.after ?? '∅'}</div>)}</td>
            <td className="l small">{r.usuarios.join(', ') || '—'}</td><td>{signed(r.forcaMediaDosUsuarios)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function Check({ id }) {
  const [c, setC] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => { setC(null); api.get(`/api/impacto-patch/execucoes/${id}/conferencia`).then(setC).catch((e) => setError(e.message)); }, [id]);
  if (error) return <div className="error">{error}</div>;
  if (!c) return <p className="muted">…</p>;
  return (
    <>
      <p className="small">{t('imp.checkMeta', { d: c.metaData ?? '—', p: c.metaPatch ?? '—', then: c.metaDaPrevisao ?? '—' })}</p>
      {!c.metaDoPatchNovo ? <p className="muted">{t('imp.checkWait', { to: c.para, n: c.campeoesComMetaDoPatch })}</p> : (
        <>
          <p>{t('imp.checkCorr', { r: c.correlacao == null ? '—' : num(c.correlacao, 2), n: c.pares.length, how: c.previstoEm })}</p>
          <table className="data">
            <thead><tr><th className="l">{t('imp.champion')}</th><th>{t('imp.predicted')}</th><th>{t('imp.real')}</th></tr></thead>
            <tbody>{c.pares.map((p) => <tr key={p.campeao}><td className="l">{p.campeao}</td><td>{signed(p.previsto, 2)}</td><td>{signed(p.real, 2)}</td></tr>)}</tbody>
          </table>
        </>
      )}
    </>
  );
}

function Run({ run }) {
  const pred = run.previsao ?? {};
  return (
    <>
      <p className="small">{t('imp.runHead', { from: run.de, to: run.para, b: t(`imp.b.${run.orcamento}`), d: run.criadoEm?.slice(0, 16).replace('T', ' '),
        s: secs(run.segundos), e: secs(run.estimativa), n: run.buildsConhecidas })}</p>
      {!!run.erros?.length && <details><summary className="warn">{t('imp.errors', { n: run.erros.length })}</summary>
        <ul className="small">{run.erros.map((e, i) => <li key={i}>{e}</li>)}</ul></details>}
      <h4>{t('imp.ranking')}</h4>
      <p className="muted small">{t('imp.rankingHelp')}</p>
      <Ranking rows={run.ranking} calibrated={pred.calibrada} />
      <h4>{t('imp.items')}</h4>
      <Items items={run.itens} />
      <h4>{t('imp.runes')}</h4>
      <Runes runes={run.runas} />
      <h4>{t('imp.redo')}</h4>
      <p className="small">{run.campanhasARefazer?.length ? run.campanhasARefazer.join(', ') : t('imp.redoNone')}
        <span className="muted"> · {t('imp.redoThreshold', { x: num(run.limiarCampanha) })}</span></p>
      <h4>{t('imp.prediction')}</h4>
      <p className="small">{pred.calibrada ? t('imp.predCalibrated') : t('imp.predUncalibrated')}
        {' '}{t('imp.predMeta', { d: pred.metaData ?? '—', p: pred.metaPatch ?? '—' })}</p>
      <h4>{t('imp.check')}</h4>
      <Check id={run.id} />
      <h4>{t('imp.times')}</h4>
      <p className="small">{Object.entries(run.tempos ?? {}).map(([k, s]) => `${k} ${secs(s)}`).join(' · ')}</p>
      <details><summary>{t('imp.changes', { n: run.mudancas?.length ?? 0 })}</summary><Changes changes={run.mudancas} /></details>
    </>
  );
}

/** Admin › Patches › Impacto: what a patch changes, and for whom, before running campaigns. */
export default function PatchImpact() {
  const [info, setInfo] = useState(null);
  const [form, setForm] = useState({ de: '', para: '', orcamento: 'completo', extra: '' });
  const [est, setEst] = useState(null);
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState(null);
  const [runId, setRunId] = useState(null);
  const [run, setRun] = useState(null);
  const [error, setError] = useState(null);
  const timer = useRef(null);

  const load = () => api.get('/api/impacto-patch').then((i) => {
    setInfo(i);
    setStatus(i.estado);
    setForm((f) => ({ ...f, de: f.de || i.de || '', para: f.para || i.para || '' }));
    if (!runId && i.execucoes?.length) setRunId(i.execucoes[0].id);
  }).catch((e) => setError(e.message));
  useEffect(() => { load(); return () => clearInterval(timer.current); }, []);
  useEffect(() => { if (runId) api.get(`/api/impacto-patch/execucoes/${runId}`).then(setRun).catch((e) => setError(e.message)); }, [runId]);
  useEffect(() => {
    clearInterval(timer.current);
    if (status?.running) {
      timer.current = setInterval(() => api.get('/api/impacto-patch/estado').then((s) => {
        setStatus(s);
        if (!s.running) {
          if (s.runId) setRunId(s.runId);
          load();
        }
      }).catch(() => {}), 3000);
    }
  }, [status?.running]);

  const query = () => {
    const extra = form.extra.split(',').map((x) => x.trim()).filter(Boolean);
    return { de: form.de, para: form.para, orcamento: form.orcamento, extra };
  };
  const estimate = () => {
    const q = query();
    setBusy(true);
    setError(null);
    const params = new URLSearchParams({ de: q.de, para: q.para, orcamento: q.orcamento });
    q.extra.forEach((x) => params.append('extra', x));
    api.get(`/api/impacto-patch/estimativa?${params}`).then(setEst).catch((e) => setError(e.message)).finally(() => setBusy(false));
  };
  const start = () => {
    const q = query();
    setError(null);
    api.post('/api/impacto-patch/rodar', { from: q.de, to: q.para, budget: q.orcamento, extra: q.extra })
      .then(setStatus).catch((e) => setError(e.message));
  };
  const patches = info?.patches ?? [];
  return (
    <div className="main patch-impact">
      <h2>{t('imp.title')}</h2>
      <p className="muted">{t('imp.intro')}</p>
      {error && <div className="error">{error}</div>}
      <section className="panel">
        <div className="row" style={{ gap: 12, alignItems: 'center', flexWrap: 'wrap' }}>
          <label>{t('imp.from')} <select value={form.de} onChange={(e) => setForm({ ...form, de: e.target.value })}>
            {patches.map((p) => <option key={p} value={p}>{p}</option>)}</select></label>
          <label>{t('imp.to')} <select value={form.para} onChange={(e) => setForm({ ...form, para: e.target.value })}>
            {patches.map((p) => <option key={p} value={p}>{p}</option>)}</select></label>
          <label>{t('imp.budget')} <select value={form.orcamento} onChange={(e) => setForm({ ...form, orcamento: e.target.value })}>
            {Object.keys(info?.orcamentos ?? { rapido: 1, completo: 1 }).map((b) => <option key={b} value={b}>{t(`imp.b.${b}`)}</option>)}</select></label>
          <label title={t('imp.extraHelp')}>{t('imp.extra')} <input value={form.extra} placeholder="Ornn, Garen"
            onChange={(e) => setForm({ ...form, extra: e.target.value })} /></label>
          <button onClick={estimate} disabled={busy || !form.de || !form.para}>{busy ? '…' : t('imp.estimate')}</button>
          <button onClick={start} disabled={status?.running || !form.de || !form.para}>{t('imp.run')}</button>
        </div>
        <p className="muted small">{t('imp.budgetHelp')}</p>
        {status?.running && <p>{t('imp.running', { stage: status.stage ?? '…', s: secs(status.seconds), e: secs(status.estimated) })}</p>}
        {status?.error && <div className="error">{status.error}</div>}
        {est && (
          <>
            <p>{t('imp.estimateLine', { c: est.graph.changes.length, a: est.graph.affected.length, s: secs(est.total),
              basis: t(`imp.basis.${est.basis}`), n: est.graph.knownBuilds })}
              <span className="muted small"> · {Object.entries(est.counts).map(([k, n]) => `${k} ${n}`).join(' · ')}</span></p>
            <Affected affected={est.graph.affected} />
            <details><summary>{t('imp.changes', { n: est.graph.changes.length })}</summary><Changes changes={est.graph.changes} /></details>
          </>
        )}
      </section>
      <section className="panel">
        <div className="row" style={{ gap: 12, alignItems: 'center' }}>
          <h3 style={{ margin: 0 }}>{t('imp.runs')}</h3>
          <select value={runId ?? ''} onChange={(e) => setRunId(Number(e.target.value))}>
            {(info?.execucoes ?? []).map((r) => (
              <option key={r.id} value={r.id}>#{r.id} · {r.de} → {r.para} · {t(`imp.b.${r.orcamento}`)} · {r.criado_em?.slice(0, 16).replace('T', ' ')}</option>
            ))}
          </select>
        </div>
        {!info?.execucoes?.length ? <p className="muted">{t('imp.noRuns')}</p> : run ? <Run run={run} /> : <p className="muted">…</p>}
      </section>
    </div>
  );
}
