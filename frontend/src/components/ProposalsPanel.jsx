import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';
import { calibrated, fmt, fmtIc } from './WhatIfPanel.jsx';

/** The measure's label: the side's or the player's, by the "e se" names. */
const label = (k) => `${k.startsWith('lado.') ? t('wi.side') : k.split('.')[0]} · ${t(`wi.m.${k.split('.')[1]}`)}`;
const signed = (k, v) => (v == null ? '—' : `${v > 0 ? '+' : ''}${fmt(k, v)}`);

/**
 * Rodada 29, part 5: proposals of build changes near the real build, for the user's player (or any other on request):
 * one item, the boots, the last two items (replaced, or in the other order), the keystone and the secondary rune; the
 * candidates come from the natural progression (fed by the Discovery) against this match's enemies, within the
 * calculator's pool, read by the purpose. The three best with their Δ, interval and measured reason; "aplicar como
 * variante" opens them in the "e se" tab.
 */
export default function ProposalsPanel({ m, onApply }) {
  const id = m.partida.id;
  const players = (m.jogadores ?? []).filter((p) => p.campeao);
  const [jogador, setJogador] = useState(m.meu ?? 'a1');
  const [modo, setModo] = useState('time');
  const [sementes, setSementes] = useState(3);
  const [maximo, setMaximo] = useState(14);
  const [estimate, setEstimate] = useState(null);
  const [list, setList] = useState([]);
  const [shown, setShown] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const reload = () => api.get(`/api/partidas-reais/${id}/propostas`).then(setList).catch((e) => setError(e.message));
  useEffect(() => { reload(); }, [id]);
  const runningRow = list.find((s) => s.estado === 'rodando');
  useTask(`propostas-${id}`, !!runningRow, { label: t('pr.task', { id }), done: runningRow?.feitas, total: runningRow?.total, path: `/partidas/${id}` });
  useEffect(() => {
    if (!runningRow) return undefined;
    const timer = setInterval(() => {
      reload();
      if (shown?.id === runningRow.id) api.get(`/api/partidas-reais/propostas/${runningRow.id}`).then(setShown).catch(() => {});
    }, 2000);
    return () => clearInterval(timer);
  }, [runningRow?.id, runningRow?.feitas]);
  // a finished job shows itself
  useEffect(() => {
    if (shown && shown.estado === 'rodando' && !runningRow) api.get(`/api/partidas-reais/propostas/${shown.id}`).then(setShown).catch(() => {});
  }, [runningRow?.id]);

  const request = () => ({ jogador, modo, sementes: Number(sementes) || 3, maximo: Number(maximo) || 14 });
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
  const doEstimate = () => act(async () => setEstimate(await api.post(`/api/partidas-reais/${id}/propostas/estimativa`, request())));
  const doRun = () => act(async () => {
    const row = await api.post(`/api/partidas-reais/${id}/propostas`, request());
    setEstimate(null);
    setShown(row);
    reload();
  });
  const show = (pid) => act(async () => setShown(await api.get(`/api/partidas-reais/propostas/${pid}`)));
  const post = (pid, what) => act(async () => { await api.post(`/api/partidas-reais/propostas/${pid}/${what}`); reload(); });
  const remove = (pid) => act(async () => {
    if (!window.confirm(t('pr.deleteConfirm'))) return;
    await api.del(`/api/partidas-reais/propostas/${pid}`);
    if (shown?.id === pid) setShown(null);
    reload();
  });

  return (
    <div className="what-if">
      <p className="muted small">{t('pr.help')}</p>
      <div className="row small">
        <label className="field-inline">{t('wi.player')}{' '}
          <select value={jogador} onChange={(e) => { setJogador(e.target.value); setEstimate(null); }}>
            {players.map((p) => <option key={p.jogador} value={p.jogador}>{p.campeao} · {p.jogador}{p.jogador === m.meu ? ` (${m.partida?.colega ? m.partida.conta : t('pr.me')})` : ''}</option>)}
          </select>
        </label>
        <label className="field-inline">{t('wi.mode')}{' '}
          <select value={modo} onChange={(e) => setModo(e.target.value)}>
            {['time', 'duelo'].map((x) => <option key={x} value={x}>{t(`wi.mode.${x}`)}</option>)}
          </select>
        </label>
        <label className="field-inline">{t('wi.seeds')}{' '}
          <input type="number" min={1} max={20} value={sementes} style={{ width: 56 }} onChange={(e) => setSementes(e.target.value)} />
        </label>
        <label className="field-inline">{t('pr.max')}{' '}
          <input type="number" min={1} max={30} value={maximo} style={{ width: 56 }} onChange={(e) => setMaximo(e.target.value)} />
        </label>
        <button type="button" disabled={busy} onClick={doEstimate}>{t('pr.estimate')}</button>
        {error && <span className="error">{error}</span>}
      </div>
      {estimate && (
        <div className="small">
          <table className="data rm-table small">
            <thead><tr><th>{t('pr.kind')}</th><th>{t('pr.change')}</th><th>{t('pr.purpose')}</th><th>{t('pr.source')}</th></tr></thead>
            <tbody>
              {(estimate.candidatas ?? []).map((c, i) => (
                <tr key={i}>
                  <td>{t(`pr.k.${c.tipo}`)}</td>
                  <td>{c.descricao}</td>
                  <td>{c.proposito == null ? '—' : c.proposito ? t('pr.inPurpose', { n: c.coerencia }) : t('pr.science', { n: c.coerencia })}</td>
                  <td className="muted">{c.fonte}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="row">
            <span>{t('pr.estimated', { n: estimate.simulacoes, s: estimate.segundos })}</span>
            <button type="button" className="primary" disabled={busy || !!runningRow || !(estimate.candidatas ?? []).length} onClick={doRun}>{t('pr.run')}</button>
          </div>
        </div>
      )}

      <h4>{t('pr.list')}</h4>
      {list.length === 0 ? <p className="muted small">{t('pr.none')}</p> : (
        <table className="data rm-table small">
          <thead><tr><th>{t('wi.when')}</th><th>{t('wi.player')}</th><th>{t('wi.mode')}</th><th>{t('wi.state')}</th><th /></tr></thead>
          <tbody>
            {list.map((s) => (
              <tr key={s.id} className={shown?.id === s.id ? 'rm-me' : ''}>
                <td>{(s.criado_em ?? '').replace('T', ' ').slice(0, 16)}</td>
                <td>{s.jogador}</td>
                <td>{t(`wi.mode.${s.pedido?.modo ?? 'time'}`)} · {t('wi.seedsN', { n: s.pedido?.sementes })}</td>
                <td>{t(`wi.state.${s.estado}`)} {s.estado !== 'pronta' && `${s.feitas}/${s.total}`}{s.erro && <span className="error"> {s.erro}</span>}</td>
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
      {shown?.resultado && <ProposalResult r={shown.resultado} onApply={onApply} />}
    </div>
  );
}

function ProposalCard({ c, r, onApply, science }) {
  const k = r.criterio;
  const follows = r.acompanha ?? {};
  return (
    <li className="pr-card">
      <div>
        <strong>{t(`pr.k.${c.tipo}`)}:</strong> {c.descricao}
        {science && <span className="warn"> · {t('pr.scienceMargin', { n: c.margem })}</span>}
      </div>
      <div className="small">
        {label(k)}: <strong>{signed(k, c.criterio?.media)}</strong> <span className="muted">{fmtIc(k, c.criterio)}</span>
        {c.coerencia != null && <span className="muted"> · {t('pr.coherence', { n: c.coerencia })}</span>}
      </div>
      <div className="small">
        {t('pr.reason')}: {(c.motivo ?? []).length === 0 ? <span className="muted">{t('pr.noReason')}</span>
          : (c.motivo ?? []).map((w) => {
            const cal = calibrated(w.medida);
            const warn = cal && follows.fonte != null && follows[cal] === false;
            return (
              <span key={w.medida} className={w.media > 0 ? 'wi-up' : 'wi-down'}>
                {label(w.medida)} {signed(w.medida, w.media)} <span className="muted">{fmtIc(w.medida, w)}</span>{warn && <span className="warn" title={t('wi.notFollowedHelp')}> ⚠</span>};{' '}
              </span>
            );
          })}
      </div>
      <button type="button" className="link" onClick={() => onApply?.({ [r.jogador]: c.mudanca && Object.fromEntries(Object.entries(c.mudanca).filter(([, v]) => v != null)) })}>
        {t('pr.apply')}
      </button>
    </li>
  );
}

/** The three best (in purpose), the science ones apart, and every candidate fought. */
function ProposalResult({ r, onApply }) {
  const [all, setAll] = useState(false);
  const k = r.criterio;
  return (
    <div className="wi-result">
      <h4>{t('pr.result', { p: r.jogador })} <small className="muted">{t(`wi.mode.${r.modo}`)} · {t('wi.seedsN', { n: r.sementes })} · {t('pr.criterion')}: {label(k)}</small></h4>
      <p className="warn small">{r.aviso}</p>
      {(r.melhores ?? []).length === 0 ? <p className="muted">{t('pr.noneBest')}</p> : (
        <ol className="pr-list">{r.melhores.map((c) => <ProposalCard key={c.chave} c={c} r={r} onApply={onApply} />)}</ol>
      )}
      {(r.ciencia ?? []).length > 0 && (
        <>
          <h5>{t('pr.scienceTitle', { n: r.margem_ciencia })}</h5>
          <ul className="pr-list">{r.ciencia.map((c) => <ProposalCard key={c.chave} c={c} r={r} onApply={onApply} science />)}</ul>
        </>
      )}
      <label className="small"><input type="checkbox" checked={all} onChange={(e) => setAll(e.target.checked)} /> {t('pr.all', { n: (r.todas ?? []).length })}</label>
      {all && (
        <table className="data rm-table small">
          <thead><tr><th>{t('pr.kind')}</th><th>{t('pr.change')}</th><th>Δ {label(k)}</th><th>Δ {label('lado.vitoria')}</th><th>{t('pr.purpose')}</th></tr></thead>
          <tbody>
            {(r.todas ?? []).map((c) => (
              <tr key={c.chave}>
                <td>{t(`pr.k.${c.tipo}`)}</td>
                <td>{c.descricao}</td>
                <td>{signed(k, c.criterio?.media)} <span className="muted">{fmtIc(k, c.criterio)}</span></td>
                <td>{signed('lado.vitoria', c.delta?.['lado.vitoria']?.media)}</td>
                <td>{c.proposito == null ? '—' : c.proposito ? t('pr.inPurpose', { n: c.coerencia }) : t('pr.science', { n: c.coerencia })}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
