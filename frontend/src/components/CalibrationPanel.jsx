import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';
import RouteLink from './RouteLink.jsx';

const pct = (v) => (v == null ? '—' : `${Math.round(100 * v)}%`);
const pts = (v) => (v == null ? '—' : `${v > 0 ? '+' : ''}${Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}`);
const one = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 }));
const MEASURES = ['dano', 'sofrido', 'cura'];
const SETS = ['ajuste', 'teste', 'todas'];
/** Rodada 31, part 0: each set's matches, by account (the held ones marked). */
const setLabel = (x, info) => {
  if (!info) return t(`calib.set.${x}`);
  const acc = Object.entries(info.contas ?? {}).map(([k, n]) => `${k} ${n}`).join(', ');
  return `${t(`calib.set.${x}`)} · ${info.partidas}${acc ? ` (${acc})` : ''}${info.guardado ? ` · ${t('calib.held')}` : ''}`;
};
const BASELINES = ['classe', 'ouro', 'exp', 'regressao'];
const rho = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }));
const ic = (v) => (v == null ? '' : `[${rho(v[0])} a ${rho(v[1])}]`);

const TYPES = ['fisico', 'magico', 'verdadeiro'];
const split = (m) => TYPES.map((k) => one(m?.[k])).join(' / ');

/**
 * Rodada 25, part 3: each champion's split of its damage by type, the Arena's against the tooltip's (the worst
 * first), and who hit whom (only recorded: the Spearman over each player's share on each enemy).
 */
function DamageTypes({ r }) {
  const d = r.tipos_de_dano;
  if (!d) return null;
  const w = r.quem_bate_em_quem;
  return (
    <details className="small">
      <summary>{t('calib.types', { d: one(d.distancia_media), n: d.campeoes })}</summary>
      <p className="muted small">{t('calib.typesHelp')}</p>
      <table className="data small calib-table">
        <thead><tr><th className="l">{t('calib.champion')}</th><th>{t('calib.times')}</th><th>{t('calib.distance')}</th>
          <th>{t('calib.typesSim')}</th><th>{t('calib.typesReal')}</th></tr></thead>
        <tbody>{(d.piores ?? []).map((x) => (
          <tr key={x.campeao}><td className="l">{x.campeao}</td><td>{x.vezes}</td><td>{one(x.distancia)}</td>
            <td>{split(x.simulado)}</td><td>{split(x.real)}</td></tr>
        ))}</tbody>
      </table>
      {w && <p className="muted small">{t('calib.whoHits', { rho: rho(w.spearman), n: w.pares })}</p>}
    </details>
  );
}

/**
 * Rodada 25, part 0: the ruler. The simulated Spearman with its bootstrap interval, the best of the baselines that
 * need no simulator (the class's mean share, the gold and experience shares, their regression), the difference and the
 * simulator against itself (the noise), per measure, and what the simulator adds to that regression; inside the team is the order the item swaps read.
 */
