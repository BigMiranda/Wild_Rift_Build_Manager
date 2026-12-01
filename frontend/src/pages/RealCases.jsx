import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useBuild } from '../buildContext.jsx';
import { useTask } from '../tasks.js';
import Help from '../components/Help.jsx';

const n0 = (v) => (v == null || Number.isNaN(v) ? '—' : Math.round(v).toString());
const PACES = ['atras', 'padrao', 'frente'];

/** A bar 0-100 with its number. */
function Bar({ v }) {
  const w = Math.max(0, Math.min(100, v ?? 0));
  return (
    <span className="rc-bar" title={n0(v)}>
      <span style={{ width: `${w}%` }} /> <b>{n0(v)}</b>
    </span>
  );
}

/** Rodada 22, part 2: Relatórios › Casos reais. The open build against the likely opponents of its lane. */
export default function RealCases() {
  const { draft } = useBuild();
  const [budget, setBudget] = useState('rapido');
  const [preview, setPreview] = useState(null);
  const [job, setJob] = useState(null);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const champion = draft?.unitCode;
  const running = job?.state === 'rodando';
  useTask('casos-reais', running, { label: t('rc.task'), done: job?.done, total: job?.total, path: '/relatorios/casos-reais' });

  useEffect(() => {
    setPreview(null);
    if (!draft?.unitCode) return;
    api.get(`/api/casos-reais/previa?campeao=${encodeURIComponent(draft.unitCode)}&orcamento=${budget}`)
      .then(setPreview).catch(() => setPreview(null));
  }, [draft?.unitCode, budget]);
  useEffect(() => () => clearInterval(timer.current), []);

  if (!draft) return null;
  const start = async () => {
    setError(null);
    try {
      const j = await api.post('/api/casos-reais', { build: draft, orcamento: budget });
      setJob(j);
      clearInterval(timer.current);
      timer.current = setInterval(async () => {
        const now = await api.get(`/api/casos-reais/${j.id}`);
        setJob(now);
        if (now.state !== 'rodando') clearInterval(timer.current);
      }, 1500);
    } catch (e) {
      setError(e.message);
    }
  };
  const stop = () => job && api.post(`/api/casos-reais/${job.id}/parar`);
  const r = job?.report;
  return (
    <div className="real-cases">
      <section className="panel">
        <h3>{t('rc.title')} · {champion} <Help text={t('rc.help')} /></h3>
        <div className="row">
          <label className="field">{t('rc.budget')}
            <select value={budget} onChange={(e) => setBudget(e.target.value)}>
              {['rapido', 'padrao', 'completo'].map((b) => <option key={b} value={b}>{t(`rc.budget.${b}`)}</option>)}
            </select>
          </label>
          <button className="primary" disabled={running} onClick={start}>{running ? t('rc.running', { done: job.done, total: job.total }) : t('rc.run')}</button>
          {running && <button onClick={stop}>{t('rc.stop')}</button>}
          {preview && <small className="muted">{t('rc.preview', { lane: preview.rota, fights: preview.lutas, n: Object.keys(preview.adversarios ?? {}).length })}</small>}
        </div>
        {error && <div className="error">{error}</div>}
        {job?.state === 'erro' && <div className="error">{job.error}</div>}
      </section>
      {r && (
        <>
          <section className="panel">
            <h4>{t('rc.note')}: {n0(r.note)} <small className="muted">· P20 {n0(r.p20)} · {r.purposeName ?? '—'} · {t('rc.fights', { n: r.fights, s: n0(r.seconds) })}</small></h4>
            <div className="row" style={{ gap: 24, alignItems: 'flex-start' }}>
              <table className="data">
                <thead><tr><th className="l">{t('rc.pace')}</th><th>{t('rc.note')}</th></tr></thead>
                <tbody>{PACES.filter((p) => r.byPace[p] != null).map((p) => <tr key={p}><td className="l">{t(`rc.pace.${p}`)}</td><td><Bar v={r.byPace[p]} /></td></tr>)}</tbody>
              </table>
              <table className="data">
                <thead><tr><th className="l">{t('rc.type')}</th><th>{t('rc.note')}</th></tr></thead>
                <tbody>{Object.entries(r.byType).map(([k, v]) => <tr key={k}><td className="l">{t(`rc.type.${k}`)}</td><td><Bar v={v} /></td></tr>)}</tbody>
              </table>
              <table className="data">
                <thead><tr><th className="l">{t('rc.opponent')}</th><th>{t('rc.note')}</th></tr></thead>
                <tbody>{Object.entries(r.byOpponent).sort((a, b) => a[1] - b[1]).map(([k, v]) => <tr key={k}><td className="l">{k}</td><td><Bar v={v} /></td></tr>)}</tbody>
              </table>
            </div>
          </section>
          <section className="panel">
            <h4>{t('rc.worst')}</h4>
            <table className="data">
              <thead><tr><th className="l">{t('rc.opponent')}</th><th>{t('rc.type')}</th><th>min</th><th>{t('rc.pace')}</th><th>{t('rc.note')}</th><th className="l">{t('rc.parts')}</th></tr></thead>
              <tbody>
                {r.worst.map((c, i) => (
                  <tr key={i}>
                    <td className="l">{c.kase.opponent}</td><td>{t(`rc.type.${c.kase.type}`)}</td><td>{c.kase.minute}</td><td>{t(`rc.pace.${c.kase.pace}`)}</td>
                    <td>{n0(100 * c.score)}</td>
                    <td className="l small">{Object.entries(c.parts).map(([k, v]) => `${k} ${n0(100 * v)}`).join(' · ')}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {r.notes?.length > 0 && <ul className="small muted">{r.notes.map((n, i) => <li key={i}>{n}</li>)}</ul>}
          </section>
        </>
      )}
    </div>
  );
}
