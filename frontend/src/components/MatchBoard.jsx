import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { statLabel, t } from '../i18n.js';
import { statValue } from '../format.js';
import { describeStats } from '../shopModel.js';
import { findRune, findSpell, runeIcon, spellIcon } from '../runes.js';
import { KEYS, itemSlots, kdaOf } from '../readingCheck.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import ItemIcon from './ItemIcon.jsx';
import RichText from './RichText.jsx';
import { StatIcon, statColor } from './StatIcon.jsx';

/**
 * The real match as the game shows it at its end (the scoreboard, the Dados screen with its seven views, the ITEM
 * screen), from what the reader read, plus what the app adds: each item's detail with its stats and what it did in
 * that match (EST, from the real damage taken and dealt), and the team fight without it. The screenshots this copies
 * are the collector's (01-placar, 10-dados-*, 30-item-*).
 */

export const VIEWS = ['geral', 'equipe', 'dano_causado', 'dano_sofrido', 'ouro', 'visao', 'exp'];
// the game's bar colors, column by column
const BAR_COLORS = ['#c8414b', '#3f7fd6', '#4f6a78', '#8a8360', '#9fb0bd'];
// the Dados cells the calibration's team fight also gives, as team shares (RealCalibrationService: dano / sofrido / cura)
const SIM_PART = { 'Dano causado': 'dano', Dano: 'dano', 'Total de dano sofrido': 'sofrido', 'Total de cura e Escudo': 'cura' };
const n0 = (v) => (v == null ? '—' : Math.round(Number(v)).toLocaleString('pt-BR'));
const dec = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 }));

/** The ten players of the match screen's payload, by key, with what the game shows of each. */
export function useBoard(m, cat) {
  return useMemo(() => {
    const players = Object.fromEntries((m?.jogadores ?? []).map((p) => [p.jogador, p]));
    const kills = (side) => KEYS.filter((k) => k[0] === side)
      .reduce((s, k) => s + Number(players[k]?.medidas?.dano_causado?.['Abates de Campeões']?.valor ?? 0), 0);
    const team = { a: kills('a'), i: kills('i') };
    const out = {};
    for (const k of KEYS) {
      const p = players[k];
      if (!p) continue;
      const eq = m.equipamento?.[k] ?? {};
      const x = p.medidas ?? {};
      out[k] = {
        k,
        champ: p.campeao,
        x,
        kda: kdaOf(x, team[k[0]]),
        gold: x.geral?.['Total de ouro']?.valor ?? x.ouro?.['Total de ouro']?.valor,
        items: itemSlots(eq.itens ?? [], (n) => n, cat?.boots),
        runes: eq.runas ?? [],
        spells: eq.feiticos ?? [],
        portrait: m.retratos?.[k],
      };
    }
    return { players: out, kills: team };
  }, [m, cat]);
}

function Portrait({ p, size = 56 }) {
  return p.portrait ? <img className="gm-portrait" src={p.portrait} alt="" width={size} height={size} /> : <span className="gm-portrait"><ChampionAvatar name={p.champ} size={size} /></span>;
}

function SmallIcon({ kind, name, size = 22 }) {
  const src = kind === 'runa' ? runeIcon(findRune(name)) : spellIcon(findSpell(name));
  return src ? <img className={`gm-small ${kind}`} src={src} alt="" title={name} width={size} height={size} /> : <span className="gm-small empty" style={{ width: size, height: size }} title={name ?? ''} />;
}

/** One item slot: the icon, a button that opens the item's detail. */
function Slot({ name, cat, size = 30, onItem }) {
  if (!name) return <span className="gm-slot empty" style={{ width: size, height: size }} />;
  const id = cat?.itemId?.[name];
  return (
    <button type="button" className="gm-slot" title={name} onClick={() => onItem?.(name)} style={{ width: size, height: size }}>
      {id != null ? <ItemIcon id={id} size={size} /> : <span className="gm-slot unknown">?</span>}
    </button>
  );
}

