import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';
import { guideShape } from '../guideShape.js';
import { conditionText } from './GuideFlow.jsx';
import GuideCore from './GuideCore.jsx';

/** Where an assembled guide waits to be opened in Build › Guias. */
export const ASSEMBLED_KEY = 'guia-montada';

/**
 * Rodada 22, part 4: a guide assembled from the real cases, delivered bit by bit: the core first, the branches as the
 * other candidates' fights finish (the bell shows the progress). `request` is the body of POST /api/guias/montar.
 */
export default function GuideAssemblyPanel({ request, itemName, onUse, label }) {
  const [job, setJob] = useState(null);
  const [error, setError] = useState(null);
  const [budget, setBudget] = useState('rapido');
  const timer = useRef(null);
  const running = job?.state === 'rodando';
  useTask(`montar-guia-${label ?? ''}`, running, { label: t('assemble.task'), done: job?.done, total: job?.total, path: '/build/guias' });
  useEffect(() => () => clearInterval(timer.current), []);

  const start = async () => {
    setError(null);
    try {
      const j = await api.post('/api/guias/montar', { ...request, orcamento: budget });
      setJob(j);
      clearInterval(timer.current);
      timer.current = setInterval(async () => {
        const now = await api.get(`/api/guias/montar/${j.id}`);
        setJob(now);
        if (now.state !== 'rodando') clearInterval(timer.current);
      }, 1500);
    } catch (e) {
      setError(e.message);
    }
  };
  const use = () => {
    if (!job?.guide) return;
    if (onUse) onUse(job.guide);
    else {
      localStorage.setItem(ASSEMBLED_KEY, JSON.stringify(job.guide));
      window.location.hash = '#/build/guias';
    }
  };
  const shape = job?.guide?.nodes?.length ? guideShape(job.guide.nodes, (c) => conditionText(c, itemName).replace(/[?]$/, '')) : null;
  return (
    <div className="guide-assembly">
      <div className="row">
        <label className="field">{t('rc.budget')}
          <select value={budget} onChange={(e) => setBudget(e.target.value)}>
            {['rapido', 'padrao', 'completo'].map((b) => <option key={b} value={b}>{t(`rc.budget.${b}`)}</option>)}
          </select>
        </label>
        <button className="primary" disabled={running} onClick={start} title={t('assemble.help')}>
          {running ? t('assemble.running', { stage: job.stage, done: job.done, total: job.total }) : t('assemble.run')}
        </button>
        {running && <button onClick={() => api.post(`/api/guias/montar/${job.id}/parar`)}>{t('rc.stop')}</button>}
        {job?.guide && <button onClick={use}>{t('assemble.use')}</button>}
      </div>
      {error && <div className="error">{error}</div>}
      {job?.state === 'erro' && <div className="error">{job.error}</div>}
      {job && (
        <p className="small muted">
          {t('assemble.notes', { core: Math.round(job.coreNote ?? 0), guide: Math.round(job.guideNote ?? 0), n: job.branches?.length ?? 0 })}
          {job.candidates?.length > 0 && ` · ${t('assemble.candidates')}: ${job.candidates.join(' | ')}`}
        </p>
      )}
      {shape && <GuideCore shape={shape} itemName={itemName} />}
      {job?.branches?.length > 0 && (
        <ul className="small">
          {job.branches.map((b, i) => (
            <li key={i}>{b.when}: {b.label} — +{Math.round(b.gain)} ({Math.round(100 * b.support)}% {t('assemble.ofCases')})</li>
          ))}
        </ul>
      )}
      {job?.preMatch?.length > 0 && (
        <>
          <strong className="small">{t('guide.pre.title')}</strong>
          <ul className="small">
            {job.preMatch.map((p, i) => (
              <li key={i}>{p.cond ? `${t('guide.cond.adversario_perfil')} ${String(p.cond.value).replace(/_/g, ' ')}` : t('guide.pre.always')}: <b>{p.runePage?.keystone ?? '—'}</b> · {(p.spells ?? []).join(' + ')} <span className="muted">{p.note}</span></li>
            ))}
          </ul>
        </>
      )}
      {job?.notes?.length > 0 && <ul className="small muted">{job.notes.map((n, i) => <li key={i}>{n}</li>)}</ul>}
    </div>
  );
}