function Ruler({ r }) {
  if (!r.regua) return null;
  const crit = r.criterio_novo;
  return (
    <>
      <table className="data small calib-table">
        <thead><tr>
          <th className="l">{t('calib.measure')}</th>
          <th title={t('calib.simHelp')}>{t('calib.sim')}</th>
          <th title={t('calib.insideHelp')}>{t('calib.inside')}</th>
          <th className="l" title={t('calib.baseHelp')}>{t('calib.base')}</th>
          <th title={t('calib.diffHelp')}>{t('calib.diff')}</th>
          <th title={t('calib.addsHelp')}>{t('calib.adds')}</th>
          <th title={t('calib.noiseHelp')}>{t('calib.noise')}</th>
        </tr></thead>
        <tbody>{MEASURES.map((m) => {
          const x = r.regua[m];
          if (!x) return null;
          const best = x.melhor_linha;
          return (
            <tr key={m}>
              <td className="l">{t(`calib.m.${m}`)}</td>
              <td>{rho(x.simulado?.spearman)} <span className="muted">{ic(x.simulado?.ic)}</span></td>
              <td>{rho(x.simulado?.dentro_do_time)}</td>
              <td className="l" title={BASELINES.map((b) => `${t(`calib.b.${b}`)}: ${rho(x[b]?.spearman)} ${ic(x[b]?.ic)}`).join('\n')}>
                {best ? <>{t(`calib.b.${best}`)} {rho(x[best]?.spearman)} <span className="muted">{ic(x[best]?.ic)}</span></> : '—'}
              </td>
              <td className={x.diferenca_ic?.[0] > 0 ? 'good' : x.diferenca_ic?.[1] < 0 ? 'bad' : ''}>{ic(x.diferenca_ic) || '—'}</td>
              <td className={x.soma_ic?.[0] > 0 ? 'good' : ''} title={x.combinada ? `${t('calib.b.regressao')} ${rho(x.regressao?.spearman)} → ${rho(x.combinada.spearman)}` : undefined}>{ic(x.soma_ic) || '—'}</td>
              <td>{rho(x.ruido)}</td>
            </tr>
          );
        })}</tbody>
      </table>
      {crit && (
        <p className={`small ${crit.acompanha ? 'good' : 'notice'}`}>
          {t('calib.newCrit')}{' '}
          {crit.acompanha ? t('calib.newYes')
            : [!crit.spearman_minimo && t('calib.newLow'), !crit.acima_da_linha_de_base && t('calib.newBelow', { b: crit.melhor_linha ? t(`calib.b.${crit.melhor_linha}`) : '—' }),
              !crit.partidas_suficientes && t('calib.newFew')].filter(Boolean).join(' · ')}
        </p>
      )}
    </>
  );
}

/**
 * Rodada 25, part 6: the verdict of the last run on the test set: whether the simulation follows the real matches (the
 * new criterion), and if not, where it still errs (measure, the baseline it does not beat, the class most off).
 */
function Verdict({ v }) {
  if (!v) return <p className="muted small">{t('calib.noVerdict')}</p>;
  const when = String(v.criado_em).slice(0, 16).replace('T', ' ');
  const set = t(`calib.set.${v.conjunto ?? 'teste'}`);
  const main = v.so_conta_principal;
  return (
    <div className={`small calib-verdict ${v.acompanha ? 'good' : 'notice'}`}>
      <b>{t(v.acompanha ? 'calib.verdictYes' : 'calib.verdictNo', { set, when, n: v.partidas ?? 0, v: v.variante ?? '—' })}</b>
      {v.contas && <span className="muted"> {t('calib.accounts', { list: Object.entries(v.contas).map(([k, n]) => `${k} ${n}`).join(' · ') })}</span>}
      {main && <span className="muted"> {t(main.acompanha ? 'calib.mainYes' : 'calib.mainNo', { n: main.partidas })}</span>}
      {!v.acompanha && v.onde_erra?.length > 0 && (
        <ul>{v.onde_erra.map((e) => (
          <li key={e.medida}>{t('calib.errsAt', {
            m: t(`calib.m.${e.medida}`), rho: rho(e.spearman), b: e.linha ? t(`calib.b.${e.linha}`) : '—', base: rho(e.linha_spearman),
            ic: ic(e.diferenca_ic) || '—', c: e.classe ?? '—', bias: e.vies == null ? '—' : pts(e.vies),
          })}</li>
        ))}</ul>
      )}
    </div>
  );
}

