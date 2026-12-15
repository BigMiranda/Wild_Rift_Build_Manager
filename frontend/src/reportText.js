import { t } from './i18n.js';

/**
 * Partidas › Relatórios in words: every number of the reports as a sentence a player can act on. Pure (no React):
 * the cells' short labels, the explanation shown when a cell is clicked, and the strongest findings of an account.
 * A difference is read by its size over its standard error (z): below 1 it is noise, 1-2 weak, 2-3 a sign, 3+ strong.
 */

const sign = (x, d = 1) => `${x > 0 ? '+' : ''}${x.toFixed(d)}`;
const pct = (x, d = 0) => `${(100 * x).toFixed(d)}%`;

/** How sure a difference is. */
export function certainty(effect, se, n) {
  if (effect == null || !(se > 0)) return { level: 'sem_erro', z: null, few: n != null && n < 5 };
  const z = Math.abs(effect) / se;
  const level = z >= 3 ? 'forte' : z >= 2 ? 'indicio' : z >= 1 ? 'fraco' : 'ruido';
  return { level, z, few: n != null && n < 5 };
}

export function certaintyText(c) {
  const s = t(`rt.cert.${c.level}`, { z: c.z == null ? '—' : c.z.toFixed(1) });
  return c.few ? `${s} ${t('rt.few')}` : s;
}

/** The standard normal's cumulative probability (Abramowitz-Stegun 7.1.26, error below 1.5e-7). */
export function normalCdf(z) {
  const x = Math.abs(z) / Math.SQRT2;
  const k = 1 / (1 + 0.3275911 * x);
  const erf = 1 - k * (0.254829592 + k * (-0.284496736 + k * (1.421413741 + k * (-1.453152027 + k * 1.061405429)))) * Math.exp(-x * x);
  return z >= 0 ? (1 + erf) / 2 : (1 - erf) / 2;
}

/**
 * How much of a difference may be luck, worked out: the chance that luck alone gives one at least this far from
 * nothing (two-sided), the 95% range of the real difference, and how many more cases would make it a sign (2
 * standard errors) or strong (3), if it stays the same (the error shrinks with the square root of the cases).
 */
export function luck(effect, se, n) {
  if (effect == null || !(se > 0)) return null;
  const z = Math.abs(effect) / se;
  const p = 2 * (1 - normalCdf(z));
  const more = (target) => (n > 0 && z > 0 ? Math.max(1, Math.ceil(n * (target / z) ** 2 - n)) : null);
  return {
    z, p, low: effect - 1.96 * se, high: effect + 1.96 * se,
    toSign: z < 2 ? more(2) : null, toStrong: z >= 2 && z < 3 ? more(3) : null,
    verdict: p < 0.01 ? 'muito' : p < 0.05 ? 'pouco' : p < 0.2 ? 'talvez' : 'sorte',
  };
}

const chance = (p) => (p < 0.001 ? t('rt.luck.under') : `${(100 * p).toFixed(p < 0.1 ? 1 : 0).replace('.', ',')}%`);

/** The evaluation of `luck` in words; `fmt` writes a difference in the cell's unit. */
export function luckText(effect, se, n, fmt) {
  const l = luck(effect, se, n);
  if (!l) return t('rt.luck.none');
  const parts = [
    t(`rt.luck.head.${certainty(effect, se, n).level}`),
    t('rt.luck.chance', { p: chance(l.p), k: Math.max(1, Math.round(1 / Math.max(l.p, 1e-4))).toLocaleString('pt-BR') }),
    t(`rt.luck.v.${l.verdict}`),
    t('rt.luck.range', { lo: fmt(l.low), hi: fmt(l.high) }),
  ];
  if (l.low < 0 && l.high > 0) parts.push(t('rt.luck.cross'));
  if (l.toSign) parts.push(t('rt.luck.need2', { k: l.toSign, n }));
  if (l.toStrong) parts.push(t('rt.luck.need3', { k: l.toStrong, n }));
  if (n != null && n < 5) parts.push(t('rt.luck.few', { n }));
  return parts.join(' ');
}

/** Good or bad by the measure's direction, past two standard errors; null within the noise. */
export function tone(effect, se, up) {
  if (effect == null || !(se > 0) || Math.abs(effect) <= 2 * se) return null;
  return (effect > 0) === up ? 'good' : 'bad';
}