/** The header the game puts over every end screen: the type, the length, the result between the two kill counts. */
export function GameHeader({ m, title, subtitle, kills }) {
  const r = m.partida?.resultado;
  return (
    <div className="gm-head">
      <div className="gm-head-left">
        <strong>{title}</strong>
        <small>{subtitle}</small>
      </div>
      <div className="gm-head-score">
        <span className="gm-kills ally">{kills.a}</span>
        <span className={`gm-result ${r ?? ''}`}>{r ? t(`real.sb.${r}`).toUpperCase() : '—'}</span>
        <span className="gm-kills enemy">{kills.i}</span>
      </div>
    </div>
  );
}

/** Placar: the game's scoreboard, two columns of five, each with K / D / A, gold, spells, keystone and the six items. */
export function GameBoard({ m, cat, onItem, onPlayer, onFix }) {
  const { players, kills } = useBoard(m, cat);
  const opp = m.adversario_rota?.jogador;
  const row = (k) => {
    const p = players[k];
    if (!p) return <div key={k} className="gm-card empty" />;
    const { kills: kk, deaths, assists } = p.kda;
    return (
      <div key={k} className={`gm-card ${k[0] === 'a' ? 'ally' : 'enemy'}${k === m.meu ? ' me' : ''}`}>
        <button type="button" className="gm-card-portrait" onClick={() => onPlayer?.(k)} title={t('gm.playerHelp')}><Portrait p={p} /></button>
        <div className="gm-card-name">
          <span className="gm-champ">{p.champ ?? '?'}</span>
          <small>{k === m.meu ? (m.partida?.colega ? m.partida.conta : t('calib.you')) : k === opp ? t('rm.opponent') : m.rotas?.[k] ?? ''}</small>
        </div>
        <div className="gm-card-mid">
          <div className="gm-kda">
            <button type="button" className={`gm-kda-fix${p.kda.fixed ? ' fixed' : ''}`} title={p.kda.fixed ? t('fix.kdaFixed') : t('gm.kdaHelp')}
              onClick={() => onFix?.({ k, tipo: 'kda', lido: p.kda })}>
              <span>{kk ?? '?'}</span> / <span>{deaths ?? '?'}</span> / <span>{assists ?? '?'}</span>
            </button>
            <span className="gm-gold">{n0(p.gold)}</span>
          </div>
          <div className="gm-gear">
            <SmallIcon kind="runa" name={p.runes[0]} />
            {p.spells.slice(0, 2).map((s, i) => <SmallIcon key={i} kind="feitico" name={s} size={20} />)}
            <span className="gm-items">{p.items.map((n, i) => <Slot key={i} name={n} cat={cat} size={28} onItem={(name) => onItem(k, name)} />)}</span>
          </div>
        </div>
      </div>
    );
  };
  return (
    <div className="gm-screen">
      <GameHeader m={m} title={m.partida?.tipo ?? t('gm.match')} subtitle={m.duracao?.minutos != null ? t('rm.minutes', { n: m.duracao.minutos }) : ''} kills={kills} />
      <div className="gm-board">
        <div className="gm-col">{KEYS.slice(0, 5).map(row)}</div>
        <div className="gm-col">{KEYS.slice(5).map(row)}</div>
      </div>
      <p className="gm-note">{t('gm.boardNote')}</p>
    </div>
  );
}

/** The tooltip the game opens over a Dados cell (the lines the reader took from it), in its yellow numbers. */
function Tip({ tip }) {
  if (!tip) return null;
  const lines = tip.linhas ?? [];
  const parts = tip.valores ?? null;
  return (
    <span className="gm-tip">
      {lines.map((l, i) => (
        <span key={i} className="gm-tip-line">
          <span>{l.campeao ?? l.nome ?? l.jogador}</span>
          <b>{n0(l.valor)}</b>
          {l.dano && <small>{['fisico', 'magico', 'verdadeiro'].filter((d) => l.dano[d] > 0).map((d) => `${t(`real.sb.dmg.${d}`)} ${n0(l.dano[d])}`).join(' · ')}</small>}
        </span>
      ))}
      {parts && !lines.length && Object.entries(parts).map(([k, v]) => <span key={k} className="gm-tip-line"><span>{k}</span><b>{n0(v)}</b></span>)}
    </span>
  );
}

