/**
 * Recomputes the values of the champion's ability texts with given stats and ability rank.
 *
 * The game's texts show the value at rank 1 with the champion's level-1 stats, followed by its formula:
 * "57 de Dano Físico (10 + 75%{DdA})", "um Escudo que absorve 40 de dano (40 + 40% de {DdA} adicional)". A formula is
 * recomputed when every term is understood: a number (taken from the rank table when a row starts with it, e.g.
 * "Dano base: 10, 40, 70, 100") or "X%" of a stat marker, total or "adicional" (bonus = total - base); its ratio also
 * follows the rank table when a row starts with "X%". Anything else ("por Névoa"...) leaves the text as the game shows it.
 *
 * Numbers that grow with the champion's level come from the seed's `por_nivel` (levelText, the twin of the backend's
 * LevelText; fixture test/texto-por-nivel.json). One whose range nobody knows yet is shown with a warning, never as if
 * the level-1 number were the level's.
 *
 * A formula's number that is not in the rank table ("3 needles: 105", when the table only has one needle's 35) comes from the
 * seed's `por_posto` (seedRank, the twin of the backend's AbilityParser.seedRanks).
 */

/** Text markers -> stat code. */
export const MARKER_STAT = {
  DdA: 'Attack Damage', PdH: 'Ability Power', Arm: 'Armor', RM: 'Magic Resistance', Vida: 'Max Health',
  Mana: 'Max Mana', VdM: 'Move Speed', Crit: '% Critical Rate', VdA: '% Attack Speed', Let: 'Armor Penetration',
};

const PLAIN = String.raw`\d+(?:\.\d{3})*(?:,\d+)?`;
/** "~43,2": a number already at the level; "§5": one that grows with the level, with only the level-1 value known. */
const NUM = `[~§]?${PLAIN}`;
/** "1.200" -> 1200, "4,5" -> 4.5, also accepts table values like "4.5" / "75%". */
export function parseNum(s) {
  const t = String(s).trim().replace('%', '').replace(/^[~§]/, '');
  if (/^\d+(\.\d{3})+(,\d+)?$/.test(t)) return Number(t.replace(/\./g, '').replace(',', '.'));
  return Number(t.replace(',', '.'));
}

/** A value at a level: `nv15`, with `degraus` (the levels it goes up at; `nv15` as a list = a value per step) or linear. */
export function levelValue(first, nv15, degraus, level) {
  const lv = Math.max(1, Math.min(15, level));
  if (!Array.isArray(degraus) || degraus.length < 2) return Array.isArray(nv15) ? nv15[0] : first + ((nv15 - first) * (lv - 1)) / 14;
  let step = 0;
  degraus.forEach((at, i) => { if (lv >= at) step = i; });
  if (Array.isArray(nv15)) return nv15[Math.min(step, nv15.length - 1)];
  return first + ((nv15 - first) * step) / (degraus.length - 1);
}

const HEAD = new RegExp(`^\\(?(${PLAIN})(%?)(?:\\s*(?:–|-| a )\\s*${PLAIN}%?\\)?)?`);
const SUM = new RegExp(`^(${PLAIN})(%?) \\+ ${PLAIN}`);
const MARKER = /\s*(?:\(\{nível\}\)|\[\{nível\}\]|\{nível\})/g;
const TIMES = new RegExp(`(${PLAIN}) × \\{nível\\}`, 'g');
const written = (v) => String(Number(v.toFixed(4))).replace('.', ',');

function findPiece(text, piece) {
  const out = [];
  for (let i = text.indexOf(piece); i >= 0; i = text.indexOf(piece, i + 1)) {
    if (!/\d/.test(piece[0]) || i === 0 || !/[\d,.–-]/.test(text[i - 1])) out.push(i);
  }
  return out;
}

/**
 * The game text at a champion level: {text, marks}. Each number that grows comes with "~" before it (at the level) or "§"
 * (only the level-1 value known); `marks` has, in the text's order, what each one was: {first, last, steps}.
 */