/**
 * Every measure the reports show: its direction (up = higher is better) and how its value and its effect read.
 * hist: the item history (value = the holders' own; effect = against the same class without the item);
 * sim: the item simulations (paired difference with minus without); rota: the lane duels.
 */
export const MEASURES = {
  hist: {
    dano: { up: true, value: (v) => pct(v), effect: (e) => `${sign(100 * e)} pp` },
    dano_ouro: { up: true, value: (v) => `${Math.round(1000 * Math.exp(v))}`, effect: (e) => `${sign(100 * (Math.exp(e) - 1), 0)}%` },
    passa: { up: false, value: (v) => pct(v), effect: (e) => `${sign(100 * e)} pp` },
    vitoria: { up: true, value: (v) => pct(v), effect: (e) => `${sign(100 * e)} pp` },
  },
  sim: {
    dano: { up: true, effect: (e) => `${sign(e)}%` },
    sofrido: { up: false, effect: (e) => `${sign(e)}%` },
    vantagem: { up: true, effect: (e) => `${sign(100 * e)} pp` },
  },
  rota: {
    troca: { up: true, value: (v) => pct(v), effect: (e) => `${sign(100 * e)} pp` },
    abates: { up: true, value: (v) => sign(v), effect: (e) => sign(e) },
    ouro: { up: true, value: (v) => sign(v, 0), effect: (e) => sign(e, 0) },
    vitoria: { up: true, value: (v) => pct(v), effect: (e) => `${sign(100 * e)} pp` },
  },
};

/** The effect's size in the measure's unit, for the explanation ("7.6 pontos", "12%"). */
function size(source, metric, e) {
  const abs = Math.abs(e);
  if (source === 'hist' && metric === 'dano_ouro') return `${Math.abs(100 * (Math.exp(e) - 1)).toFixed(0)}%`;
  if (source === 'sim' && metric !== 'vantagem') return `${abs.toFixed(1)}%`;
  if (source === 'rota' && metric === 'abates') return abs.toFixed(1);
  if (source === 'rota' && metric === 'ouro') return abs.toFixed(0);
  return t('rt.points', { v: (100 * abs).toFixed(1) });
}

/** A situation of the item report in words ("quando o dano do time inimigo era mais físico"), '' for overall. */
export function situationText(dim, val) {
  return dim ? t(`rt.sit.${dim}.${val}`) : '';
}

function where(dim, val) {
  return dim ? ` ${situationText(dim, val)}` : '';
}

/** The common tail of every explanation: how sure (the difference and its error in the cell's unit), and the advice. */
function verdictLines(e, se, n, up, advice, [source, metric]) {
  const c = certainty(e, se, n);
  const v = tone(e, se, up);
  return [
    { label: t('rt.howSure'), text: luckText(e, se, n, MEASURES[source][metric].effect) },
    { label: t('rt.whatToDo'), text: v ? advice(v) : t(c.level === 'ruido' || c.level === 'sem_erro' ? 'rt.do.noise' : 'rt.do.weak') },
  ];
}

/**
 * The item history's cell: {item, metric, dim, val, cell: {n, efeito: [e, se], portadores}}. The holders' own value is
 * `portadores`; the class without the item is roughly the holders' value minus the effect.
 */
export function explainItemHist({ item, metric, dim, val, cell }) {
  const [e, se] = cell.efeito;
  const spec = MEASURES.hist[metric];
  const more = e > 0;
  const holders = cell.portadores;
  const base = holders == null ? null : holders - e;
  const vars = {
    item, n: cell.n, where: where(dim, val), d: size('hist', metric, e),
    more: t(more ? 'rt.more' : 'rt.less'),
    h: holders == null ? '—' : spec.value(holders), b: base == null ? '—' : spec.value(base),
  };
  return {
    title: `${item}${dim ? ` · ${t(`rt.dimShort.${dim}`)}: ${t(`ii.val.${dim}.${val}`)}` : ''}`,
    items: [item], matches: cell.partidas ?? [],
    lines: [
      { label: t('rt.compared'), text: t('rt.ih.compared', vars) },
      { label: t('rt.result'), text: t(`rt.ih.${metric}`, vars) },
      ...verdictLines(e, se, cell.n, spec.up, (v) => t(`rt.ih.do.${v}`, vars), ['hist', metric]),
      { label: t('rt.careful'), text: t('rt.ih.careful') },
    ],
  };
}