/** Dados: the game's statistics screen, one view at a time (its dropdown and its dots), five columns of bars per player. */
export function GameStats({ m, cat, onFix }) {
  const { players, kills } = useBoard(m, cat);
  const [view, setView] = useState('geral');
  const sim = useMemo(() => Object.fromEntries((m.calibracao?.luta?.jogadores ?? []).map((p) => [p.jogador, p.parcelas ?? {}])), [m]);
  const hasSim = Object.keys(sim).length > 0;
  const [showSim, setShowSim] = useState(false);
  const cols = useMemo(() => {
    const out = [];
    for (const k of KEYS) for (const c of Object.keys(players[k]?.x?.[view] ?? {})) if (!out.includes(c)) out.push(c);
    return out.slice(0, 5);
  }, [players, view]);
  const max = useMemo(() => Object.fromEntries(cols.map((c) => [c, Math.max(1e-9, ...KEYS.map((k) => Number(players[k]?.x?.[view]?.[c]?.valor ?? players[k]?.x?.[view]?.[c]?.pct ?? 0)))])), [players, view, cols]);
  const views = VIEWS.filter((v) => KEYS.some((k) => players[k]?.x?.[v]));
  const maxPct = Object.fromEntries(cols.map((c) => [c, Math.max(1e-9, ...KEYS.map((k) => Number(players[k]?.x?.[view]?.[c]?.pct ?? 0)),
    ...KEYS.map((k) => Number(sim[k]?.[SIM_PART[c]]?.previsto ?? 0)))]));
  const row = (k) => {
    const p = players[k];
    if (!p) return <div key={k} className="gm-stat-row empty" />;
    return (
      <div key={k} className={`gm-stat-row ${k[0] === 'a' ? 'ally' : 'enemy'}${k === m.meu ? ' me' : ''}`}>
        <Portrait p={p} size={44} />
        <div className="gm-stat-body">
          <span className="gm-champ">{p.champ ?? '?'}</span>
          <div className="gm-stat-cells">
            {cols.map((c, i) => {
              const cell = p.x?.[view]?.[c];
              const v = cell?.valor ?? cell?.pct;
              const tip = p.x?.dicas?.[view]?.[c];
              return (
                <div key={c} className={`gm-stat-cell${tip ? ' has-tip' : ''}${cell?.corrigido ? ' fixed' : ''}`} tabIndex={tip ? 0 : undefined}>
                  <button type="button" className="gm-cell-fix link" title={cell?.corrigido ? t('fix.cellFixed') : t('fix.cellHelp')}
                    onClick={() => onFix?.({ k, tipo: 'celula', visao: view, coluna: c, lido: { valor: cell?.valor ?? null, pct: cell?.pct ?? null } })}>✎</button>
                  <span className="gm-stat-value">
                    {cell?.valor != null ? dec(cell.valor) : ''}{cell?.pct != null ? <small className={cell.valor != null ? '' : 'alone'}> {dec(cell.pct)}%</small> : ''}
                    {cell == null ? '—' : ''}
                  </span>
                  <span className="gm-bar"><span style={{ width: `${v == null ? 0 : Math.min(100, (100 * Number(v)) / max[c])}%`, background: BAR_COLORS[i] }} /></span>
                  {showSim && sim[k]?.[SIM_PART[c]]?.previsto != null && (
                    <span className="gm-bar sim" title={t('gm.simCell', { sim: dec(sim[k][SIM_PART[c]].previsto), real: cell?.pct != null ? dec(cell.pct) : '—' })}>
                      <span style={{ width: `${Math.min(100, (100 * sim[k][SIM_PART[c]].previsto) / maxPct[c])}%` }} />
                      <small>{dec(sim[k][SIM_PART[c]].previsto)}%</small>
                    </span>
                  )}
                  {tip && <Tip tip={tip} />}
                </div>
              );
            })}
          </div>
        </div>
      </div>
    );
  };
  return (
    <div className="gm-screen">
      <GameHeader m={m} title={t('gm.stats')} subtitle={t('gm.statsSub')} kills={kills} />
      <div className="gm-stats-tools">
        <select value={view} onChange={(e) => setView(e.target.value)} aria-label={t('gm.view')}>
          {views.map((v) => <option key={v} value={v}>{t(`rm.view.${v}`)}</option>)}
        </select>
        {hasSim && (
          <label className="gm-sim-toggle" title={t('gm.simHelp')}>
            <input type="checkbox" checked={showSim} onChange={(e) => setShowSim(e.target.checked)} /> {t('gm.simShow')}
          </label>
        )}
      </div>
      <div className="gm-board">
        {[0, 1].map((side) => (
          <div key={side} className="gm-col">
            <div className={`gm-stats-head ${side ? 'enemy' : 'ally'}`}>
              {cols.map((c, i) => <span key={c} title={c} style={{ borderBottomColor: BAR_COLORS[i] }}>{c}</span>)}
            </div>
            {KEYS.slice(side * 5, side * 5 + 5).map(row)}
          </div>
        ))}
      </div>
      <div className="gm-dots">
        {views.map((v) => <button key={v} type="button" className={v === view ? 'on' : ''} title={t(`rm.view.${v}`)} onClick={() => setView(v)} />)}
      </div>
      <p className="gm-note">{t('gm.statsNote')}</p>
    </div>
  );
}

