import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t, currentLang } from '../i18n.js';
import { useBuild } from '../buildContext.jsx';
import { useTask } from '../tasks.js';
import { usePlans, planName } from '../plans.js';
import { loadChampions } from '../components/ChampionPicker.jsx';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import Help from '../components/Help.jsx';
import ResponsesPanel from '../components/ResponsesPanel.jsx';

const pct = (v) => (v == null ? '—' : `${Math.round(100 * v)}%`);
const POSTURES = ['padrao', 'agressivo', 'cauteloso', 'enrolar', 'fugir', 'farmar'];

/** A profile in words, with the numbers behind each label one hover away. */
export function ProfileText({ phase }) {
  if (!phase) return <span className="muted">{t('threat.none')}</span>;
  const en = currentLang() === 'en';
  return (
    <span className="threat-labels">
      {phase.labels.map((l) => (
        <span key={l.key} className={`threat-tag${l.incomplete ? ' warn' : ''}`}
          title={`${Object.entries(l.because).map(([k, [v, lim]]) => `${k} ${v} ≥ ${lim}`).join(' · ')}${l.incomplete ? ` — ${t('threat.incomplete', { gaps: l.gaps.join(', ') || 'D' })}` : ''}`}>
          {en ? l.nameEn : l.name}{l.incomplete ? ' ⚠' : ''}
        </span>
      ))}
      {phase.damageType && <span className="threat-tag type">{en ? phase.damageTypeEn : phase.damageType}</span>}
    </span>
  );
}

/** The derived measures of a phase, in a small table. */
function Measures({ m }) {
  const rows = [
    ['ataques', pct], ['habilidades', pct], ['periodico', pct], ['cutucada', pct], ['explosao', pct], ['sustentado', pct],
    ['trocas_por_min', (v) => v], ['troca_media', (v) => `${v} s`], ['corpo', pct], ['sustento', pct], ['sustento_aliados', pct],
    ['avanco_entra', (v) => v], ['avanco_sai', (v) => v], ['controle', (v) => `${v} s`],
    ['fisico', pct], ['magico', pct], ['verdadeiro', pct], ['dano_por_luta', (v) => Math.round(v)], ['venceu', pct],
  ];
  return (
    <table className="compact threat-measures">
      <tbody>
        {rows.map(([k, f]) => (
          <tr key={k}><td title={t(`threat.m.${k}.title`)}>{t(`threat.m.${k}`)}</td><td className="num">{m?.[k] == null ? '—' : f(m[k])}</td></tr>
        ))}
      </tbody>
    </table>
  );
}

/** Rodada 28, parts 1 and 2: Relatórios › Estilos e perfis. A champion's game styles and the threat profile of each. */
/** Part 3: a style's effectiveness with its interval, viable or not, and its highlight with the measured reason. */
function Rating({ r }) {
  if (!r?.effectiveness) return <span className="muted">—</span>;
  const e = r.effectiveness;
  const parts = Object.entries(r.parts ?? {}).filter(([, p]) => p)
    .map(([k, p]) => `${t(`threat.part.${k}`)}: ${f1(p.mean)} (${f1(p.low)}–${f1(p.high)}, n=${p.n})`).join(' · ');
  const en = currentLang() === 'en';
  return (
    <span title={parts}>
      {f1(e.mean)} <small className="muted">({f1(e.low)}–{f1(e.high)})</small>
      {' '}{r.viable ? <span className="threat-viable">{t('threat.viable')}</span> : <span className="muted">{t('threat.notViable', { gap: f1(r.gap) })}</span>}
      {r.highlight && <span className={`threat-hl threat-hl-${r.highlight}`} title={en ? r.whyEn : r.why}> {t(`threat.hl.${r.highlight}`)}</span>}
    </span>
  );
}

function f1(v) {
  return v == null ? '—' : (Math.round(v * 10) / 10).toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR');
}

/** Where the probability leaned, and the meta's win rate shown beside (calibrated only with 21.b's calibration). */
function RatingNotes({ data }) {
  const p = data.probability ?? {};
  const lanes = Object.entries(p.meta_rotas ?? {}).map(([k, v]) => `${k} ${Math.round(100 * v)}%`).join(' · ');
  const byPurpose = Object.entries(p.builds_por_proposito ?? {}).map(([k, v]) => `${k} ${v}`).join(' · ');
  return (
    <p className="muted small">
      {t('threat.probSources', { lanes: lanes || t('threat.none'), builds: byPurpose || t('threat.none') })}{' '}
      {data.calibrated ? t('threat.calibrated') : t('threat.notCalibrated')}
    </p>
  );
}

