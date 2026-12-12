import { useEffect, useMemo, useState } from 'react';
import { CartesianGrid, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { navigate } from '../router.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import RealMatchEditor, { KEYS, MatchForm, loadCatalogs, when } from '../components/RealMatchEditor.jsx';
import { LAST_MATCH, lastMatch } from './RealMatches.jsx';
import { MatchPaths } from '../components/PathEditor.jsx';
import OpenIn from '../components/OpenIn.jsx';
import ProposalsPanel from '../components/ProposalsPanel.jsx';
import WhatIfPanel from '../components/WhatIfPanel.jsx';

/** The views of the Dados screen, in the game's order (the medidas' keys that are not a view are left out). */
const VIEWS = ['geral', 'equipe', 'dano_causado', 'dano_sofrido', 'ouro', 'visao', 'exp'];
const NOT_VIEWS = new Set(['dicas', 'equipamento']);
const DAMAGE_TYPES = ['fisico', 'magico', 'verdadeiro'];
export const TABS = ['placar', 'graficos', 'dano', 'equipamento', 'anotacoes', 'analises', 'propostas', 'simular'];

const num = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 }));
const short = (v) => (v == null ? '—' : Math.abs(v) >= 1000 ? `${(v / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}k` : num(v));

/** Each view's columns, as the matches stored them (the union over the ten players, in their order). */
function columnsOf(players) {
  const out = [];
  const views = [...VIEWS, ...new Set(players.flatMap((p) => Object.keys(p.medidas ?? {})).filter((v) => !VIEWS.includes(v) && !NOT_VIEWS.has(v)))];
  for (const v of views) {
    const cols = [];
    for (const p of players) {
      for (const c of Object.keys(p.medidas?.[v] ?? {})) if (!cols.includes(c)) cols.push(c);
    }
    if (cols.length) out.push({ view: v, cols });
  }
  return out;
}