/**
 * The game's own numbers of one item or rune (the Item / Rune tabs, tools/leitor/estatisticas.py), each with what it
 * is when the catalog says (estatisticas_partida.yml); "?" for a number the reader could not read.
 */
export function countedText(nums, labels) {
  // no number: the game writes none for this item, or (the catalog has some) the reader could not read them
  if (!nums?.length) return t(labels?.length ? 'fix.unreadCounts' : 'fix.noCounts');
  return nums.map((v, i) => {
    const l = labels?.[i];
    const val = countedValue(v, l);
    return l?.rotulo ? `${l.rotulo}: ${val}` : val;
  }).join(' · ');
}

/** One of the game's numbers as the game writes it: mm:ss for a time, "%" when the catalog says so, "?" unread. */
export function countedValue(v, label) {
  if (v == null) return '?';
  if (label?.unidade === 'segundos') return `${String(Math.floor(v / 60)).padStart(2, '0')}:${String(Math.round(v % 60)).padStart(2, '0')}`;
  return `${Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1, minimumFractionDigits: Number.isInteger(Number(v)) ? 0 : 1 })}${label?.unidade === '%' ? '%' : ''}`;
}

/** The catalog of what each number of the Item / Rune tabs is ({itens: {name: [{rotulo, tipo, unidade}]}, runas}). */
let labelsPromise = null;
export function useCountedLabels() {
  const [labels, setLabels] = useState(null);
  useEffect(() => {
    labelsPromise ??= api.get('/api/partidas-reais/estatisticas/rotulos').catch(() => ({}));
    labelsPromise.then(setLabels);
  }, []);
  return labels;
}

/** What the app estimates one item did in the match, as one short line (beside the game's own numbers). */
function estimateLine(row) {
  const est = row?.estimativas ?? [];
  if (!est.length) return null;
  return est.map((e) => t(`gm.est.${e.kind}`, { n: n0(e.value) })).join(' · ');
}

