import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import Help from './Help.jsx';

const n1 = (v) => (v == null ? '—' : Number(v).toFixed(1).replace('.', ','));

/** One point of the proof: ok or not, with its numbers. */
function Point({ name, p }) {
  if (!p) return null;
  const extra = Object.entries(p).filter(([k]) => k !== 'ok' && k !== 'ganha').map(([k, v]) => `${k}: ${Array.isArray(v) ? v.join(', ') : typeof v === 'number' ? n1(v) : String(v)}`);
  return <li className={p.ok ? 'ok' : 'bad'}><b>{p.ok ? '✓' : '✗'} {t(`gc.point.${name}`)}</b> <small className="muted">{extra.join(' · ')}</small></li>;
}

/**
 * Admin › Campanhas, "Campanha de guias" (Rodada 34, parts 5 and 6): the AI builds one guide per champion from its
 * trunks (exits by style, branches only past luck); the proof on its champion comes first, and the campaign for the
 * others waits until it passes.
 */
export default function GuideCampaignPanel() {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [names, setNames] = useState('');
  const timer = useRef(null);
  const load = () => api.get('/api/guias/campanha').then(setData).catch((e) => setError(e.message));
  useEffect(() => {
    load();
    return () => clearTimeout(timer.current);
  }, []);
  useEffect(() => {
    clearTimeout(timer.current);
    if (data?.job?.state === 'rodando') timer.current = setTimeout(load, 3000);
  }, [data]);
  const job = data?.job;
  const running = job?.state === 'rodando';
  const start = async (tipo, force = false) => {
    setError(null);
    const campeoes = tipo === 'prova' ? [data?.prova_campeao].filter(Boolean) : names.split(',').map((x) => x.trim()).filter(Boolean);
    try {
      await api.post('/api/guias/campanha', { tipo, campeoes, forcar: force });
      load();
    } catch (e) {
      setError(e.message);
    }
  };
  const proofs = Object.values(data?.provas ?? {});
  return (
    <section className="panel">
      <h2>{t('gc.title')} <Help text={t('gc.help')} /></h2>
      <div className="row">
        <button type="button" disabled={running || !data?.prova_campeao} onClick={() => start('prova')}>{t('gc.proof', { c: data?.prova_campeao ?? '—' })}</button>
        <label className="inline">{t('gc.champions')}<input value={names} placeholder="Ornn, Jinx" onChange={(e) => setNames(e.target.value)} /></label>
        <button type="button" disabled={running || !data?.prova_passou || !names.trim()} onClick={() => start('campanha')}
          title={data?.prova_passou ? '' : t('gc.waitsProof')}>{t('gc.start')}</button>
        {running && <button type="button" className="secondary" onClick={() => api.post('/api/guias/campanha/parar').then(load)}>{t('gc.stop')}</button>}
        {running && <small className="muted">{job.current}: {job.stage} ({job.done}/{job.total})</small>}
      </div>
      {!data?.prova_passou && <p className="muted small">{t('gc.waitsProof')}</p>}
      {error && <div className="error">{error}</div>}
      {job?.state === 'erro' && <div className="error">{job.error}</div>}
      {proofs.map((p) => (
        <div key={p.campeao} className="gc-proof">
          <h3>{t('gc.proofOf', { c: p.campeao })}: {p.passou ? t('gc.passed') : t('gc.failed')}</h3>
          <ul className="gc-points">
            {Object.entries(p.pontos ?? {}).map(([k, v]) => <Point key={k} name={k} p={v} />)}
          </ul>
          <table className="data small">
            <thead><tr><th className="l">{t('gc.exit')}</th><th>{t('gc.stars')}</th><th>{t('g34.q.efetividade')}</th><th>{t('g34.q.versatilidade')}</th><th>{t('g34.q.seguranca')}</th><th>{t('g34.q.carregar')}</th><th className="l">{t('gc.items')}</th></tr></thead>
            <tbody>{(p.saidas ?? []).map((e) => (
              <tr key={e.nome}><td className="l">{e.nome}<br /><small className="muted">{[e.proposito, e.plano, e.runa].filter(Boolean).join(' · ')}</small></td>
                <td>{n1(e.nota_ia)} ★</td><td>{n1(e.qualidades?.efetividade)}</td><td>{n1(e.qualidades?.versatilidade)}</td>
                <td>{n1(e.qualidades?.seguranca)}</td><td>{n1(e.qualidades?.carregar)}</td><td className="l small">{(e.itens ?? []).join(', ')}</td></tr>
            ))}</tbody>
          </table>
          {(p.ramos ?? []).length > 0 ? <ul className="small">{p.ramos.map((r) => <li key={r}>{r}</li>)}</ul> : <p className="muted small">{t('gc.noBranch')}</p>}
        </div>
      ))}
      {job?.kind === 'campanha' && (job.results ?? []).length > 0 && (
        <ul className="small">{job.results.map((r) => <li key={r.campeao}>{r.campeao}: {t('gc.made', { n: r.guia?.saidas ?? 0, b: (r.ramos ?? []).length })}</li>)}</ul>
      )}
    </section>
  );
}