export function levelText(text, entries, level) {
  const cuts = new Map();   // start -> [end, replacement, mark]
  for (const e of entries ?? []) {
    const m = e.trecho.match(e.nv1 != null ? SUM : HEAD);
    if (!m) continue;
    const known = e.nv15 != null;
    const first = e.nv1 ?? parseNum(m[1]);
    const mark = { first, last: known ? (Array.isArray(e.nv15) ? e.nv15[e.nv15.length - 1] : e.nv15) : null, steps: e.degraus ?? null };
    const value = known ? `~${written(levelValue(first, e.nv15, e.degraus, level))}${m[2]}` : `§${m[1]}${m[2]}`;
    for (const i of findPiece(text, e.trecho)) {
      cuts.set(i, [i + m[0].length, value, mark]);
      for (const k of text.matchAll(MARKER)) {
        if (k.index >= i + m[0].length && (k.index < i + e.trecho.length || k.index === i + m[0].length)) cuts.set(k.index, [k.index + k[0].length, '']);
      }
    }
  }
  for (const m of text.matchAll(TIMES)) {
    const one = parseNum(m[1]);
    if (!cuts.has(m.index)) cuts.set(m.index, [m.index + m[0].length, `~${written(one * level)}`, { first: one, last: one * 15, steps: null }]);
  }
  let out = '';
  let last = 0;
  const marks = [];
  for (const [start, [end, value, mark]] of [...cuts].sort((a, b) => a[0] - b[0])) {
    if (start < last) continue;
    out += text.slice(last, start) + value;
    if (mark) marks.push(mark);
    last = end;
  }
  return { text: out + text.slice(last), marks };
}

const tableRows = (niveis) => Object.entries(niveis ?? {}).map(([label, vals]) => [label, Array.isArray(vals) ? vals : [vals]]);

/** A row that no formula reads: a cost or a cooldown may start with the very number of the damage (Annie's Q: 70). */
const NOT_A_VALUE = /(?:^|\|)(?:Custo|Tempo de Recarga)/;

/** Value of a rank-1 number at another rank, from the first table row starting with it (and a percent sign or not). */
function byRank(rows, value, pct, rank, labelHint, own) {
  if (own) return value;   // it goes by the champion's level, not by the rank
  const match = (row) => {
    if (NOT_A_VALUE.test(row[0])) return false;
    const first = String(row[1][0]);
    return first.includes('%') === pct && Math.abs(parseNum(first) - value) < 1e-6;
  };
  const candidates = rows.filter(match);
  const row = candidates.find(([label]) => labelHint && label.includes(labelHint)) ?? candidates[0];
  if (!row) return value;
  return parseNum(row[1][Math.max(0, Math.min(row[1].length, rank) - 1)]);
}

/**
 * What the seed's `por_posto` says of the number at a place of the text: {value} at the rank (`mais_nv15`: what it still
 * gains with the champion's level), {unknown: true} when only the rank-1 one is known; null when it says nothing.
 */
function seedRank(ranks, text, at, first, rank, level, others) {
  const e = (ranks ?? []).find((x) => text.startsWith(x.trecho, at));
  if (!e) return null;
  if (!e.valores) return { value: first, unknown: !e.fixo };
  // `posto_de`: the rank of another ability (the ultimate) is the one that counts
  const by = e.posto_de ? Math.max(1, others?.[e.posto_de] ?? rank) : rank;
  const i = Math.max(0, Math.min(e.valores.length, by) - 1);
  const more = Array.isArray(e.mais_nv15) ? e.mais_nv15[i] : e.mais_nv15 ?? 0;
  return { value: e.valores[i] + levelValue(0, more, null, level ?? 1), rankOf: e.posto_de ? { slot: e.posto_de, rank: i + 1 } : undefined };
}

/** One formula term -> {kind: 'const', value} | {kind: 'ratio', ratio, stat, bonus, marker}; null when not understood. */
function parseTerm(term) {
  const t = term.trim();
  if (new RegExp(`^${NUM}$`).test(t)) return { kind: 'const', value: parseNum(t), own: /^[~§]/.test(t), unknown: t[0] === '§' };
  const m = t.match(new RegExp(`^(${NUM})%\\s*(?:(?:d[aoe]s?|de)\\s+)?(adicion\\w*\\s*)?\\{(\\w+)\\}\\s*(adicion\\w*)?$`))
    ?? t.match(new RegExp(`^(${NUM})%\\s*(?:d[aoe]s?\\s+)?(adicion\\w*\\s*)?\\{(\\w+)\\}`))
  // "13% da própria Vida máxima{Vida}", "10% máximo{Vida}": the same, in words
    ?? t.match(new RegExp(`^(${NUM})%\\s*(?:da própria Vida máxima|máximo)()\\{(Vida)\\}$`));
  // a % of the target's health ("15%{Vida} máxima do alvo") has no value without a target: the text stays as shown
  if (!m || !MARKER_STAT[m[3]] || /\{nível\}/.test(t) || /do alvo/.test(t)) return null;
  return { kind: 'ratio', ratio: parseNum(m[1]) / 100, marker: m[3], stat: MARKER_STAT[m[3]], bonus: !!(m[2] || m[4]),
    own: /^[~§]/.test(t), unknown: t[0] === '§' };
}