/** The item simulation's cell: {item, metric, dim, val, cell: {n, efeito: [e, se]}}. */
export function explainItemSim({ item, metric, dim, val, cell }) {
  const [e, se] = cell.efeito;
  const spec = MEASURES.sim[metric];
  const vars = { item, n: cell.n, where: where(dim, val), d: size('sim', metric, e), more: t(e > 0 ? 'rt.more' : 'rt.less') };
  return {
    title: `${item}${dim ? ` · ${t(`rt.dimShort.${dim}`)}: ${t(`ii.val.${dim}.${val}`)}` : ''} · ${t('rt.simTitle')}`,
    items: [item],
    lines: [
      { label: t('rt.compared'), text: t('rt.is.compared', vars) },
      { label: t('rt.result'), text: t(`rt.is.${metric}`, vars) },
      ...verdictLines(e, se, cell.n, spec.up, (v) => t(`rt.ih.do.${v}`, vars), ['sim', metric]),
      { label: t('rt.careful'), text: t('rt.is.careful') },
    ],
  };
}

/** A pair attacker -> victim of "who weighed against whom"; `who` = '*' is the user. */
export function explainPair(r) {
  const atk = r.atacante === '*' ? t('rt.you') : r.atacante;
  const vic = r.alvo === '*' ? t('rt.youObj') : r.alvo;
  const [e, se] = r.impacto;
  const vars = {
    atk, vic, n: r.n, part: pct(r.parte_real[0]), even: pct(r.esperado), d: t('rt.points', { v: (100 * Math.abs(e)).toFixed(1) }),
    more: t(e > 0 ? 'rt.above' : 'rt.below'), pre: r.parte_pre ? pct(r.parte_pre[0]) : '—',
    kills: r.abates[0].toFixed(1), win: pct(r.vitoria[0]),
  };
  const kind = r.alvo === '*' ? 'vs' : r.atacante === '*' ? 'by' : 'pair';
  return {
    title: `${atk} → ${vic}`,
    matches: r.partidas ?? [],
    lines: [
      { label: t('rt.result'), text: t('rt.pair.result', vars) },
      { label: t('rt.alsoRead'), text: t('rt.pair.also', vars) },
      ...verdictLines(e, se, r.n, true, (v) => t(`rt.pair.do.${kind}.${v}`, vars), ['hist', 'dano']),
    ],
  };
}

/** A build archetype (or "followed the enemy's damage" row) against a composition. */
export function explainArchetype({ name, comp, c }) {
  const [e, se] = c.passa_vs_classe;
  const vars = {
    name, comp: comp ? t('rt.arch.comp', { c: t(`rr.comp.${comp}`) }) : '', n: c.n, win: pct(c.vitoria[0]),
    through: c.passa ? pct(c.passa[0]) : '—', d: t('rt.points', { v: (100 * Math.abs(e)).toFixed(1) }), more: t(e > 0 ? 'rt.more' : 'rt.less'),
  };
  return {
    title: `${name}${comp ? ` · ${t(`rr.comp.${comp}`)}` : ''}`,
    terms: [{ kind: 'arquetipo', name }],
    lines: [
      { label: t('rt.result'), text: t('rt.arch.result', vars) },
      ...verdictLines(e, se, c.n, false, (v) => t(`rt.arch.do.${v}`, vars), ['hist', 'passa']),
      { label: t('rt.careful'), text: t('rt.ih.careful') },
    ],
  };
}

/** What each side of a lane duel brought, in words ("Ornn", "a classe Tanque", "quem tinha Coração Congelado"). */
export function sideText(kind, name) {
  return t(`rt.side.${kind}`, { x: name });
}

/**
 * A lane matchup's cell: {mine, theirs (kinds), row: {meu, deles, n, medidas}, metric, who}; who = "voce" when the
 * duels are the user's own (the sentences then say "você").
 */
