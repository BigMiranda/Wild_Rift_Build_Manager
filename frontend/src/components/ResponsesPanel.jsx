import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t, currentLang } from '../i18n.js';
import { useTask } from '../tasks.js';
import Help from './Help.jsx';

const f1 = (v) => (v == null ? '—' : (Math.round(v * 10) / 10).toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR'));

/**
 * Rodada 28, part 4: the measured responses to each threat profile. A batch (the opponents' profiles, then the
 * response fights, then the generated recipe file), the recipe with its verdicts and the user's case.
 */
export default function ResponsesPanel() {
  const [budget, setBudget] = useState('rapido');
  const [estimate, setEstimate] = useState(null);
  const [job, setJob] = useState(null);
  const [recipe, setRecipe] = useState(null);
  const [verdict, setVerdict] = useState('entra');
  const [profile, setProfile] = useState('');
  const [userCase, setUserCase] = useState(null);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const running = job?.state === 'rodando';
  useTask('respostas', running, { label: t('resp.task'), done: job?.done, total: job?.total, path: '/relatorios/estilos' });

  const load = () => {
    api.get(`/api/respostas/estimativa?orcamento=${budget}`).then(setEstimate).catch(() => setEstimate(null));
    api.get(`/api/respostas/receita?orcamento=${budget}`).then(setRecipe).catch((e) => setError(e.message));
    api.get(`/api/respostas/caso-usuario?orcamento=${budget}`).then(setUserCase).catch(() => setUserCase(null));
  };
  useEffect(load, [budget]);
  useEffect(() => {
    api.get('/api/respostas/lotes').then((js) => {
      const live = (js ?? []).find((j) => j.state === 'rodando');
      if (live) follow(live);
    }).catch(() => {});
    return () => clearInterval(timer.current);
  }, []);

  const follow = (j) => {
    setJob(j);
    clearInterval(timer.current);
    timer.current = setInterval(async () => {
      try {
        const now = await api.get(`/api/respostas/lotes/${j.id}`);
        setJob(now);
        if (now.state !== 'rodando') {
          clearInterval(timer.current);
          load();
        }
      } catch {
        clearInterval(timer.current);
      }
    }, 3000);
  };
  const start = async () => {
    setError(null);
    try {
      follow(await api.post('/api/respostas/rodar', { orcamento: budget }));
    } catch (e) {
      setError(e.message);
    }
  };
  const stop = () => job && api.post(`/api/respostas/lotes/${job.id}/parar`, {});

  const profiles = [...new Set((recipe ?? []).map((e) => e.profile))].sort();
  const rows = (recipe ?? []).filter((e) => (verdict === 'todas' || e.verdict === verdict) && (!profile || e.profile === profile))
    .sort((a, b) => b.mean - a.mean);
  return (
    <div className="responses">
      <h3>{t('resp.title')} <Help text={t('resp.help')} /></h3>
      {error && <p className="error">{error}</p>}
      <div className="row">
        <label className="inline">{t('threat.budget')}
          <select value={budget} onChange={(e) => setBudget(e.target.value)}>
            <option value="rapido">{t('threat.budget.rapido')}</option>
            <option value="completo">{t('threat.budget.completo')}</option>
          </select>
        </label>
        {estimate && <small className="muted">{t('resp.estimate', { n: estimate.lutas, miss: estimate.faltam, s: Math.ceil(estimate.segundos / 60) })}</small>}
        {!running && <button onClick={start}>{t('resp.run')}</button>}
        {running && <button onClick={stop}>{t('threat.stop')}</button>}
        {job && <small className="muted">{t('resp.job', { state: job.state, step: job.step ?? '', done: job.done, total: job.total, kept: job.kept, failed: job.failed })}</small>}
      </div>

      <div className="row">
        <label className="inline">{t('resp.verdict')}
          <select value={verdict} onChange={(e) => setVerdict(e.target.value)}>
            {['entra', 'ruim', 'neutra', 'poucos', 'todas'].map((v) => <option key={v} value={v}>{t(`resp.v.${v}`)}</option>)}
          </select>
        </label>
        <label className="inline">{t('resp.profile')}
          <select value={profile} onChange={(e) => setProfile(e.target.value)}>
            <option value="">{t('resp.any')}</option>
            {profiles.map((p) => <option key={p} value={p}>{p}</option>)}
          </select>
        </label>
        <small className="muted">{t('resp.count', { n: rows.length })}</small>
      </div>
      {rows.length > 0 && (
        <table className="compact">
          <thead>
            <tr>
              <th>{t('resp.profile')}</th><th>{t('resp.group')}</th><th>{t('resp.response')}</th><th>{t('resp.pairs')}</th>
              <th title={t('resp.deltaTitle')}>Δ</th><th>{t('resp.interval')}</th><th>{t('resp.agree')}</th><th>{t('resp.others')}</th><th>{t('resp.verdict')}</th>
            </tr>
          </thead>
          <tbody>
            {rows.slice(0, 200).map((e, i) => (
              <tr key={i} className={`resp-${e.verdict}`}>
                <td>{e.profile}</td>
                <td>{e.group}</td>
                <td title={e.response}>{e.responseName}</td>
                <td className="num">{e.pairs}</td>
                <td className="num">{f1(e.mean)}</td>
                <td className="num">{f1(e.low)} – {f1(e.high)}</td>
                <td className="num" title={e.disagree?.join('\n')}>{Math.round(100 * e.agree)}%</td>
                <td><small>{Object.entries(e.others ?? {}).map(([k, v]) => `${t(`resp.m.${k}`)} ${f1(v)}`).join(' · ')}</small></td>
                <td>{t(`resp.v.${e.verdict}`)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {userCase?.respostas && Object.keys(userCase.respostas).length > 0 && (
        <>
          <h4>{t('resp.userCase')} <Help text={t('resp.userCaseHelp')} /></h4>
          <table className="compact">
            <thead><tr><th>{t('resp.response')}</th><th>{t('resp.allPairs')}</th><th>{t('resp.casePairs')}</th></tr></thead>
            <tbody>
              {Object.entries(userCase.respostas).map(([k, r]) => (
                <tr key={k}>
                  <td>{r.nome}</td>
                  {['todos', 'perfil_do_caso'].map((c) => (
                    <td key={c} className="num">{r[c] ? `${f1(r[c].mean)} (${f1(r[c].low)} – ${f1(r[c].high)}, n=${r[c].n})` : '—'}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
          <small className="muted">{t('resp.caseProfiles', { list: Object.entries(userCase.perfis_adversarios ?? {}).map(([c, p]) => `${c}: ${p.join(', ') || '—'}`).join(' · ') })}</small>
        </>
      )}
    </div>
  );
}
