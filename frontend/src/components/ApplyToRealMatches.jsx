import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';
import RouteLink from './RouteLink.jsx';
import { fmt, fmtIc } from './WhatIfPanel.jsx';

const BASE = '/api/partidas-reais/aplicacoes';
const signed = (k, v) => (v == null ? '—' : `${v > 0 ? '+' : ''}${fmt(k, v)}`);
const when = (s) => (s ?? '').replace('T', ' ').slice(0, 16);

/** "contra as suas partidas reais: N partidas, Δ X": one application's summary on one line. */
export function ApplicationSummary({ s }) {
  if (!s) return null;
  return (
    <span>
      {t('ap.summary', { n: s.partidas, k: s.melhores })} Δ <strong>{signed('lado.vida', s.delta?.media)}</strong>{' '}
      <span className="muted">{fmtIc('lado.vida', s.delta)}</span>
      {s.delta_vitoria?.media != null && <span className="muted"> · {t('ap.win')} {signed('lado.vitoria', s.delta_vitoria.media)}</span>}
    </span>
  );
}

/**
 * Rodada 29, part 6: "aplicar às minhas partidas reais" for a saved build or a guide. Every confirmed match where the
 * user played its champion (or the ones chosen) is fought with it against the real build on the same seeds (a guide is
 * read against each match's real opponents); the summary is kept with the build or guide, and each match's screen shows
 * the applications made on it.
 */
