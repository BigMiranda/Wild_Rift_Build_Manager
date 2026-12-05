import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';

const pct = (v) => (v == null ? '—' : `${Math.round(100 * v)}%`);
const pts = (v) => (v == null ? '—' : `${v > 0 ? '+' : ''}${Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}`);
const one = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 }));
const MEASURES = ['dano', 'sofrido', 'cura'];

/** One player's items, each left out of the same team fight (the user's side's advantage it was worth). */
function Impact({ match, players, me }) {
  const [who, setWho] = useState(me ?? players[0]?.jogador);
  const [data, setData] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const run = async () => {
    setBusy(true);
    setError(null);
    try {
      setData(await api.post('/api/partidas-importadas/calibracao/impacto', { partida: match, jogador: who }));
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="calib-impact">
      <div className="row small">
        <select value={who} onChange={(e) => { setWho(e.target.value); setData(null); }}>
          {players.map((p) => <option key={p.jogador} value={p.jogador}>{p.jogador} · {p.campeao}{p.jogador === me ? ` (${t('calib.you')})` : ''}</option>)}
        </select>
        <button disabled={busy} onClick={run}>{busy ? t('calib.fighting') : t('calib.impact')}</button>
      </div>
      {error && <div className="error">{error}</div>}
      {data && (
        <table className="data small">
          <thead><tr><th className="l">{t('calib.item')}</th><th title={t('calib.advHelp')}>{t('calib.adv')}</th><th title={t('calib.deltaHelp')}>{t('calib.dealt')}</th><th title={t('calib.deltaHelp')}>{t('calib.taken')}</th></tr></thead>
          <tbody>{data.itens.map((x) => (
            <tr key={x.item}><td className="l">{x.item}</td><td className={x.vantagem > 0 ? 'good' : x.vantagem < 0 ? 'bad' : ''}>{pts(100 * x.vantagem)}</td>
              <td>{pts(x.dano)}</td><td>{pts(x.sofrido)}</td></tr>
          ))}</tbody>
        </table>
      )}
    </div>
  );
}

/**
 * Rodada 24, part 3: the simulation against the real matches. Every confirmed match is fought as a five against five
 * team fight with the items, runes and spells read; each player's share of its team (damage dealt, taken, healing)
 * is set against the Dados screen's, and the fight's winner against the match's. Only when the shares follow does the
 * swap of one item at a time mean something.
 */
export default function CalibrationPanel() {
  const [data, setData] = useState(null);
  const [job, setJob] = useState(null);
  const [error, setError] = useState(null);
  const [open, setOpen] = useState(null);
  const timer = useRef(null);
  const load = () => api.get('/api/partidas-importadas/calibracao').then(setData).catch((e) => setError(e.message));
  useEffect(() => {
    load();
    return () => clearInterval(timer.current);
  }, []);
  const running = job?.state === 'rodando';
  useTask('calibracao-real', running, { label: t('calib.title'), path: '#/simulacoes/draft' });
  const start = async () => {
    setError(null);
    try {
      const j = await api.post('/api/partidas-importadas/calibracao', { sementes: 3 });
      setJob(j);
      clearInterval(timer.current);
      timer.current = setInterval(async () => {
        const now = await api.get(`/api/partidas-importadas/calibracao/tarefa/${j.id}`);
        setJob(now);
        if (now.state !== 'rodando') {
          clearInterval(timer.current);
          load();
        }
      }, 2000);
    } catch (e) {
      setError(e.message);
    }
  };
  const r = data?.ultimo;
  return (
    <div className="calibration">
      <h4>{t('calib.title')} <small className="muted">{t('calib.help')}</small></h4>
      <div className="row small">
        <span className="muted">{t('calib.confirmed', { n: data?.confirmadas ?? 0 })}</span>
        <button disabled={running || !data?.confirmadas} onClick={start}>{running ? t('calib.fighting') : t('calib.run')}</button>
      </div>
      {error && <div className="error">{error}</div>}
      {job && (job.state !== 'pronto' || running) && <pre className="end-log small">{job.log.join('\n')}{job.error ? `\n${job.error}` : ''}</pre>}
      {!r && <p className="muted small">{t('calib.none')}</p>}
      {r && (
        <>
          <p className="small">
            {t('calib.summary', { n: r.partidas, when: String(r.criado_em).slice(0, 16).replace('T', ' '), s: r.sementes })}{' '}
            {r.partidas > 0 && t('calib.winner', { hit: pct(r.vencedor_acerto), base: pct(r.vencedor_base) })}
          </p>
          <p className={`small ${r.acompanha ? 'good' : 'notice'}`}>{t(r.acompanha ? 'calib.follows' : 'calib.notYet')}</p>
          <p className="muted small">{t('calib.caveat')}</p>
          <table className="data small calib-table">
            <thead><tr><th className="l">{t('calib.measure')}</th><th>{t('calib.pairs')}</th><th title={t('calib.rhoHelp')}>Spearman</th>
              <th title={t('calib.errHelp')}>{t('calib.err')}</th><th className="l" title={t('calib.biasHelp')}>{t('calib.byClass')}</th></tr></thead>
            <tbody>{MEASURES.map((m) => {
              const x = r.parcelas?.[m] ?? {};
              return (
                <tr key={m}>
                  <td className="l">{t(`calib.m.${m}`)}</td><td>{x.pares ?? 0}</td>
                  <td>{x.spearman == null ? '—' : x.spearman.toLocaleString('pt-BR')}</td><td>{one(x.erro_medio)}</td>
                  <td className="l muted calib-classes">{Object.entries(x.vies_por_classe ?? {}).map(([c, v]) => `${c} ${pts(v.vies)} (${v.jogadores})`).join(' · ') || '—'}</td>
                </tr>
              );
            })}</tbody>
          </table>
          {r.itens_desconhecidos?.length > 0 && <p className="muted small">{t('calib.unknown', { list: r.itens_desconhecidos.join(', ') })}</p>}
          {r.fora?.length > 0 && (
            <details className="small">
              <summary>{t('calib.left', { n: r.fora.length })}</summary>
              <ul>{r.fora.map((f) => <li key={f.id}>{String(f.data_hora).replace('T', ' ')}: {f.motivo}</li>)}</ul>
            </details>
          )}
          {r.lutas?.length > 0 && (
            <details className="small">
              <summary>{t('calib.fights', { n: r.lutas.length })}</summary>
              <ul className="calib-fights">
                {r.lutas.map((f) => (
                  <li key={f.id}>
                    <button className="link" onClick={() => setOpen(open === f.id ? null : f.id)}>
                      {String(f.data_hora).replace('T', ' ')}</button>{' '}
                    {t(f.venceu ? 'end.win' : 'end.loss')} · {t('calib.fightGave', { adv: pts(100 * f.vantagem) })}{' '}
                    <span className={f.acertou ? 'good' : 'bad'}>{f.acertou ? '✓' : '✗'}</span>
                    {open === f.id && (
                      <>
                        <table className="data small calib-players">
                          <thead><tr><th className="l">{t('calib.player')}</th>{MEASURES.map((m) => <th key={m} title={t('calib.shareHelp')}>{t(`calib.m.${m}`)}</th>)}<th>{t('calib.alive')}</th></tr></thead>
                          <tbody>{f.jogadores.map((p) => (
                            <tr key={p.jogador} className={p.jogador === f.meu ? 'calib-me' : ''}>
                              <td className="l">{p.jogador} · {p.campeao} <span className="muted">{p.classe ?? ''}</span></td>
                              {MEASURES.map((m) => <td key={m}>{one(p.parcelas[m].previsto)} <span className="muted">/ {one(p.parcelas[m].real)}</span></td>)}
                              <td>{pct(p.vivo)}</td>
                            </tr>
                          ))}</tbody>
                        </table>
                        {f.fora_da_luta && <p className="notice small">{t('calib.absent', { list: f.fora_da_luta.join(', ') })}</p>}
                        <Impact match={f.id} players={f.jogadores} me={f.meu} />
                      </>
                    )}
                  </li>
                ))}
              </ul>
            </details>
          )}
        </>
      )}
    </div>
  );
}