/** The player's item values (the backend's estimate), loaded once per player. */
const valueCache = new Map();
export function useItemValues(matchId, k) {
  const [data, setData] = useState(() => valueCache.get(`${matchId}/${k}`) ?? null);
  const [error, setError] = useState(null);
  useEffect(() => {
    if (!matchId || !k) return;
    const key = `${matchId}/${k}`;
    if (valueCache.has(key)) {
      setData(valueCache.get(key));
      return;
    }
    setData(null);
    setError(null);
    api.get(`/api/partidas-reais/${matchId}/itens/${k}`).then((d) => { valueCache.set(key, d); setData(d); }).catch((e) => setError(e.message));
  }, [matchId, k]);
  return { data, error };
}

/** ITEM: the game's item screen: the ten players on the sides, the chosen one's items in the middle with what they did. */
export function GameItems({ m, cat, onItem, onFix }) {
  const { players, kills } = useBoard(m, cat);
  const [k, setK] = useState(m.meu ?? 'a1');
  const { data, error } = useItemValues(m.partida?.id, k);
  const labels = useCountedLabels();
  const p = players[k];
  const counted = p?.x?.estatisticas ?? {};
  // the game's own numbers of a row (Item / Rune tab) by its name, with the row index the reader gave it
  const gameRow = (tab, name) => {
    const rows = counted[tab] ?? [];
    const i = rows.findIndex((r) => r.nome === name);
    return i < 0 ? null : { ...rows[i], linha: i };
  };
  // the number the game draws over the item's icon (tools/leitor/acumulos.py: Coração de Aço's health gained...):
  // undefined = none drawn, null = drawn but unread
  const iconCount = (name) => {
    const r = gameRow('itens', name);
    if (r && 'icone' in r) return r.icone;
    const e = (p?.x?.equipamento?.itens ?? []).find((i) => i?.nome === name && 'acumulos' in i);
    return e ? e.acumulos : undefined;
  };
  const counts = (tab, name) => {
    const r = gameRow(tab, name);
    if (!r) return null;
    const fix = () => onFix?.({ k, tipo: 'numeros', aba: tab, linha: r.linha, nome: name, lido: r.numeros });
    return (
      <span className={`gm-game-counts${r.corrigido ? ' fixed' : ''}`} title={t('fix.countsHelp')}>
        {countedText(r.numeros, labels?.[tab]?.[name])}
        {/* a span: the item row around it is already a button */}
        <span role="button" tabIndex={0} className="link" title={t('fix.numbersHelp')}
          onClick={(e) => { e.stopPropagation(); fix(); }}
          onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); e.stopPropagation(); fix(); } }}>✎</span>
      </span>
    );
  };
  const side = (keys) => keys.map((x) => players[x] && (
    <button key={x} type="button" className={`gm-item-player ${x[0] === 'a' ? 'ally' : 'enemy'}${x === k ? ' on' : ''}`} onClick={() => setK(x)}>
      <Portrait p={players[x]} size={40} />
      <span className="gm-item-player-body">
        <span className="gm-champ">{players[x].champ ?? '?'}</span>
        <span className="gm-mini">{players[x].items.filter(Boolean).map((n, i) => (cat?.itemId?.[n] != null ? <ItemIcon key={i} id={cat.itemId[n]} size={16} /> : null))}</span>
      </span>
    </button>
  ));
  const rows = (p?.items ?? []).filter(Boolean);
  return (
    <div className="gm-screen">
      <GameHeader m={m} title={t('gm.stats')} subtitle={t('gm.itemSub')} kills={kills} />
      <div className="gm-items-screen">
        <div className="gm-item-side">{side(KEYS.slice(0, 5))}</div>
        <div className="gm-item-list">
          {!rows.length && <p className="muted">{t('gm.noItems')}</p>}
          {rows.map((name) => {
            const it = cat?.byName?.[name];
            const row = data?.itens?.find((r) => r.nome === name);
            const passive = it?.passives?.[0];
            const ic = iconCount(name);
            const icLabel = labels?.icones?.[name]?.[0];
            return (
              <button key={name} type="button" className="gm-item-row" onClick={() => onItem(k, name)}>
                <span className="gm-item-icon">
                  {it ? <ItemIcon id={it.id} size={46} /> : <span className="gm-slot unknown">?</span>}
                  {ic !== undefined && <i className="gm-stack" title={t('gm.iconCountHelp')}>{ic == null ? '?' : ic}</i>}
                  <b>{it?.cost ?? ''}</b>
                </span>
                <span className="gm-item-text">
                  <strong>{name.toUpperCase()}</strong>
                  <small>{passive?.text ? passive.text.replace(/\{[^}]*\}/g, '').slice(0, 110) : describeStats(it ?? { stats: [] }).flat.map((s) => `+${statValue(s.type, s.value)} ${statLabel(s.type)}`).join(' · ')}</small>
                </span>
                <span className="gm-item-passive">{passive?.name ?? ''}</span>
                <span className="gm-item-did" title={t('gm.didHelp')}>
                  {ic !== undefined && (
                    <span className="gm-icon-count" title={t('gm.iconCountHelp')}>
                      {icLabel?.rotulo ?? t('gm.iconCount')}: <b>{countedValue(ic, icLabel)}</b>
                    </span>
                  )}
                  {counts('itens', name)}
                  <small className="muted">{t('gm.estShort')} {row ? estimateLine(row) ?? t('gm.noEstimate') : error ? '' : data ? t('gm.noEstimate') : '…'}</small>
                </span>
              </button>
            );
          })}
          {data?.fora && <p className="muted small">{t('gm.valuesOut', { why: data.fora })}</p>}
          {error && <p className="muted small">{error}</p>}
        </div>
        <div className="gm-item-side">{side(KEYS.slice(5))}</div>
      </div>
      <p className="gm-note">{t('gm.itemNote')}</p>
    </div>
  );
}