export default function ApplyToRealMatches({ build, guide }) {
  const param = build ? `build=${build}` : `guia=${guide}`;
  const key = build ? `b${build}` : `g${guide}`;
  const [open, setOpen] = useState(false);
  // the matches of the target they were read for (a new target reads them again)
  const [loaded, setLoaded] = useState(null);
  const matches = loaded?.param === param ? loaded.list : null;
  const [picked, setPicked] = useState({});
  const [modo, setModo] = useState('time');
  const [sementes, setSementes] = useState(3);
  const [estimate, setEstimate] = useState(null);
  const [list, setList] = useState([]);
  const [shown, setShown] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const reload = () => api.get(`${BASE}?${param}`).then(setList).catch((e) => setError(e.message));
  useEffect(() => {
    setEstimate(null);
    setShown(null);
    setError(null);
    if (!build && !guide) return;
    reload();
  }, [param]);
  useEffect(() => {
    if (!open || matches || (!build && !guide)) return;
    api.get(`${BASE}/partidas?${param}`).then((ms) => {
      setLoaded({ param, list: ms });
      setPicked(Object.fromEntries(ms.filter((m) => !m.pula).map((m) => [m.id, true])));
    }).catch((e) => setError(e.message));
  }, [open, param]);
  const runningRow = list.find((s) => s.estado === 'rodando');
  useTask(`aplicacao-${key}`, !!runningRow, { label: t('ap.task', { name: runningRow?.alvo_nome ?? '' }), done: runningRow?.feitas, total: runningRow?.total });
  useEffect(() => {
    if (!runningRow) return undefined;
    const timer = setInterval(() => {
      reload();
      if (shown?.id === runningRow.id) api.get(`${BASE}/${runningRow.id}`).then(setShown).catch(() => {});
    }, 2000);
    return () => clearInterval(timer);
  }, [runningRow?.id, runningRow?.feitas]);
  useEffect(() => {
    if (shown && shown.estado === 'rodando' && !runningRow) api.get(`${BASE}/${shown.id}`).then(setShown).catch(() => {});
  }, [runningRow?.id]);

  if (!build && !guide) return null;
  const chosen = Object.entries(picked).filter(([, v]) => v).map(([k]) => Number(k));
  const request = () => ({ ...(build ? { build } : { guia: guide }), partidas: chosen, modo, sementes: Number(sementes) || 3 });
  const act = async (fn) => {
    setBusy(true);
    setError(null);
    try {
      await fn();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const doEstimate = () => act(async () => setEstimate(await api.post(`${BASE}/estimativa`, request())));
  const doRun = () => act(async () => { setShown(await api.post(BASE, request())); setEstimate(null); reload(); });
  const show = (id) => act(async () => setShown(await api.get(`${BASE}/${id}`)));
  const post = (id, what) => act(async () => { await api.post(`${BASE}/${id}/${what}`); reload(); });
  const remove = (id) => act(async () => {
    if (!window.confirm(t('ap.deleteConfirm'))) return;
    await api.del(`${BASE}/${id}`);
    if (shown?.id === id) setShown(null);
    reload();
  });
  const last = list.find((s) => s.resumo);

  return (
    <details className="apply-real" open={open} onToggle={(e) => setOpen(e.target.open)}>
      <summary>
        <b>{t('ap.title')}</b>
        {last && <span className="small"> · <ApplicationSummary s={last.resumo} /></span>}
      </summary>
      <p className="muted small">{t('ap.help')}</p>
      {matches && matches.length === 0 && <p className="muted small">{t('ap.noMatches')}</p>}
      {matches && matches.length > 0 && (
        <>
          <div className="row small">
            <button type="button" className="link" onClick={() => setPicked(Object.fromEntries(matches.filter((m) => !m.pula).map((m) => [m.id, true])))}>{t('ap.all')}</button>
            <button type="button" className="link" onClick={() => setPicked({})}>{t('ap.noneSel')}</button>
            <span className="muted">{t('ap.chosen', { n: chosen.length, total: matches.length })}</span>
          </div>
          <ul className="apply-matches small">
            {matches.map((m) => (
              <li key={m.id} className={m.pula ? 'muted' : ''} title={m.pula ?? ''}>
                <label>
                  <input type="checkbox" disabled={!!m.pula} checked={!!picked[m.id]} onChange={(e) => setPicked({ ...picked, [m.id]: e.target.checked })} />
                  {' '}{when(m.data)} · {m.vitoria ? t('real.sb.vitoria') : t('real.sb.derrota')} · {(m.itens ?? []).join(', ')}
                </label>
              </li>
            ))}
          </ul>
          <div className="row small">
            <label className="field-inline">{t('wi.mode')}{' '}
              <select value={modo} onChange={(e) => setModo(e.target.value)}>
                {['time', 'duelo'].map((x) => <option key={x} value={x}>{t(`wi.mode.${x}`)}</option>)}
              </select>
            </label>
            <label className="field-inline">{t('wi.seeds')}{' '}
              <input type="number" min={1} max={20} value={sementes} style={{ width: 56 }} onChange={(e) => setSementes(e.target.value)} />
            </label>
            <button type="button" disabled={busy || !chosen.length} onClick={doEstimate}>{t('wi.estimate')}</button>
            {estimate && (
              <>
                <span>{t('ap.estimated', { m: estimate.partidas?.length, n: estimate.simulacoes, s: estimate.segundos })}</span>
                <button type="button" className="primary" disabled={busy || !!runningRow} onClick={doRun}>{t('ap.run')}</button>
              </>
            )}
          </div>
        </>
      )}
      {error && <p className="error small">{error}</p>}
      {list.length > 0 && (
        <table className="data rm-table small">
          <thead><tr><th>{t('wi.when')}</th><th>{t('wi.mode')}</th><th>{t('wi.state')}</th><th>{t('ap.result')}</th><th /></tr></thead>
          <tbody>
            {list.map((s) => (
              <tr key={s.id} className={shown?.id === s.id ? 'rm-me' : ''}>
                <td>{when(s.criado_em)}</td>
                <td>{t(`wi.mode.${s.pedido?.modo ?? 'time'}`)} · {t('wi.seedsN', { n: s.pedido?.sementes })}</td>
                <td>{t(`wi.state.${s.estado}`)} {s.estado !== 'pronta' && `${s.feitas}/${s.total}`}{s.erro && <span className="error"> {s.erro}</span>}</td>
                <td><ApplicationSummary s={s.resumo} /></td>
                <td>
                  {s.estado === 'pronta' && <button type="button" className="link" onClick={() => show(s.id)}>{t('wi.open')}</button>}
                  {s.estado === 'rodando' && <button type="button" className="link" onClick={() => post(s.id, 'cancelar')}>{t('wi.cancel')}</button>}
                  {['interrompida', 'cancelada', 'erro'].includes(s.estado) && <button type="button" className="link" onClick={() => post(s.id, 'retomar')}>{t('wi.resume')}</button>}
                  <button type="button" className="link" onClick={() => remove(s.id)}>{t('wi.delete')}</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {shown?.resultado?.por_partida && <ApplicationResult r={shown.resultado} />}
    </details>
  );
}

/** Each match of a finished application: the reading (a guide's branch) and the Δ against the real build. */
function ApplicationResult({ r }) {
  return (
    <div className="wi-result">
      <p className="warn small">{r.aviso}</p>
      {r.por_saida?.length > 0 && (
        <table className="data small">
          <caption className="l">{t('ap.byExit')}</caption>
          <thead><tr><th className="l">{t('ap.exit')}</th><th>{t('ap.exitMatches')}</th><th>Δ {t('wi.m.vida')}</th></tr></thead>
          <tbody>{r.por_saida.map((x) => (
            <tr key={x.saida}><td className="l">{x.saida}</td><td>{x.partidas}</td>
              <td>{signed('lado.vida', x.delta?.media)} <span className="muted">{fmtIc('lado.vida', x.delta)}</span></td></tr>
          ))}</tbody>
        </table>
      )}
      <table className="data rm-table small">
        <thead><tr><th>{t('ap.match')}</th><th>{t('ap.real')}</th><th>{t('ap.applied')}</th><th>Δ {t('wi.m.vida')}</th><th>Δ {t('wi.m.vitoria')}</th></tr></thead>
        <tbody>
          {r.por_partida.map((pm) => {
            const d = pm.delta?.[pm.criterio];
            const w = pm.delta?.['lado.vitoria'];
            const sure = d?.ic && (d.ic[0] > 0 || d.ic[1] < 0);
            return (
              <tr key={pm.partida}>
                <td><RouteLink to={`/partidas/${pm.partida}`} back={t('back.application')}>{when(pm.data)}</RouteLink> {pm.vitoria_real ? t('real.sb.vitoria') : t('real.sb.derrota')}</td>
                <td className="muted">{(pm.build_real ?? []).join(', ')}</td>
                <td>{(pm.leitura?.itens ?? []).join(', ')}
                  {pm.leitura?.quando && <span className="muted"> ({pm.leitura.quando.length ? `${t('wi.branch')}: ${pm.leitura.quando.join('; ')}` : t('wi.core')})</span>}</td>
                <td className={sure ? (d.media > 0 ? 'wi-up' : 'wi-down') : ''}>{signed(pm.criterio, d?.media)} <span className="muted">{fmtIc(pm.criterio, d)}</span></td>
                <td>{signed('lado.vitoria', w?.media)}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
      {(r.puladas ?? []).length > 0 && <p className="muted small">{t('ap.skipped')}: {r.puladas.map((x) => `#${x.partida} (${x.motivo})`).join('; ')}</p>}
    </div>
  );
}
