import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';

const pct = (v) => (v == null ? '—' : `${Math.round(100 * v)}%`);
const ppv = (v) => (v == null ? '—' : `${v > 0 ? '+' : ''}${(100 * v).toLocaleString('pt-BR', { maximumFractionDigits: 1, minimumFractionDigits: 1 })} pp`);
const num = (v) => (v == null ? '—' : (Object.is(Math.round(Number(v) * 1000) / 1000, -0) ? 0 : Number(v)).toLocaleString('pt-BR', { maximumFractionDigits: Math.abs(v) < 1 ? 3 : 1 }));

/** The last training (shared with the match editor's "out of your normal"), loaded once per filter. */
const cache = {};
export function loadWinFactors(tipo = '', patch = '', fresh = false) {
  const key = `${tipo}|${patch}`;
  if (fresh || !cache[key]) {
    cache[key] = api.get(`/api/partidas-importadas/vitoria?tipo=${encodeURIComponent(tipo)}&patch=${encodeURIComponent(patch)}`)
      .catch((e) => { delete cache[key]; throw e; });
  }
  return cache[key];
}

/**
 * Rodada 24, part 2: what seems to weigh on the win, from the real matches: two small models over the process metrics
 * (a regularized logistic regression and shallow boosted trees), their accuracy leaving one match out against always
 * guessing the most common result, and each metric's weight (SHAP) with the stability of its sign. The result metrics
 * (gold, kills, towers) are only context. Associations, never causes: "seems to weigh", never "decides".
 */