/** One player's items, each left out of the same team fight (the user's side's advantage it was worth). */
function Impact({ match, players, me, trusted }) {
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
      {!trusted && <p className="notice small">{t('calib.impactCaution')}</p>}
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
  const [set, setSet] = useState('ajuste');
  const [noise, setNoise] = useState(false);
  const timer = useRef(null);
  const load = () => api.get('/api/partidas-importadas/calibracao').then(setData).catch((e) => setError(e.message));
  useEffect(() => {
    load();
    return () => clearInterval(timer.current);
  }, []);
  const running = job?.state === 'rodando';
  useTask('calibracao-real', running, { label: t('calib.title'), path: '/partidas/relatorios?ver=calibracao' });
  const start = async () => {
    setError(null);
    try {
      const j = await api.post('/api/partidas-importadas/calibracao', { sementes: 3, conjunto: set, ruido: noise });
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
      <p className="muted small">{t('calib.help')}</p>
      <div className="row small">
        <span className="muted">{t('calib.confirmed', { n: data?.confirmadas ?? 0 })}{data?.teste ? ` · ${t('calib.testHeld', { n: data.teste })}` : ''}</span>
        <select value={set} onChange={(e) => setSet(e.target.value)} title={t('calib.setHelp')}>
          {Object.keys(data?.conjuntos ?? {}).length > 0
            ? Object.entries(data.conjuntos).map(([x, info]) => <option key={x} value={x}>{setLabel(x, info)}</option>)
            : SETS.map((x) => <option key={x} value={x}>{t(`calib.set.${x}`)}</option>)}
        </select>
        <label title={t('calib.noiseRunHelp')}><input type="checkbox" checked={noise} onChange={(e) => setNoise(e.target.checked)} /> {t('calib.noiseRun')}</label>
        <button disabled={running || !data?.confirmadas} onClick={start}>{running ? t('calib.fighting') : t('calib.run')}</button>
      </div>
      {error && <div className="error">{error}</div>}
      {job && (job.state !== 'pronto' || running) && <pre className="end-log small">{job.log.join('\n')}{job.error ? `\n${job.error}` : ''}</pre>}
      {!r && <p className="muted small">{t('calib.none')}</p>}
      {r && (
        <>
          <p className="small">
            {t('calib.summary', { n: r.partidas, when: String(r.criado_em).slice(0, 16).replace('T', ' '), s: r.sementes })}{' '}
            {r.conjunto && <b>{t(`calib.set.${r.conjunto}`)}.</b>}{' '}
            {r.partidas > 0 && t('calib.winner', { hit: pct(r.vencedor_acerto), base: pct(r.vencedor_base) })}
          </p>
          {(data?.vereditos?.length ?? 0) > 0 ? data.vereditos.map((v) => <Verdict key={v.conjunto} v={v} />) : <Verdict v={data?.veredito} />}
          <p className={`small ${r.acompanha ? 'good' : 'notice'}`}>{t(r.acompanha ? 'calib.follows' : 'calib.notYet')}</p>
          <p className="muted small">{t('calib.caveat')}</p>
          {r.medida_cura && <p className="muted small">{t(r.medida_cura === 'dada' ? 'calib.careGiven' : 'calib.careReceived')}</p>}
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
          <Ruler r={r} />
          <DamageTypes r={r} />
          {r.itens_desconhecidos?.length > 0 && <p className="muted small">{t('calib.unknown', { list: r.itens_desconhecidos.join(', ') })}</p>}
          {r.fora?.length > 0 && (
            <details className="small">
              <summary>{t('calib.left', { n: r.fora.length })}</summary>
              <ul>{r.fora.map((f) => (
                <li key={f.id}>{String(f.data_hora).replace('T', ' ')}: {f.motivo}{' '}
                  <RouteLink to={`/partidas/${f.id}`} back={t('back.calibration')}>{t('back.openMatch')}</RouteLink>
                </li>
              ))}</ul>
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
                    <span className={f.acertou ? 'good' : 'bad'}>{f.acertou ? '✓' : '✗'}</span>{' '}
                    <RouteLink to={`/partidas/${f.id}`} back={t('back.calibration')}>{t('back.openMatch')}</RouteLink>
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
                        <Impact match={f.id} players={f.jogadores} me={f.meu} trusted={!!data?.veredito?.acompanha} />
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