export default function StylesProfiles() {
  const { draft } = useBuild();
  const plans = usePlans();
  const [champs, setChamps] = useState([]);
  const [champion, setChampion] = useState('Malphite');
  const [data, setData] = useState(null);
  const [open, setOpen] = useState(null);
  const [budget, setBudget] = useState('rapido');
  const [topOnly, setTopOnly] = useState(false);
  const [estimate, setEstimate] = useState(null);
  const [job, setJob] = useState(null);
  const [expected, setExpected] = useState(null);
  const [form, setForm] = useState(null);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const running = job?.state === 'rodando';
  useTask('perfis-ameaca', running, { label: t('threat.task'), done: job?.done, total: job?.total, path: '/relatorios/estilos' });

  useEffect(() => { loadChampions().then(setChamps).catch(() => setChamps([])); }, []);
  useEffect(() => {
    const c = champs.find((x) => x.code === draft?.unitCode);
    if (c) setChampion(c.nome);
  }, [champs, draft?.unitCode]);
  const load = () => {
    setError(null);
    api.get(`/api/perfis-ameaca?campeao=${encodeURIComponent(champion)}`).then(setData).catch((e) => { setData(null); setError(e.message); });
    api.get(`/api/perfis-ameaca/estimativa?campeoes=${encodeURIComponent(champion)}&orcamento=${budget}&soProvavel=${topOnly}`)
      .then(setEstimate).catch(() => setEstimate(null));
  };
  useEffect(load, [champion, budget, topOnly]);
  useEffect(() => () => clearInterval(timer.current), []);

  const start = async (names) => {
    setError(null);
    try {
      const j = await api.post('/api/perfis-ameaca/rodar', { campeoes: names, orcamento: budget, so_provavel: topOnly });
      setJob(j);
      clearInterval(timer.current);
      timer.current = setInterval(async () => {
        const now = await api.get(`/api/perfis-ameaca/lotes/${j.id}`);
        setJob(now);
        if (now.state !== 'rodando') {
          clearInterval(timer.current);
          load();
        }
      }, 1500);
    } catch (e) {
      setError(e.message);
    }
  };
  const stop = () => job && api.post(`/api/perfis-ameaca/lotes/${job.id}/parar`, {});
  const saveStyle = async () => {
    try {
      await api.post(`/api/estilos?campeao=${encodeURIComponent(champion)}`, form);
      setForm(null);
      load();
    } catch (e) {
      setError(e.message);
    }
  };
  const remove = async (key) => {
    await api.del(`/api/estilos/${key.replace('usuario:', '')}`);
    load();
  };
  const en = currentLang() === 'en';

  return (
    <section className="panel styles-profiles">
      <h2>{t('threat.title')} <Help text={t('threat.help')} /></h2>
      <div className="row">
        <label className="inline">{t('threat.champion')}
          <select value={champion} onChange={(e) => setChampion(e.target.value)}>
            {champs.map((c) => <option key={c.code} value={c.nome}>{c.nome}</option>)}
          </select>
        </label>
        <ChampionAvatar name={champion} size={28} />
        {data?.real && (
          <small className="muted" title={t('threat.realTitle')}>
            {t('threat.real', { type: en ? data.real.tipo_en : data.real.tipo, n: data.real.jogadores, f: pct(data.real.partes.fisico), m: pct(data.real.partes.magico), v: pct(data.real.partes.verdadeiro) })}
          </small>
        )}
      </div>
      {error && <p className="error">{error}</p>}

      <h3>{t('threat.styles')}</h3>
      <table className="compact">
        <thead>
          <tr>
            <th>{t('threat.col.style')}</th><th>{t('threat.col.lane')}</th><th>{t('threat.col.plan')}</th><th>{t('threat.col.page')}</th>
            <th>{t('threat.col.posture')}</th><th title={t('threat.col.priorTitle')}>{t('threat.col.prior')}</th>
            <th title={t('threat.col.effTitle')}>{t('threat.col.eff')}</th><th title={t('threat.col.probTitle')}>{t('threat.col.prob')}</th>
            <th title={t('threat.col.metaWinTitle')}>{t('threat.col.metaWin')}</th><th>{t('threat.col.profile')}</th><th />
          </tr>
        </thead>
        <tbody>
          {(data?.styles ?? []).map((s, i) => (
            <tr key={s.style.key} className={i === 0 ? 'threat-top' : ''}>
              <td>{s.style.name}{s.style.origin === 'usuario' && <small className="muted"> · {t('threat.byHand')}</small>}</td>
              <td>{s.style.lane ?? '—'}</td>
              <td title={s.style.notes?.join(' · ')}>{s.style.planName ?? '—'}</td>
              <td title={Object.entries(s.style.pageSources ?? {}).map(([k, v]) => `${k}: ${v}`).join(' · ')}>{s.style.keystone ?? '—'}</td>
              <td>{s.style.posture}</td>
              <td className="num">{s.style.origin === 'usuario' ? '—' : pct(s.style.prior)}</td>
              <td className="num"><Rating r={s.rating} /></td>
              <td className="num">{s.rating ? pct(s.rating.probability) : '—'}</td>
              <td className="num">{s.metaWin == null ? '—' : pct(s.metaWin)}</td>
              <td>
                <ProfileText phase={s.lanes} />
                {s.phases.length > 0 && (
                  <button className="link" onClick={() => setOpen(open === s.style.key ? null : s.style.key)}>
                    {open === s.style.key ? t('threat.hide') : t('threat.phases', { n: s.phases.length, f: s.fights })}
                  </button>
                )}
                {open === s.style.key && (
                  <div className="threat-phases">
                    {s.phases.map((p) => (
                      <div key={p.phase}>
                        <b>{en ? p.nameEn : p.name}</b> <small className="muted">({t('threat.fights', { n: p.fights })})</small>: <ProfileText phase={p} />
                        <Measures m={p.measures} />
                      </div>
                    ))}
                  </div>
                )}
              </td>
              <td>{s.style.origin === 'usuario' && <button className="link" onClick={() => remove(s.style.key)}>{t('threat.delete')}</button>}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {data && <RatingNotes data={data} />}
      {!form && <button className="link" onClick={() => setForm({ rota: data?.styles?.[0]?.style?.lane, postura: 'padrao', plano: 'troca_longa' })}>{t('threat.newStyle')}</button>}
      {form && (
        <div className="row threat-form">
          <input placeholder={t('threat.f.name')} value={form.nome ?? ''} onChange={(e) => setForm({ ...form, nome: e.target.value })} />
          <input placeholder={t('threat.col.lane')} value={form.rota ?? ''} onChange={(e) => setForm({ ...form, rota: e.target.value })} />
          <input placeholder={t('threat.f.keystone')} value={form.essencial ?? ''} onChange={(e) => setForm({ ...form, essencial: e.target.value })} />
          <select value={form.plano} onChange={(e) => setForm({ ...form, plano: e.target.value })}>
            {plans.map((p) => <option key={p.chave} value={p.chave}>{planName(p, currentLang())}</option>)}
          </select>
          <select value={form.postura} onChange={(e) => setForm({ ...form, postura: e.target.value })}>
            {POSTURES.map((p) => <option key={p} value={p}>{p}</option>)}
          </select>
          <button onClick={saveStyle}>{t('threat.f.save')}</button>
          <button className="link" onClick={() => setForm(null)}>{t('threat.f.cancel')}</button>
        </div>
      )}

      <h3>{t('threat.measure')}</h3>
      <div className="row">
        <label className="inline">{t('threat.budget')}
          <select value={budget} onChange={(e) => setBudget(e.target.value)}>
            <option value="rapido">{t('threat.budget.rapido')}</option>
            <option value="completo">{t('threat.budget.completo')}</option>
          </select>
        </label>
        <label className="check"><input type="checkbox" checked={topOnly} onChange={(e) => setTopOnly(e.target.checked)} />{t('threat.topOnly')}</label>
        {estimate && <small className="muted" title={estimate.fonte_tempo}>{t('threat.estimate', { n: estimate.lutas, miss: estimate.faltam, s: Math.ceil(estimate.segundos / 60) })}</small>}
        {!running && <button onClick={() => start([champion])} disabled={estimate?.faltam === 0}>{t('threat.run')}</button>}
        {!running && <button className="link" onClick={() => start([])} title={t('threat.runExpectedTitle')}>{t('threat.runExpected')}</button>}
        {running && <button onClick={stop}>{t('threat.stop')}</button>}
        {job && <small className="muted">{t('threat.job', { state: job.state, done: job.done, total: job.total, kept: job.kept, failed: job.failed })}</small>}
      </div>

      <h3>{t('threat.expected')} <Help text={t('threat.expectedHelp')} /></h3>
      <button className="link" disabled={expected === 'loading'} onClick={() => { setExpected('loading'); api.get('/api/perfis-ameaca/esperados').then(setExpected).catch((e) => { setExpected(null); setError(e.message); }); }}>{t('threat.loadExpected')}</button>
      {expected === 'loading' && <small className="muted"> {t('threat.loading')}</small>}
      {Array.isArray(expected) && (
        <table className="compact">
          <thead><tr><th>{t('threat.champion')}</th><th>{t('threat.col.page')}</th><th>{t('threat.exp.expected')}</th><th>{t('threat.exp.measured')}</th><th>{t('threat.exp.real')}</th><th>{t('threat.exp.agree')}</th></tr></thead>
          <tbody>
            {expected.map((r, i) => (
              <tr key={i}>
                <td>{r.campeao}{r.rota ? ` (${r.rota})` : ''}</td>
                <td>{r.pagina ?? '—'}</td>
                <td>{r.esperado}</td>
                <td>{r.medido ?? <span className="muted">{t('threat.none')}</span>}</td>
                <td>{r.real?.tipo ?? '—'}</td>
                <td>{r.concorda == null ? '—' : r.concorda ? '✓' : `✗ ${[...(r.faltam ?? []), r.tipo_concorda ? null : t('threat.exp.type')].filter(Boolean).join(', ')}`}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <ResponsesPanel />
    </section>
  );
}