/**
 * Splits a text into parts: plain strings and computed values {shown, original, formula, value}. `stats` = {total, base}
 * by stat code; with null stats nothing is recomputed (the game's text). With a `level`, the numbers of `porNivel` are the
 * level's: {value, level: {first, last, steps}} when known, {value, unknown: true} when only the level-1 one is. `porPosto`
 * has the formula numbers the rank table does not: `unknownRank` marks a value with one only known at rank 1. A % with a
 * formula ("15% de Lentidão (15 + 5%{PdH})") goes by the rank too ({value, byRank: true}), without the part of the stats:
 * the texts write that part in more than one unit. `others` = the ranks of the champion's other abilities by slot ({R: 3}), for
 * a number that goes by one of them ({value, rankOf: {slot, rank}}).
 */
export function computeText(text, niveis, rank, stats, porNivel, level, porPosto, others) {
  const game = String(text ?? '');
  if (!stats) return [game];
  const { text: src, marks } = level ? levelText(game, porNivel, level) : { text: game, marks: [] };
  const rows = tableRows(niveis);
  const re = new RegExp(`(${NUM})(%?)([^()\\d{}]{0,60}?)\\(([^()]*\\{[^()]*)\\)`, 'g');
  const out = [];
  // the plain text between two computed values, with its own numbers by level apart
  let seen = 0;
  const plain = (s) => {
    let at = 0;
    for (const n of s.matchAll(new RegExp(`([~§])(${PLAIN})(%?)`, 'g'))) {
      out.push(s.slice(at, n.index));
      const mark = marks[seen++];
      out.push(n[1] === '~' ? { value: parseNum(n[2]), rest: n[3], level: mark } : { value: parseNum(n[2]), rest: n[3], unknown: true });
      at = n.index + n[0].length;
    }
    out.push(s.slice(at));
  };
  const clean = (s) => s.replace(/[~§]/g, () => { seen++; return ''; });
  let last = 0;
  let m;
  while ((m = re.exec(src))) {
    const [all, num, pct, between, formula] = m;
    const terms = formula.split(' + ');
    const parsed = terms.map(parseTerm);
    const start = m.index + all.length - 1 - formula.length;
    if (pct && terms.length > 1 && !/[~§]/.test(num)) {
      const own = seedRank(porPosto, src, start, parseNum(num), rank, level, others);
      const first = terms[0].replace('%', '').trim();
      const value = own ? own.value : first === num ? byRank(rows, parseNum(num), true, rank) : parseNum(num);
      const unknownRank = !!own?.unknown && rank > 1;
      if (value !== parseNum(num) || unknownRank) {
        plain(src.slice(last, m.index));
        const tail = clean(formula.slice(first.length));
        out.push({ value, original: parseNum(num), rest: `%${between}(${written(value)}${tail})`, byRank: true, unknownRank });
        last = m.index + all.length;
      }
      continue;
    }
    if (pct || formula.includes(' - ') || parsed.some((p) => !p)) continue;
    let value = 0;
    const parts = [];
    let at = start;
    let unknownRank = false;
    let rankOf;
    for (const [i, p] of parsed.entries()) {
      const own = seedRank(porPosto, src, at, p.kind === 'const' ? p.value : p.ratio * 100, rank, level, others);
      at += terms[i].length + 3;
      unknownRank ||= !!own?.unknown && rank > 1;
      rankOf ??= own?.rankOf;
      if (p.kind === 'const') {
        const v = own ? own.value : byRank(rows, p.value, false, rank, null, p.own);
        value += v;
        parts.push(fmt(v));
      } else {
        const ratio = (own ? own.value : byRank(rows, p.ratio * 100, true, rank, p.marker, p.own)) / 100;
        const total = stats.total?.[p.stat] ?? 0;
        const amount = p.bonus ? total - (stats.base?.[p.stat] ?? 0) : total;
        value += ratio * amount;
        parts.push(`${fmt(ratio * 100)}% × ${fmt(amount)} ${p.marker}${p.bonus ? ' adicional' : ''}`);
      }
    }
    plain(src.slice(last, m.index));
    const shown = clean(num + formula);
    out.push({ value, original: parseNum(num), formula: `${parts.join(' + ')} = ${fmt(value)}`,
      rest: `${between}(${shown.slice(num.replace(/[~§]/g, '').length)})`, unknown: parsed.some((p) => p.unknown), unknownRank, rankOf });
    last = m.index + all.length;
  }
  plain(src.slice(last));
  return out;
}

export const fmt = (v) => (Math.abs(v - Math.round(v)) < 0.05 ? String(Math.round(v)) : v.toFixed(1).replace('.', ','));