/**
 * RUNA: the game's rune screen. The ten players on the sides with their five runes, the chosen one's runes in the
 * middle: the round icon, the name, the rune's short line, and what the game counted for it (Rune tab,
 * tools/leitor/estatisticas.py), each sentence of the catalog with its number, "?" for one the reader did not read.
 */
export function GameRunes({ m, cat, onFix }) {
  const { players, kills } = useBoard(m, cat);
  const [k, setK] = useState(m.meu ?? 'a1');
  const labels = useCountedLabels();
  const p = players[k];
  const counted = p?.x?.estatisticas?.runas ?? [];
  // the loadout's runes (keystone first), then any the Rune tab has that the loadout does not
  const names = [...(p?.runes ?? []).filter(Boolean)];
  for (const r of counted) if (r.nome && !names.includes(r.nome)) names.push(r.nome);
  const side = (keys) => keys.map((x) => players[x] && (
    <button key={x} type="button" className={`gm-item-player ${x[0] === 'a' ? 'ally' : 'enemy'}${x === k ? ' on' : ''}`} onClick={() => setK(x)}>
      <Portrait p={players[x]} size={44} />
      <span className="gm-item-player-body">
        <span className="gm-champ">{players[x].champ ?? '?'}</span>
        <span className="gm-mini runes">{players[x].runes.filter(Boolean).map((n, i) => <SmallIcon key={i} kind="runa" name={n} size={i === 0 ? 24 : 20} />)}</span>
      </span>
    </button>
  ));
  const numbers = (name) => {
    const r = counted.find((x) => x.nome === name);
    const lab = labels?.runas?.[name] ?? [];
    const nums = r?.numeros ?? [];
    const fix = r ? () => onFix?.({ k, tipo: 'numeros', aba: 'runas', linha: counted.indexOf(r), nome: name, lido: nums }) : null;
    // every sentence the game writes for this rune; numbers past the catalog's sentences go without a label
    const lines = Array.from({ length: Math.max(lab.length, nums.length) }, (_, j) => ({ label: lab[j], v: nums[j] }));
    return (
      <span className={`gm-rune-nums${r?.corrigido ? ' fixed' : ''}`} title={t('fix.countsHelp')}>
        {!r && <small className="muted">{t('gm.runeNotRead')}</small>}
        {r && !lines.length && <small className="muted">{t('fix.noCounts')}</small>}
        {r && lines.map((l, j) => (
          <span key={j} className={`gm-rune-line${l.v == null ? ' unread' : ''}`}>
            <span>{l.label?.rotulo ? `${l.label.rotulo}:` : ''}</span>
            <b>{countedValue(l.v, l.label)}</b>
          </span>
        ))}
        {fix && <button type="button" className="link gm-rune-fix" title={t('fix.numbersHelp')} onClick={fix}>✎</button>}
      </span>
    );
  };
  return (
    <div className="gm-screen">
      <GameHeader m={m} title={t('gm.stats')} subtitle={t('gm.runeSub')} kills={kills} />
      <div className="gm-items-screen gm-runes-screen">
        <div className="gm-item-side">{side(KEYS.slice(0, 5))}</div>
        <div className="gm-rune-list">
          {!names.length && <p className="muted">{t('gm.noRunes')}</p>}
          {names.map((name, i) => {
            const rune = findRune(name);
            const src = runeIcon(rune);
            const keystone = i === 0 && p?.runes?.[0] === name;
            return (
              <div key={name} className={`gm-rune-row${keystone ? ' keystone' : ''}`} title={rune?.text ?? ''}>
                <span className="gm-rune-icon">{src ? <img src={src} alt="" /> : <span className="gm-small empty" />}</span>
                <span className="gm-rune-text">
                  <strong>{name.toUpperCase()}</strong>
                  <small>{rune?.tags ?? ''}</small>
                </span>
                {numbers(name)}
              </div>
            );
          })}
        </div>
        <div className="gm-item-side">{side(KEYS.slice(5))}</div>
      </div>
      <p className="gm-note">{t('gm.runeNote')}</p>
    </div>
  );
}