export function explainDuel({ mine, theirs, row, metric, who }) {
  const m = row.medidas[metric];
  const spec = MEASURES.rota[metric];
  const [v] = m.valor;
  const you = who === 'voce';
  const me = you ? t(`rt.duel.you.${mine}`, { x: row.meu }) : sideText(mine, row.meu);
  const subj = you ? t('rt.youObj') : t(`rt.subj.${mine}`, { x: row.meu });
  const them = sideText(theirs, row.deles);
  const vars = { me, subj, them, n: m.n, v: spec.value(v), item: row.meu };
  const lines = [{ label: t('rt.result'), text: t(`rt.duel.${metric}`, vars) }];
  if (m.sem) {
    lines.push({ label: t('rt.compared'), text: t('rt.duel.without', { ...vars, sem: spec.value(m.sem[0]), nsem: m.sem[1] }) });
  } else if (mine !== 'item') {
    lines.push({ label: t('rt.compared'), text: t(`rt.duel.even.${metric}`) });
  }
  if (m.efeito) {
    const [e, se] = m.efeito;
    lines.push(...verdictLines(e, se, m.n, spec.up, (tn) => t(`rt.duel.do.${mine === 'item' ? 'item' : 'side'}.${tn}`, vars), ['rota', metric]));
  } else {
    lines.push({ label: t('rt.howSure'), text: t('rt.duel.noBase') });
  }
  lines.push({ label: t('rt.careful'), text: t('rt.duel.careful') });
  const terms = [];
  for (const [kind, name] of [[mine, row.meu], [theirs, row.deles]]) {
    if (kind === 'classe' || kind === 'arquetipo') terms.push({ kind, name });
  }
  return { title: `${row.meu} × ${row.deles}`, lines, terms, items: mine === 'item' ? [row.meu] : [], matches: row.partidas ?? [] };
}

/**
 * The strongest findings of a report, as short sentences. scope "voce": the user's own lane duels and who weighed most
 * against the user; scope "todos": the item history (overall and each situation) and every player's lane duels. Each
 * finding keeps what its explanation needs; ordered by z, the account's focus measures first (`focus`: the seed's list
 * for the account). A duel and its mirror (A against B, B against A) are one finding.
 */
export function findings(report, { focus = [], limit = 10, minZ = 2, minN = 3, scope = 'todos' } = {}) {
  const weight = (metric) => {
    const i = focus.indexOf(metric);
    return i < 0 ? 0.6 : 1 + 0.15 * (focus.length - i);
  };
  const out = [];
  const add = (f) => {
    const [e, se] = f.effect;
    if (!(se > 0)) return;
    const z = Math.abs(e) / se;
    if (z < minZ || (f.n ?? minN) < minN) return;
    out.push({ ...f, z, score: z * weight(f.metric) });
  };
  for (const x of scope === 'todos' ? report?.impacto_itens?.itens ?? [] : []) {
    for (const [metric, m] of Object.entries(x.metricas ?? {})) {
      if (m.geral?.efeito) add({ source: 'hist', metric, item: x.item, cell: m.geral, effect: m.geral.efeito });
      for (const [dim, cells] of Object.entries(m)) {
        if (dim === 'geral') continue;
        for (const [val, c] of Object.entries(cells ?? {})) {
          if (c?.efeito) add({ source: 'hist', metric, item: x.item, dim, val, cell: c, effect: c.efeito });
        }
      }
    }
  }
  for (const who of [scope]) {
    for (const [kind, rows] of Object.entries(report?.rota?.[who] ?? {})) {
      const [mine, theirs] = kind.split('|');
      if (who === 'todos' && mine === 'classe' && theirs === 'classe') continue;
      for (const row of rows ?? []) {
        for (const [metric, m] of Object.entries(row.medidas ?? {})) {
          if (m.efeito) add({ source: 'rota', who, metric, mine, theirs, row, effect: m.efeito, n: m.n });
        }
      }
    }
  }
  for (const r of scope === 'voce' ? report?.contra_voce ?? [] : []) {
    if (r.impacto) add({ source: 'pair', metric: 'contra_voce', row: r, effect: r.impacto, n: r.n });
  }
  out.sort((a, b) => b.score - a.score);
  // one finding per subject: the strongest reading of each item / matchup / pair
  const seen = new Set();
  const kept = [];
  for (const f of out) {
    const pair = f.source === 'rota' && f.mine === f.theirs ? [f.row.meu, f.row.deles].sort() : f.source === 'rota' ? [f.row.meu, f.row.deles] : [];
    const key = f.source === 'hist' ? `h|${f.item}|${f.metric}` : f.source === 'rota' ? `r|${f.mine}|${f.theirs}|${pair.join('|')}` : `p|${f.row.atacante}`;
    if (seen.has(key)) continue;
    seen.add(key);
    kept.push(f);
    if (kept.length >= limit) break;
  }
  return kept;
}

