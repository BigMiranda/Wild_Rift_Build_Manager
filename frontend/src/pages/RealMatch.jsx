import { useEffect, useMemo, useState } from 'react';
import { Bar, BarChart, CartesianGrid, LabelList, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { navigate } from '../router.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import ProfileTags from '../components/ProfileTags.jsx';
import RealMatchEditor, { KEYS, MatchForm, loadCatalogs, when } from '../components/RealMatchEditor.jsx';
import { LAST_MATCH, lastMatch } from './RealMatches.jsx';
import { MatchPaths } from '../components/PathEditor.jsx';
import OpenIn from '../components/OpenIn.jsx';
import ProposalsPanel from '../components/ProposalsPanel.jsx';
import WhatIfPanel from '../components/WhatIfPanel.jsx';
import GuideReadings from '../components/GuideReadings.jsx';
import { GameBoard, GameItems, GameRunes, GameStats, ItemDetail, useBoard } from '../components/MatchBoard.jsx';
import ReadingFix from '../components/ReadingFix.jsx';
import { numberCases } from '../readingCheck.js';

/** The views of the Dados screen, in the game's order (the medidas' keys that are not a view are left out). */
const DAMAGE_TYPES = ['fisico', 'magico', 'verdadeiro'];
const DAMAGE_COLORS = { fisico: '#f08c3c', magico: '#a07af0', verdadeiro: '#e6e9ee' };
const PRE_TIP = 'Dano pré-mitigação sofrido';

/**
 * The potential damage of each player: what it aimed at the enemy champions before their armor, resistances and
 * reductions, read from each victim's "Dano pré-mitigação sofrido" tooltip (who hit it, by type), next to what got
 * through (its "Dano causado" tooltip), both by type. Victims whose tooltip was not read count as nothing.
 */
export function potentialDamage(players) {
  const out = Object.fromEntries(players.map((p) => [p.jogador, { fisico: 0, magico: 0, verdadeiro: 0, total: 0, to: {}, real: 0, dealt: { fisico: 0, magico: 0, verdadeiro: 0 } }]));
  let read = 0;
  for (const v of players) {
    const lines = v.medidas?.dicas?.dano_sofrido?.[PRE_TIP]?.linhas ?? [];
    if (lines.length) read += 1;
    for (const l of lines) {
      const a = out[l.jogador];
      if (!a) continue;
      for (const k of DAMAGE_TYPES) a[k] += Number(l.dano?.[k] ?? 0);
      a.total += Number(l.valor ?? 0);
      a.to[v.jogador] = Number(l.valor ?? 0);
    }
  }
  for (const p of players) {
    for (const l of p.medidas?.dicas?.geral?.['Dano causado']?.linhas ?? []) {
      const a = out[p.jogador];
      a.real += Number(l.valor ?? 0);
      // a line without its split (bar not measured) counts as its whole value of no type: kept apart below
      if (l.dano) for (const k of DAMAGE_TYPES) a.dealt[k] += Number(l.dano[k] ?? 0);
    }
  }
  return { by: out, read };
}

/** Under each bar of a pair, which one it is (the bars' colors are the damage types, so the name tells them apart). */
const pairLabel = (long, brief) => function PairLabel({ x, y, width, height }) {
  if (x == null || width == null) return null;
  return (
    <text x={x + width / 2} y={y + (height ?? 0) + 12} textAnchor="middle" fontSize={10} fill="var(--muted, #9aa)">
      {width >= 46 ? long : brief}
    </text>
  );
};

/** The champion's name under its pair of bars, below the bars' own names. */
function ChampionTick({ x, y, payload }) {
  return (
    <text x={x} y={y + 18} textAnchor="end" fontSize={11} fill="var(--muted, #9aa)" transform={`rotate(-30, ${x}, ${y + 18})`}>
      {payload.value}
    </text>
  );
}

/**
 * Dano potencial: each player's pair of stacked bars, before mitigation and after (what got through), both split by
 * damage type in the same colors; the name under each bar says which one it is.
 */
function PotentialChart({ m, players }) {
  const { by, read } = potentialDamage(players);
  if (!read) return <p className="muted small">{t('rm.noPotential')}</p>;
  const data = players.map((p) => {
    const x = by[p.jogador];
    return {
      name: p.campeao ?? p.jogador,
      key: p.jogador,
      fisico: x.fisico,
      magico: x.magico,
      verdadeiro: x.verdadeiro,
      ...Object.fromEntries(DAMAGE_TYPES.map((k) => [`c_${k}`, x.dealt[k]])),
      // what got through but was read with no split by type
      c_sem: Math.max(0, x.real - DAMAGE_TYPES.reduce((s, k) => s + x.dealt[k], 0)),
      real: x.real,
      passou: x.total > 0 && x.real > 0 ? x.real / x.total : null,
    };
  });
  const tip = ({ active, payload }) => {
    if (!active || !payload?.length) return null;
    const d = payload[0].payload;
    const total = DAMAGE_TYPES.reduce((s, k) => s + d[k], 0);
    return (
      <div className="chart-tip small">
        <strong>{d.name}{d.key === m.meu ? ` (${m.partida?.colega ? m.partida.conta : t('rm.open.me')})` : ''}</strong>
        <div>{t('rm.potential.total')}: {num(total)}</div>
        {DAMAGE_TYPES.map((k) => <div key={k}>· {t(`real.sb.dmg.${k}`)}: {num(d[k])}</div>)}
        <div>{t('rm.potential.real')}: {num(d.real)}</div>
        {DAMAGE_TYPES.map((k) => <div key={k}>· {t(`real.sb.dmg.${k}`)}: {num(d[`c_${k}`])}</div>)}
        <div>{t('rm.potential.through')}: {d.passou == null ? '—' : `${Math.round(100 * d.passou)}%`}</div>
      </div>
    );
  };
  return (
    <>
      <p className="muted small">{t('rm.potentialHelp', { n: read, total: players.length })}</p>
      <ResponsiveContainer width="100%" height={280}>
        <BarChart data={data} margin={{ top: 8, right: 16, bottom: 44, left: 8 }}>
          <CartesianGrid stroke="var(--grid)" vertical={false} />
          <XAxis dataKey="name" tick={ChampionTick} interval={0} height={56} />
          <YAxis tick={{ fontSize: 11 }} tickFormatter={short} />
          <Tooltip content={tip} cursor={{ fill: "rgba(255, 255, 255, 0.06)" }} />
          <Legend verticalAlign="top" height={24} wrapperStyle={{ fontSize: 12 }}
            payload={DAMAGE_TYPES.map((k) => ({ value: t(`real.sb.dmg.${k}`), type: 'square', id: k, color: DAMAGE_COLORS[k] }))} />
          {DAMAGE_TYPES.map((k, i) => (
            <Bar key={k} dataKey={k} stackId="pot" fill={DAMAGE_COLORS[k]} name={`${t('rm.potential.short')} · ${t(`real.sb.dmg.${k}`)}`}>
              {i === 0 && <LabelList content={pairLabel(t('rm.potential.bar'), t('rm.potential.barShort'))} />}
            </Bar>
          ))}
          {DAMAGE_TYPES.map((k, i) => (
            <Bar key={`c_${k}`} dataKey={`c_${k}`} stackId="real" fill={DAMAGE_COLORS[k]} name={`${t('rm.potential.dealt')} · ${t(`real.sb.dmg.${k}`)}`}>
              {i === 0 && <LabelList content={pairLabel(t('rm.potential.dealt'), t('rm.potential.dealtShort'))} />}
            </Bar>
          ))}
          <Bar dataKey="c_sem" stackId="real" fill="#5aa0e6" name={t('rm.potential.real')} />
        </BarChart>
      </ResponsiveContainer>
    </>
  );
}

// placar / dados / itens copy the game's end screens; equipamento is where the reading is corrected
export const TABS = ['placar', 'dados', 'itens', 'runas', 'graficos', 'dano', 'analises', 'propostas', 'guias', 'simular', 'anotacoes', 'equipamento'];

const num = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 }));
const short = (v) => (v == null ? '—' : Math.abs(v) >= 1000 ? `${(v / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}k` : num(v));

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
  const [source, setSource] = useState('real');
  const anyTips = players.some((p) => lines(p).length);
  if (!anyTips) return <p className="muted">{t('rm.noTips')}</p>;
  const pot = potentialDamage(players).by;
  // who hit whom: after mitigation (the attacker's dealt tooltip) or before (the victim's pre-mitigation tooltip)
  const rowOf = (k) => (source === 'pre' ? pot[k]?.to ?? {} : Object.fromEntries(lines(byKey[k] ?? {}).map((l) => [l.jogador, l.valor])));
  const matrix = (from, to) => (
    <table className="data rm-matrix">
      <thead><tr><th className="l">{t('rm.hitBy')}</th>{to.map((k) => <th key={k}><ChampionAvatar name={byKey[k]?.campeao} size={18} /></th>)}</tr></thead>
      <tbody>
        {from.map((k) => {
          const row = rowOf(k);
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
      <h4>{t('rm.potential')}</h4>
      <PotentialChart m={m} players={players} />
      <h4>{t('rm.whoHitWhom')}</h4>
      <div className="row small">
        <label><input type="radio" checked={source === 'real'} onChange={() => setSource('real')} /> {t('rm.matrix.real')}</label>
        <label><input type="radio" checked={source === 'pre'} onChange={() => setSource('pre')} /> {t('rm.matrix.pre')}</label>
      </div>
      <p className="muted small">{t(source === 'pre' ? 'rm.whoHitWhomPreHelp' : 'rm.whoHitWhomHelp')}</p>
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
                  <td className="l"><ChampionAvatar name={p.campeao} size={18} /> {p.campeao} <span className="muted small">{p.classe}{p.caminho ? ` · ${t(`rm.path.${p.caminho}`)}` : ''}</span> <ProfileTags champion={p.campeao} compact /></td>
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
/** The numbers of the match that look misread (an impossible K / D / A, an empty Dados cell), a click from their fix. */
function NumberCases({ m, cat, onFix }) {
  const { players } = useBoard(m, cat);
  const cases = numberCases(players);
  const reported = (m.anotacao?.denuncias ?? []).length;
  if (!cases.length && !reported) return null;
  return (
    <div className="gm-number-cases">
      {cases.length > 0 && <strong>{t('fix.cases', { n: cases.length })}</strong>}
      {cases.map((c, i) => (
        <button key={i} type="button" className="link" onClick={() => onFix(c)}>
          {players[c.k]?.champ ?? c.k}: {c.tipo === 'kda' ? t(`fix.case.kda.${c.reason}`) : t('fix.case.celula', { col: c.coluna, view: t(`rm.view.${c.visao}`) })}
        </button>
      ))}
      {reported > 0 && <small className="muted">{t('fix.reported', { n: reported })}</small>}
    </div>
  );
}

export default function RealMatch({ id: routeId }) {
  const id = routeId ?? lastMatch();
  const [m, setM] = useState(null);
  const [error, setError] = useState(null);
  const [tab, setTab] = useState('placar');
  const [cat, setCat] = useState(null);
  const [version, setVersion] = useState(0);
  // part 4/5: the variants a proposal sends to the "e se" tab
  const [whatIfSeed, setWhatIfSeed] = useState(null);
  // the item whose detail is open: {k, name}
  const [item, setItem] = useState(null);
  // the misreading being corrected / reported (ReadingFix): {k, tipo, ...}
  const [fix, setFix] = useState(null);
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
          {p.colega ? <span className="tag" title={t('col.tagHelp')}>{t('col.matchOf', { name: p.conta })}</span> : null}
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
        {['placar', 'dados', 'itens', 'runas'].includes(tab) && <NumberCases m={m} cat={cat} onFix={setFix} />}
        {tab === 'placar' && <GameBoard m={m} cat={cat} onItem={(k, name) => setItem({ k, name })} onPlayer={() => setTab('itens')} onFix={setFix} />}
        {tab === 'dados' && <GameStats m={m} cat={cat} onFix={setFix} />}
        {tab === 'itens' && <GameItems m={m} cat={cat} onItem={(k, name) => setItem({ k, name })} onFix={setFix} />}
        {tab === 'runas' && <GameRunes m={m} cat={cat} onFix={setFix} />}
        {tab === 'graficos' && <Charts m={m} />}
        {tab === 'dano' && <Damage m={m} />}
        {tab === 'equipamento' && <><RealMatchEditor id={id} embedded onSaved={reload} /><MatchPaths m={m} cat={cat} onSaved={reload} /></>}
        {tab === 'anotacoes' && <MatchForm id={id} form={m.anotacao} champs={champs} cat={cat} onSaved={reload} open />}
        {tab === 'analises' && <Analyses m={m} />}
        {tab === 'propostas' && <ProposalsPanel m={m} onApply={(v) => { setWhatIfSeed(v); setTab('simular'); }} />}
        {tab === 'guias' && <GuideReadings m={m} onApply={(v) => { setWhatIfSeed(v); setTab('simular'); }} />}
        {tab === 'simular' && <WhatIfPanel m={m} cat={cat} seed={whatIfSeed} onUsePath={reload} />}
      </section>
      {item && <ItemDetail m={m} k={item.k} name={item.name} cat={cat} onClose={() => setItem(null)} />}
      {fix && <ReadingFix m={m} spot={fix} champ={champs[fix.k]} onClose={() => setFix(null)} onSaved={() => { setFix(null); reload(); }} />}
    </div>
  );
}