export default function WinFactorsPanel({ tipo = '', patch = '', version = 0 }) {
  const [data, setData] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  useEffect(() => {
    loadWinFactors(tipo, patch, true).then(setData).catch((e) => setError(e.message));
  }, [tipo, patch, version]);
  const retrain = async () => {
    setBusy(true);
    setError(null);
    try {
      setData(await api.post('/api/partidas-importadas/vitoria/treinar', { tipo: tipo || null, patch: patch || null }));
      loadWinFactors(tipo, patch, true);
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const r = data?.ultimo;
  const top = Math.max(1e-9, ...(r?.importancia ?? []).map((x) => x.shap_arvores + x.shap_logistica));
  return (
    <div className="win-factors">
      <h4>{t('win.title')} <small className="muted">{t('win.help')}</small></h4>
      <div className="row small">
        <span className="muted">{tipo || patch ? t('win.filtered', { f: [tipo, patch].filter(Boolean).join(' · ') }) : t('win.all')}</span>
        <button disabled={busy} onClick={retrain}>{busy ? t('win.training') : t('win.retrain')}</button>
      </div>
      {error && <div className="error">{error}</div>}
      {!r && !busy && <p className="muted small">{t('win.none')}</p>}
      {r?.aviso && <p className="notice small">{r.aviso}</p>}
      {r && !r.aviso && (
        <>
          <p className="small">
            {t('win.base', { n: r.partidas, w: r.vitorias, l: r.partidas - r.vitorias })}{' '}
            {t('win.accuracy', { log: pct(r.modelos.logistica?.acerto), tree: pct(r.modelos.arvores?.acerto), base: pct(r.modelos.base?.acerto), engine: r.modelos.arvores?.motor ?? 'numpy' })}
          </p>
          <p className="muted small">{t('win.caveat')}</p>
          <table className="data small win-table">
            <thead>
              <tr><th className="l">{t('win.metric')}</th><th className="l">{t('win.weight')}</th><th>{t('win.direction')}</th>
                <th title={t('win.stableHelp')}>{t('win.stable')}</th><th>{t('win.inWins')}</th><th>{t('win.inLosses')}</th>
                <th title={t('win.aheadHelp')}>{t('win.ahead')}</th><th title={t('win.aheadHelp')}>{t('win.behind')}</th><th className="l">{t('win.reading')}</th></tr>
            </thead>
            <tbody>
              {r.importancia.map((x) => (
                <tr key={x.chave} className={x.sinal_estavel < 0.8 ? 'muted' : ''}>
                  <td className="l">{x.nome}</td>
                  <td className="l"><span className="win-bar" style={{ width: `${Math.round(100 * (x.shap_arvores + x.shap_logistica) / top)}px` }} /></td>
                  <td className={x.direcao === 'mais ajuda' ? 'good' : 'bad'}>{t(x.direcao === 'mais ajuda' ? 'win.helps' : 'win.hurts')}
                    {x.direcao_arvores !== 'misto' && x.direcao_arvores !== x.direcao ? ` (${t('win.treesDisagree')})` : ''}</td>
                  <td>{pct(x.sinal_estavel)}</td>
                  <td>{num(x.media_vitorias)}</td>
                  <td>{num(x.media_derrotas)}</td>
                  <td>{num(x.por_ouro_10?.frente?.efeito)}</td>
                  <td>{num(x.por_ouro_10?.atras?.efeito)}</td>
                  <td className={`l${/consequ/.test(x.leitura ?? '') ? ' bad' : ''}`}>{x.leitura ? t(`win.read.${readKey(x.leitura)}`) : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {r.ouro_10?.grupos && (
            <p className="muted small">{t('win.groups', {
              a: r.ouro_10.grupos.frente.partidas, aw: r.ouro_10.grupos.frente.vitorias, aW: pct(r.ouro_10.grupos.frente.w10_medio),
              b: r.ouro_10.grupos.atras.partidas, bw: r.ouro_10.grupos.atras.vitorias, bW: pct(r.ouro_10.grupos.atras.w10_medio),
            })}</p>
          )}
          {r.metricas.some((m) => !m.no_modelo) && (
            <p className="muted small">{t('win.outOfModel', { p: pct(r.cobertura_minima), list: r.metricas.filter((m) => !m.no_modelo).map((m) => `${m.nome} (${pct(m.cobertura)})`).join('; ') })}</p>
          )}
          <h5>{t('win.context')} <small className="muted">{t('win.contextHelp')}</small></h5>
          <table className="data small">
            <thead><tr><th className="l">{t('win.metric')}</th><th>{t('win.inWins')}</th><th>{t('win.inLosses')}</th></tr></thead>
            <tbody>{r.contexto.map((x) => <tr key={x.chave}><td className="l">{x.nome}</td><td>{num(x.media_vitorias)}</td><td>{num(x.media_derrotas)}</td></tr>)}</tbody>
          </table>
          <ChoiceBias b={r.vies_escolhas} />
          {(data.historico ?? []).length > 1 && (
            <>
              <h5>{t('win.history')}</h5>
              <table className="data small">
                <thead><tr><th className="l">{t('win.when')}</th><th>{t('win.matches')}</th><th>{t('win.log')}</th><th>{t('win.trees')}</th><th>{t('win.baseCol')}</th></tr></thead>
                <tbody>{data.historico.slice(-8).map((h, i) => (
                  <tr key={i}><td className="l">{String(h.criado_em).slice(0, 16).replace('T', ' ')}</td><td>{h.partidas}</td>
                    <td>{pct(h.acerto_logistica)}</td><td>{pct(h.acerto_arvores)}</td><td>{pct(h.acerto_base)}</td></tr>
                ))}</tbody>
              </table>
            </>
          )}
        </>
      )}
    </div>
  );
}

/** The leitura's key for the i18n. */
function readKey(l) {
  if (/bem/.test(l)) return 'aheadOnly';
  if (/mal/.test(l)) return 'behindOnly';
  if (/dois/.test(l)) return 'both';
  if (/separa/.test(l)) return 'splits';
  if (/pouco/.test(l)) return 'few';
  return 'weak';
}

/**
 * Rodada 27, part 4: the thesis's selection bias on the user's matches: the mean W of the team at 10 min (by its gold
 * curve) in the matches with each item of the final build or each champion, against all matches.
 */
function ChoiceBias({ b }) {
  if (!b) return null;
  if (b.aviso) return <p className="muted small">{b.aviso}</p>;
  const table = (rows) => (
    <table className="data small">
      <thead><tr><th className="l">{t('win.bias.name')}</th><th>{t('win.matches')}</th><th>{t('win.bias.win')}</th><th>{t('win.bias.w10')}</th>
        <th title={t('win.bias.biasHelp')}>{t('win.bias.bias')}</th><th title={t('win.bias.beyondHelp')}>{t('win.bias.beyond')}</th></tr></thead>
      <tbody>{rows.slice(0, 12).map((x) => (
        <tr key={x.nome}><td className="l">{x.nome}</td><td>{x.partidas}</td><td>{pct(x.vitoria)}</td><td>{pct(x.w10_medio)}</td>
          <td className={x.vies > 0.03 ? 'bad' : ''}>{ppv(x.vies)}</td>
          <td>{ppv(x.vitoria_alem_do_w10)}</td></tr>
      ))}</tbody>
    </table>
  );
  return (
    <>
      <h5>{t('win.bias.title')} <small className="muted">{t('win.bias.help', { w: pct(b.w10_geral), v: pct(b.vitoria_geral), n: b.minimo })}</small></h5>
      {b.itens?.length > 0 && table(b.itens)}
      {b.campeoes?.length > 0 && <><h5>{t('win.bias.champions')}</h5>{table(b.campeoes)}</>}
    </>
  );
}

/** Where a match was out of the user's normal (the user's own numbers, |z| of 1.5 or more), from the last training. */
export function OutOfNormal({ id }) {
  const [rows, setRows] = useState(null);
  useEffect(() => {
    loadWinFactors().then((d) => setRows(d?.ultimo?.fora_do_normal?.[String(id)] ?? [])).catch(() => setRows([]));
  }, [id]);
  if (!rows?.length) return null;
  return (
    <p className="small win-out">
      <b>{t('win.outOfNormal')}</b>{' '}
      {rows.map((x) => `${x.nome}: ${num(x.valor)} (${t('win.yourMean')} ${num(x.media)}, ${x.z > 0 ? '+' : ''}${x.z} dp)`).join(' · ')}
    </p>
  );
}
