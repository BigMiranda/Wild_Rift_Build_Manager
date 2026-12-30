/**
 * What the user's own real matches say on the stream (docs/ao-vivo-obs.md), pure: the favorite items beside the ranks and
 * the ticker's sentences. The rows come from the backend (MyMatchesService), one per match, oldest first: { id, data,
 * coleta, campeao, venceu, minutos, itens, bota, runa, acumulos, sofrido, evitado, participacao, inimigos }.
 * Every sentence is a count of what happened, never a promise: comparisons only past what luck alone would do.
 */
/** "Of late": the champion's newest matches the favorites are counted in. */
export const RECENT = 30;
/** The fewest matches a sentence speaks of (a champion, an enemy); an item needs twice that on each side. */
export const FEW = 5;
/** Two matches collected further apart than this are of different collections (accounts are collected one after the other). */
const PAUSE = 2 * 3600 * 1000;

const wins = (rows) => rows.filter((r) => r.venceu).length;
const pct = (a, n) => Math.round((100 * a) / n);
/** [value, how many], the most frequent first; ties keep the order they came in. */
const count = (values) => [...values.reduce((m, v) => m.set(v, (m.get(v) ?? 0) + 1), new Map())].sort((a, b) => b[1] - a[1]);
const median = (v) => [...v].sort((a, b) => a - b)[Math.floor(v.length / 2)];

/** The champions of some matches, the most played first: [[name, matches]]. */
export const championsOf = (rows) => count(rows.map((r) => r.campeao));
/** The champion the user plays most of late. */
export const usualChampion = (rows) => championsOf(rows.slice(-RECENT))[0]?.[0] ?? null;

/** The matches of the newest collection, by when each one was collected. */
export function lastCollection(rows) {
  const dated = rows.filter((r) => r.coleta).map((r) => [Date.parse(r.coleta), r]).sort((a, b) => b[0] - a[0]);
  const cut = dated.findIndex(([at], i) => i > 0 && dated[i - 1][0] - at > PAUSE);
  const last = new Set((cut < 0 ? dated : dated.slice(0, cut)).map(([, r]) => r));
  return rows.filter((r) => last.has(r));
}

/** The matches a choice speaks of: `quais` = 'todas' | 'coleta'; `campeao` = null (the usual one), 'todos' or a name. */
export function chosen(rows, { quais, campeao }) {
  const name = campeao === 'todos' ? null : campeao ?? usualChampion(rows);
  const from = quais === 'coleta' ? lastCollection(rows) : rows;
  return { champion: name, rows: name ? from.filter((r) => r.campeao === name) : from };
}

/**
 * The favorites of late with a champion (null = the usual one): the `size` finished items and the boots that most matches
 * had. Not a build that was played: with six slots hardly any repeats. `groupsOf(id)` = the groups of which only one
 * item can be held, so that the picture is always one the shop allows.
 */
export function favorites(rows, champion, size = 3, groupsOf = () => []) {
  const name = champion ?? usualChampion(rows);
  const mine = rows.filter((r) => r.campeao === name && r.itens.length > 0).slice(-RECENT);
  if (!mine.length) return null;
  const items = [];
  for (const [id] of count(mine.flatMap((r) => r.itens))) {
    const groups = groupsOf(id);
    if (items.length < size && !items.some((x) => groupsOf(x).some((g) => groups.includes(g)))) items.push(id);
  }
  return { champion: name, matches: mine.length, items, boots: count(mine.map((r) => r.bota).filter(Boolean))[0]?.[0] ?? null };
}

/** The values of a number without the misreadings (many times the usual). */
function clean(rows, read, times = 4) {
  const all = rows.map((r) => [read(r), r]).filter(([v]) => v > 0);
  if (all.length < FEW) return [];
  const usual = median(all.map(([v]) => v));
  return all.filter(([v]) => v <= usual * times).map(([v]) => v);
}

const mean = (v) => v.reduce((a, b) => a + b, 0) / v.length;

/** How many standard errors apart the wins with and without something are. */
function apart(a, b) {
  const p = (wins(a) + wins(b)) / (a.length + b.length);
  const e = Math.sqrt(p * (1 - p) * (1 / a.length + 1 / b.length));
  return e > 0 ? (wins(a) / a.length - wins(b) / b.length) / e : 0;
}