// one run of the team fight without each item measures all of a player's items: kept for the other items' details
const impactCache = new Map();

/**
 * The detail of one item of one player of the match: the shop's description (stats, passives, modeled effects), its
 * stats at the end of the match, what it did there (EST, with the formula) and, on request, the team fight without it
 * (the calibration's "impacto": the same 5 x 5 with the item left out).
 */
export function ItemDetail({ m, k, name, cat, onClose }) {
  const it = cat?.byName?.[name];
  const { data, error } = useItemValues(m.partida?.id, k);
  const row = data?.itens?.find((r) => r.nome === name);
  const cacheKey = `${m.partida?.id}/${k}`;
  const [impact, setImpact] = useState(() => impactCache.get(cacheKey) ?? null);
  const [busy, setBusy] = useState(false);
  const [impactError, setImpactError] = useState(null);
  useEffect(() => { setImpact(impactCache.get(cacheKey) ?? null); setImpactError(null); }, [cacheKey, name]);
  useEffect(() => {
    const esc = (e) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', esc);
    return () => window.removeEventListener('keydown', esc);
  }, [onClose]);
  const measure = async () => {
    setBusy(true);
    setImpactError(null);
    try {
      const r = await api.post('/api/partidas-importadas/calibracao/impacto', { partida: Number(m.partida.id), jogador: k, sementes: 3 });
      impactCache.set(cacheKey, r);
      setImpact(r);
    } catch (e) {
      setImpactError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const mine = impact?.itens?.find((x) => x.item === name);
  const { flat, modeled } = describeStats(it ?? { stats: [] });
  const champ = m.jogadores?.find((p) => p.jogador === k)?.campeao;
  return (
    <div className="gm-modal" role="dialog" aria-modal="true" onClick={onClose}>
      <div className="gm-detail" onClick={(e) => e.stopPropagation()}>
        <header className="gm-detail-head">
          {it ? <ItemIcon id={it.id} size={56} /> : <span className="gm-slot unknown">?</span>}
          <div>
            <h3>{name}</h3>
            <div className="gold">{it ? t('shop.gold', { n: n0(it.cost) }) : t('gm.notInShop')}</div>
            <small className="muted">{t('gm.heldBy', { champ: champ ?? k })}{data?.nivel ? ` · ${t('gm.levelAt', { level: data.nivel, min: dec(data.minuto) })}` : ''}</small>
          </div>
          <button type="button" className="link" onClick={onClose} aria-label={t('real.close')}>✕</button>
        </header>
        {it && (
          <div className="detail-block">
            <ul className="stat-list">
              {flat.map((s, i) => <li key={i} style={{ color: statColor(s.type) }}><StatIcon stat={s.type} />+{statValue(s.type, s.value)} {statLabel(s.type)}</li>)}
            </ul>
            {(it.passives ?? []).map((p, i) => <p className="passive" key={i}>{p.name && <span className="passive-name">{p.name}: </span>}<RichText text={p.text} /></p>)}
            {modeled.length > 0 && (
              <ul className="small">
                {modeled.map((x, i) => <li key={i}><span className="passive-name">{x.name}:</span> <span style={{ color: statColor(x.stat) }}>{x.text}</span></li>)}
              </ul>
            )}
          </div>
        )}
        <div className="detail-block gm-in-match">
          <h4>{t('gm.inMatch')}</h4>
          {!data && !error && <p className="muted small">{t('end.reading')}</p>}
          {error && <p className="muted small">{error}</p>}
          {data?.fora && <p className="muted small">{t('gm.valuesOut', { why: data.fora })}</p>}
          {row && (
            <>
              <ul className="stat-list">
                {Object.entries(row.status ?? {}).filter(([, v]) => Math.abs(v) > 1e-6).map(([s, v]) => (
                  <li key={s} style={{ color: statColor(s) }}><StatIcon stat={s} />+{statValue(s, v)} {statLabel(s)}
                    <small className="muted"> {t('gm.ofTotal', { total: statValue(s, data.total?.[s] ?? 0) })}</small></li>
                ))}
              </ul>
              {row.acumulos != null && <p className="small muted">{t('gm.stacksIn', { n: n0(row.acumulos) })}</p>}
              <p className="small">{t('gm.goldValue', { gold: n0(row.ouro_status), pct: row.eficiencia_ouro ?? '—' })}</p>
              {(row.estimativas ?? []).length ? (
                <ul className="gm-est">
                  {row.estimativas.map((e, i) => <li key={i} title={e.formula}>{t(`gm.est.${e.kind}`, { n: n0(e.value) })} <small className="muted">= {e.formula}</small></li>)}
                </ul>
              ) : <p className="muted small">{t('gm.noEstimate')}</p>}
              {row.dano_por_mil != null && row.dano_estimado > 0 && <p className="small">{t('gm.perThousand', { n: n0(row.dano_por_mil) })}</p>}
              <p className="muted small">{t('gm.estHelp')}</p>
            </>
          )}
        </div>
        <div className="detail-block">
          <h4>{t('gm.fight')}</h4>
          {!impact && <button type="button" disabled={busy} onClick={measure}>{busy ? t('gm.fighting') : t('gm.fightRun')}</button>}
          {impactError && <p className="error small">{impactError}</p>}
          {impact && !mine && <p className="muted small">{t('gm.fightNone')}</p>}
          {mine && (
            <p className="small">
              {t('gm.fightResult', { adv: `${mine.vantagem > 0 ? '+' : ''}${dec(100 * mine.vantagem)}`, dmg: n0(mine.dano), taken: n0(mine.sofrido) })}
              <br /><small className="muted">{t('gm.fightHelp', { seeds: impact.sementes })}</small>
            </p>
          )}
        </div>
      </div>
    </div>
  );
}