/**
 * A finding in one sentence (the list of conclusions), and whether it is good for the side it speaks of (a pair
 * against the user that weighs more is bad for the user).
 */
export function findingText(f) {
  const up = f.source === 'hist' ? MEASURES.hist[f.metric].up : f.source === 'rota' ? MEASURES.rota[f.metric].up : false;
  const good = (f.effect[0] > 0) === up;
  return { text: findingSentence(f), good };
}

function findingSentence(f) {
  const strength = t(`rt.cert.short.${certainty(f.effect[0], f.effect[1]).level}`);
  if (f.source === 'hist') {
    return t('rt.find.hist', {
      item: f.item, where: where(f.dim, f.val), what: t(`rt.find.metric.${f.metric}`), d: MEASURES.hist[f.metric].effect(f.effect[0]), s: strength,
    });
  }
  if (f.source === 'rota') {
    const spec = MEASURES.rota[f.metric];
    const m = f.row.medidas[f.metric];
    return t('rt.find.duel', {
      me: f.who !== 'voce' ? sideText(f.mine, f.row.meu)
        : t(`rt.find.you.${f.mine}`, { x: f.row.meu }),
      them: sideText(f.theirs, f.row.deles), what: t(`rt.find.metric.${f.metric}`), v: spec.value(m.valor[0]),
      n: m.n, s: strength,
    });
  }
  return t('rt.find.pair', { atk: f.row.atacante, part: pct(f.row.parte_real[0]), even: pct(f.row.esperado), n: f.row.n, s: strength });
}

/** The explanation of a finding (the same as clicking its cell). */
export function explainFinding(f) {
  if (f.source === 'hist') return explainItemHist({ item: f.item, metric: f.metric, dim: f.dim, val: f.val, cell: f.cell });
  if (f.source === 'rota') return explainDuel({ mine: f.mine, theirs: f.theirs, row: f.row, metric: f.metric, who: f.who });
  return explainPair(f.row);
}

/**
 * A build of the builds section ({campeao, nucleo, bota, n, vitoria, rota, jogos}) in words: who played it and how they
 * did, how much of the wins and of the lane trades may be luck (against 50%, the error of a coin over n matches for
 * the wins), the matches to check and the items' sheets. `who` = "voce" for the user's own.
 */
export function explainBuild(row, who) {
  const core = (row.nucleo ?? []).filter(Boolean);
  const champ = row.campeao ?? t('rt.build.anyChamp');
  const vars = {
    champ, n: row.n, core: core.join(' → ') || '—', boots: row.bota || t('rt.build.noBoots'), win: pct(row.vitoria[0]),
  };
  const lines = [{ label: t('rt.result'), text: t(`rt.build.result.${who === 'voce' ? 'voce' : 'todos'}`, vars) }];
  const lane = row.rota ?? {};
  if (lane.troca || lane.abates || lane.ouro) {
    lines.push({
      label: t('rt.alsoRead'),
      text: t('rt.build.lane', {
        k: Math.max(lane.troca?.[2] ?? 0, lane.abates?.[2] ?? 0, lane.ouro?.[2] ?? 0),
        troca: lane.troca ? pct(lane.troca[0]) : '—', abates: lane.abates ? sign(lane.abates[0]) : '—', ouro: lane.ouro ? sign(lane.ouro[0], 0) : '—',
      }),
    });
  }
  const pp = (e) => `${sign(100 * e)} pp`;
  lines.push({ label: t('rt.build.winSure'), text: luckText(row.vitoria[0] - 0.5, 0.5 / Math.sqrt(row.n), row.n, pp) });
  if (lane.troca && lane.troca[1] > 0) {
    lines.push({ label: t('rt.build.tradeSure'), text: luckText(lane.troca[0] - 0.5, lane.troca[1], lane.troca[2], pp) });
  }
  lines.push({ label: t('rt.careful'), text: t('rt.build.careful') });
  return {
    title: t('rt.build.title', vars),
    lines,
    items: [...core, ...(row.bota ? [row.bota] : [])],
    matches: [...new Set((row.jogos ?? []).map((g) => g.partida))],
  };
}