/**
 * The sentences: [{ k, ...numbers }], `k` = the text's key (`my.<k>`) and what the user turns off. Those with `item`,
 * `runa` or `inimigo` name something. Empty with fewer than FEW matches.
 */
export function insights(all, choice) {
  const { champion, rows } = chosen(all, choice);
  const n = rows.length;
  if (n < FEW) return [];
  const who = { n, v: wins(rows), d: n - wins(rows), pct: pct(wins(rows), n) };
  const out = [{ k: choice.quais === 'coleta' ? 'saldoColeta' : 'saldo', champion, ...who }];
  if (choice.quais === 'coleta') {
    const before = chosen(all, { ...choice, quais: 'todas' }).rows.filter((r) => !rows.includes(r));
    if (before.length >= 2 * FEW) out.push({ k: 'antes', pct: pct(wins(before), before.length), n: before.length });
  }
  let run = 0;
  let best = 0;
  for (const r of rows) { run = r.venceu ? run + 1 : 0; best = Math.max(best, run); }
  if (run >= 3) out.push({ k: 'seguidas', n: run });
  else if (best >= 4) out.push({ k: 'sequencia', n: best });

  const using = (k, get, extra) => {
    const top = count(rows.flatMap(get).filter(Boolean))[0];
    if (!top || top[1] < FEW) return;
    const had = rows.filter((r) => get(r).includes(top[0]));
    out.push({ k, [extra]: top[0], uso: pct(top[1], n), v: wins(had), d: had.length - wins(had) });
  };
  using('item', (r) => r.itens, 'item');
  using('bota', (r) => [r.bota], 'item');
  using('runa', (r) => [r.runa], 'runa');

  // an item is only said to go with winning when luck alone would seldom do it
  const good = count(rows.flatMap((r) => r.itens)).map(([id]) => {
    const a = rows.filter((r) => r.itens.includes(id));
    const b = rows.filter((r) => !r.itens.includes(id));
    return a.length >= 2 * FEW && b.length >= 2 * FEW ? { id, a, b, z: apart(a, b) } : null;
  }).filter((x) => x && x.z >= 1.96).sort((x, y) => y.z - x.z)[0];
  if (good) out.push({ k: 'itemBom', item: good.id, pct: pct(wins(good.a), good.a.length), sem: pct(wins(good.b), good.b.length), n: good.a.length });

  const foes = count(rows.flatMap((r) => r.inimigos)).filter(([, c]) => c >= FEW).map(([name]) => {
    const a = rows.filter((r) => r.inimigos.includes(name));
    return { inimigo: name, v: wins(a), d: a.length - wins(a), rate: wins(a) / a.length };
  }).sort((a, b) => b.rate - a.rate || b.v - a.v);
  const worst = [...foes].sort((a, b) => a.rate - b.rate || b.d - a.d)[0];
  if (foes[0]?.v > foes[0]?.d) out.push({ k: 'presa', inimigo: foes[0].inimigo, v: foes[0].v, d: foes[0].d });
  if (worst?.d > worst?.v) out.push({ k: 'algoz', inimigo: worst.inimigo, v: worst.v, d: worst.d });

  const took = clean(rows, (r) => r.sofrido);
  if (took.length) out.push({ k: 'sofrido', media: Math.round(mean(took)), max: Math.max(...took) });
  const saved = clean(rows, (r) => r.evitado);
  if (saved.length) out.push({ k: 'evitado', media: Math.round(mean(saved)), max: Math.max(...saved) });
  const part = clean(rows, (r) => r.participacao);
  if (part.length) out.push({ k: 'participacao', pct: Math.round(mean(part)) });
  const stacked = count(rows.flatMap((r) => Object.keys(r.acumulos ?? {})))[0];
  if (stacked) {
    const grown = clean(rows, (r) => r.acumulos?.[stacked[0]], 5);
    if (grown.length) out.push({ k: 'acumulo', item: Number(stacked[0]), media: Math.round(mean(grown)), max: Math.max(...grown) });
  }
  const long = clean(rows, (r) => r.minutos);
  if (long.length) out.push({ k: 'duracao', media: Math.round(mean(long)) });
  return out;
}