/** Placar: the ten with every column of every view, value and %, ordered by any column; mine and my lane opponent marked. */
function Scoreboard({ m, onPlayer }) {
  const players = m.jogadores ?? [];
  const groups = useMemo(() => columnsOf(players), [m]);
  const [order, setOrder] = useState(null);   // {view, col, desc}
  const value = (p, o) => p.medidas?.[o.view]?.[o.col]?.valor;
  const rows = order
    ? [...players].sort((a, b) => ((value(b, order) ?? -Infinity) - (value(a, order) ?? -Infinity)) * (order.desc ? 1 : -1))
    : players;
  const opp = m.adversario_rota?.jogador;
  return (
    <div className="rm-scroll">
      <table className="data rm-score">
        <thead>
          <tr>
            <th className="l" rowSpan={2}>{t('rm.player')}</th>
            {groups.map((g) => <th key={g.view} colSpan={g.cols.length} className="rm-view">{t(`rm.view.${g.view}`)}</th>)}
          </tr>
          <tr>
            {groups.flatMap((g) => g.cols.map((c) => {
              const on = order?.view === g.view && order?.col === c;
              return (
                <th key={`${g.view}|${c}`} className="sortable" title={c}
                  onClick={() => setOrder(on ? (order.desc ? { ...order, desc: false } : null) : { view: g.view, col: c, desc: true })}>
                  {c}{on ? (order.desc ? ' ▾' : ' ▴') : ''}
                </th>
              );
            }))}
          </tr>
        </thead>
        <tbody>
          {rows.map((p) => (
            <tr key={p.jogador} className={`${p.lado === 'a' ? 'rm-ally' : 'rm-enemy'}${p.jogador === m.meu ? ' rm-me' : ''}${p.jogador === opp ? ' rm-opp' : ''}`}>
              <td className="l">
                <button type="button" className="link" onClick={() => onPlayer?.(p.jogador)}>
                  <ChampionAvatar name={p.campeao} size={20} /> {p.campeao ?? '?'}
                </button>
                <span className="muted small"> {p.jogador}{p.jogador === m.meu ? ` · ${t('calib.you')}` : ''}{p.jogador === opp ? ` · ${t('rm.opponent')}` : ''}</span>
              </td>
              {groups.flatMap((g) => g.cols.map((c) => {
                const x = p.medidas?.[g.view]?.[c];
                return <td key={`${g.view}|${c}`}>{x?.valor != null ? short(x.valor) : '—'}{x?.pct != null ? <small className="muted"> {num(x.pct)}%</small> : null}</td>;
              }))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

/** Gráficos: the gold and XP curves (the team's lead), with the minutes of the form's objectives when it has them. */
function Charts({ m }) {
  const g = m.partida?.graficos ?? {};
  const marks = (m.anotacao?.momentos ?? []).filter((x) => x.fase === 'objetivo' && Number.isFinite(Number(x.minuto)));
  const chart = (key) => {
    const pts = g[key]?.pontos ?? [];
    if (pts.length < 2) return <p className="muted small">{t('rm.noChart')}</p>;
    const data = pts.map((v, i) => ({ min: i, v }));
    return (
      <ResponsiveContainer width="100%" height={220}>
        <LineChart data={data} margin={{ top: 8, right: 16, bottom: 0, left: 8 }}>
          <CartesianGrid stroke="var(--grid)" />
          <XAxis dataKey="min" tick={{ fontSize: 11 }} />
          <YAxis tick={{ fontSize: 11 }} tickFormatter={short} />
          <Tooltip formatter={(v) => num(v)} labelFormatter={(l) => t('rm.minute', { n: l })} />
          <ReferenceLine y={0} stroke="var(--muted)" />
          {marks.map((x, i) => <ReferenceLine key={i} x={Number(x.minuto)} stroke="var(--accent)" label={{ value: x.nome ?? '', fontSize: 10 }} />)}
          <Line type="monotone" dataKey="v" stroke={key === 'ouro' ? '#e0b64a' : '#6aa8ff'} dot={false} name={t(`rm.chart.${key}`)} />
        </LineChart>
      </ResponsiveContainer>
    );
  };
  return (
    <div className="rm-charts">
      <p className="muted small">{t('rm.chartsHelp')}</p>
      <h4>{t('rm.chart.ouro')} {g.ouro?.escala_texto ? <small className="muted">({g.ouro.escala_texto})</small> : null}</h4>
      {chart('ouro')}
      <h4>{t('rm.chart.exp')} {g.exp?.escala_texto ? <small className="muted">({g.exp.escala_texto})</small> : null}</h4>
      {chart('exp')}
      {!marks.length && <p className="muted small">{t('rm.noObjectiveMinutes')}</p>}
    </div>
  );
}

/** Dano: each player's damage by type and the matrix of who hit whom, from the tooltips, where they were read. */
function Damage({ m }) {
  const players = m.jogadores ?? [];
  const byKey = Object.fromEntries(players.map((p) => [p.jogador, p]));
  const lines = (p) => p.medidas?.dicas?.geral?.['Dano causado']?.linhas ?? [];
  const types = (p) => {
    const out = { fisico: 0, magico: 0, verdadeiro: 0 };
    for (const l of lines(p)) for (const k of DAMAGE_TYPES) out[k] += Number(l.dano?.[k] ?? 0);
    return out;
  };
  const anyTips = players.some((p) => lines(p).length);
  if (!anyTips) return <p className="muted">{t('rm.noTips')}</p>;
  const matrix = (from, to) => (
    <table className="data rm-matrix">
      <thead><tr><th className="l">{t('rm.hitBy')}</th>{to.map((k) => <th key={k}><ChampionAvatar name={byKey[k]?.campeao} size={18} /></th>)}</tr></thead>
      <tbody>
        {from.map((k) => {
          const row = Object.fromEntries(lines(byKey[k] ?? {}).map((l) => [l.jogador, l.valor]));
          const max = Math.max(1, ...to.map((x) => Number(row[x] ?? 0)));
          return (
            <tr key={k} className={k === m.meu ? 'rm-me' : ''}>
              <td className="l"><ChampionAvatar name={byKey[k]?.campeao} size={18} /> {byKey[k]?.campeao}</td>
              {to.map((x) => (
                <td key={x} style={{ background: row[x] ? `rgba(224, 96, 80, ${(0.55 * Number(row[x])) / max})` : undefined }}>{row[x] != null ? short(row[x]) : '—'}</td>
              ))}
            </tr>
          );
        })}
      </tbody>
    </table>
  );
  const allies = KEYS.slice(0, 5).filter((k) => byKey[k]);
  const enemies = KEYS.slice(5).filter((k) => byKey[k]);
  return (
    <div>
      <h4>{t('rm.byType')}</h4>
      <div className="real-bars rm-types">
        {players.map((p) => {
          const x = types(p);
          const total = DAMAGE_TYPES.reduce((s, k) => s + x[k], 0);
          return (
            <div key={p.jogador} className={`real-bar${p.jogador === m.meu ? ' rm-me' : ''}`} title={DAMAGE_TYPES.map((k) => `${t(`real.sb.dmg.${k}`)}: ${num(x[k])}`).join('\n')}>
              <span className="real-bar-label"><ChampionAvatar name={p.campeao} size={16} /> {p.campeao}</span>
              <span className="real-bar-track">
                {total > 0 ? DAMAGE_TYPES.filter((k) => x[k] > 0).map((k) => <span key={k} className={`dmg-${k}`} style={{ width: `${(100 * x[k]) / total}%` }} />) : null}
              </span>
              <span className="real-bar-value">{total > 0 ? DAMAGE_TYPES.map((k) => `${Math.round((100 * x[k]) / total)}%`).join(' / ') : '—'}</span>
            </div>
          );
        })}
      </div>
      <h4>{t('rm.whoHitWhom')}</h4>
      <p className="muted small">{t('rm.whoHitWhomHelp')}</p>
      <div className="rm-matrices">{matrix(allies, enemies)}{matrix(enemies, allies)}</div>
    </div>
  );
}

/** Análises: where the match is out of the normal, and the calibration's fight against the real shares, per player. */
function Analyses({ m }) {
  const c = m.calibracao ?? {};
  const v = c.veredito;
  const fight = c.luta;
  const out = m.vitoria?.fora_do_normal ?? [];
  return (
    <div className="rm-analyses">
      <h4>{t('win.outOfNormal')}</h4>
      {out.length ? (
        <ul className="small">{out.map((x) => <li key={x.chave ?? x.nome}>{x.nome}: {num(x.valor)} <span className="muted">({t('win.yourMean')} {num(x.media)}, {x.z > 0 ? '+' : ''}{x.z} dp)</span></li>)}</ul>
      ) : <p className="muted small">{m.vitoria?.treinado_em ? t('rm.normal') : t('win.none')}</p>}
      <h4>{t('ap.onMatch')}</h4>
      {(m.aplicacoes ?? []).length === 0 ? <p className="muted small">{t('ap.noneOnMatch')}</p> : (
        <ul className="small">
          {m.aplicacoes.map((a) => {
            const r = a.resultado ?? {};
            const d = r.delta?.[r.criterio];
            return (
              <li key={a.id}>{t(`ap.kind.${r.alvo?.tipo ?? 'build'}`)} <strong>{r.alvo?.nome ?? `#${r.alvo?.id}`}</strong>: {(r.leitura?.itens ?? []).join(', ')}
                {r.leitura?.quando && <span className="muted"> ({r.leitura.quando.length ? `${t('wi.branch')}: ${r.leitura.quando.join('; ')}` : t('wi.core')})</span>}
                {' '}· Δ {t('wi.m.vida')} <strong>{d?.media == null ? '—' : `${d.media > 0 ? '+' : ''}${num(100 * d.media)}%`}</strong>
                <span className="muted"> ({(a.criado_em ?? '').replace('T', ' ').slice(0, 16)})</span>
              </li>
            );
          })}
        </ul>
      )}
      <h4>{t('rm.calibFight')}</h4>
      {v && !v.acompanha && <p className="notice small">{t('rm.notFollowing')}</p>}
      {!fight && <p className="muted small">{c.fora ? t('rm.calibOut', { why: c.fora }) : t('rm.calibNone')}</p>}
      {fight && (
        <>
          <p className="small">{t('rm.calibRun', { when: c.criado_em?.slice(0, 16).replace('T', ' '), set: c.conjunto ?? '—', variant: c.variante ?? 'A' })}{' '}
            {t(fight.acertou ? 'rm.calibHit' : 'rm.calibMiss')}</p>
          <table className="data">
            <thead><tr><th className="l">{t('rm.player')}</th>{['dano', 'sofrido', 'cura'].map((k) => <th key={k} colSpan={2}>{t(`calib.m.${k}`)}</th>)}<th>{t('rm.alive')}</th></tr>
              <tr><th />{['dano', 'sofrido', 'cura'].flatMap((k) => [<th key={`${k}s`}>{t('rm.sim')}</th>, <th key={`${k}r`}>{t('rm.real')}</th>])}<th /></tr></thead>
            <tbody>
              {(fight.jogadores ?? []).map((p) => (
                <tr key={p.jogador} className={p.jogador === m.meu ? 'rm-me' : ''}>
                  <td className="l"><ChampionAvatar name={p.campeao} size={18} /> {p.campeao} <span className="muted small">{p.classe}{p.caminho ? ` · ${t(`rm.path.${p.caminho}`)}` : ''}</span></td>
                  {['dano', 'sofrido', 'cura'].flatMap((k) => [
                    <td key={`${k}s`}>{num(p.parcelas?.[k]?.previsto)}%</td>,
                    <td key={`${k}r`} className="muted">{p.parcelas?.[k]?.real != null ? `${num(p.parcelas[k].real)}%` : '—'}</td>,
                  ])}
                  <td>{p.vivo != null ? `${Math.round(100 * p.vivo)}%` : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="muted small">{t('rm.calibHelp')}</p>
        </>
      )}
    </div>
  );
}

/**
 * Rodada 29, part 1: a real match on its own screen (`#/partidas/12`): the header (result, type, date, patch, length,
 * kills, reading state, the followed match) and the tabs. "Abrir em outra janela" opens the same address alone.
 */
export default function RealMatch({ id: routeId }) {
  const id = routeId ?? lastMatch();
  const [m, setM] = useState(null);
  const [error, setError] = useState(null);
  const [tab, setTab] = useState('placar');
  const [cat, setCat] = useState(null);
  const [version, setVersion] = useState(0);
  // part 4/5: the variants a proposal sends to the "e se" tab
  const [whatIfSeed, setWhatIfSeed] = useState(null);
  useEffect(() => {
    if (!id) return;
    try {
      localStorage.setItem(LAST_MATCH, String(id));
    } catch {
      /* session only */
    }
    setError(null);
    api.get(`/api/partidas-reais/${id}`).then(setM).catch((e) => { setM(null); setError(e.message); });
  }, [id, version]);
  useEffect(() => { loadCatalogs().then(setCat).catch(() => {}); }, []);
  const reload = () => setVersion((v) => v + 1);

  if (!id) {
    return <div className="main"><section className="panel"><p className="muted">{t('rm.pick')}</p>
      <button type="button" onClick={() => navigate('/partidas/lista')}>{t('rm.toList')}</button></section></div>;
  }
  if (error) return <div className="main"><div className="error">{error}</div></div>;
  if (!m || m.partida?.id !== id) return <div className="main"><p className="muted">{t('end.reading')}</p></div>;

  const p = m.partida;
  const kills = (side) => (m.jogadores ?? []).filter((x) => x.lado === side)
    .reduce((s, x) => s + Number(x.medidas?.dano_causado?.['Abates de Campeões']?.valor ?? 0), 0);
  const champs = Object.fromEntries((m.jogadores ?? []).map((x) => [x.jogador, x.campeao ?? '']));
  const popOut = () => window.open(`${window.location.pathname}#/partidas/${id}`, '_blank', 'noopener');
  return (
    <div className="main real-match-screen">
      <section className="panel rm-head">
        <button type="button" className="link" onClick={() => navigate('/partidas/lista')}>← {t('rm.back')}</button>
        <span className={`real-result ${p.resultado ?? 'none'}`}>{p.resultado ? t(`real.sb.${p.resultado}`) : t('real.sb.noResult')}</span>
        <div className="rm-head-info">
          <strong>{when(p.data_hora) ?? p.pasta}</strong>
          <span>{p.tipo ?? '—'}</span>
          <span>{t('real.patch')} {p.patch ?? '—'}</span>
          <span title={m.duracao?.fonte}>{m.duracao?.minutos != null ? t('rm.minutes', { n: m.duracao.minutos }) : '—'}</span>
          <span className="rm-kills">{kills('a')} × {kills('i')}</span>
          <span className={`real-state ${p.estado ?? 'confirmada'}`}>{t(`real.state.${p.estado ?? 'confirmada'}`)}</span>
          {m.acompanhada && (
            <button type="button" className="link" onClick={() => navigate('/simulacoes/draft')} title={t('rm.followedHelp')}>
              {t('rm.followed', { name: m.acompanhada.nome ?? `#${m.acompanhada.id}` })}
            </button>
          )}
        </div>
        <button type="button" onClick={popOut} title={t('rm.popOutHelp')}>{t('rm.popOut')}</button>
        <OpenIn m={m} />
      </section>
      <nav className="rm-tabs">
        {TABS.map((k) => <button key={k} type="button" className={tab === k ? 'active' : ''} onClick={() => setTab(k)}>{t(`rm.tab.${k}`)}</button>)}
      </nav>
      <section className="panel">
        {tab === 'placar' && <Scoreboard m={m} onPlayer={() => setTab('equipamento')} />}
        {tab === 'graficos' && <Charts m={m} />}
        {tab === 'dano' && <Damage m={m} />}
        {tab === 'equipamento' && <><RealMatchEditor id={id} embedded onSaved={reload} /><MatchPaths m={m} cat={cat} onSaved={reload} /></>}
        {tab === 'anotacoes' && <MatchForm id={id} form={m.anotacao} champs={champs} cat={cat} onSaved={reload} open />}
        {tab === 'analises' && <Analyses m={m} />}
        {tab === 'propostas' && <ProposalsPanel m={m} onApply={(v) => { setWhatIfSeed(v); setTab('simular'); }} />}
        {tab === 'simular' && <WhatIfPanel m={m} cat={cat} seed={whatIfSeed} onUsePath={reload} />}
      </section>
    </div>
  );
}
