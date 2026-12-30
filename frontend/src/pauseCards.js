/**
 * What the pause tells while it lasts (docs/ao-vivo-estudio.md), pure: a deck of cards from the user's own real matches
 * (myMatches.js' rows) and from every match collected (`report`, StageReportModel). Each card is { k (its texts' key
 * `deck.<k>`), rows, ...numbers }; a row is { item | campeao | rota, valor (what the bar shows, 0-100), extra (numbers of
 * its sentence) }. They count what happened: what may still be luck says so.
 */
import { chosen, FEW } from './myMatches.js';

/** How long each card stays. */
export const CARD_SECONDS = 14;
const ROWS = 5;

const pct = (a, n) => Math.round((100 * a) / n);
const wins = (rows) => rows.filter((r) => r.venceu).length;
const tally = (rows) => ({ n: rows.length, v: wins(rows), d: rows.length - wins(rows), pct: pct(wins(rows), rows.length) });

/** The things most used in some matches, each with how much it is used and how often those matches were won. */
function used(rows, get) {
  const by = new Map();
  rows.forEach((r) => new Set(get(r)).forEach((id) => by.set(id, [...(by.get(id) ?? []), r])));
  return [...by].filter(([, had]) => had.length >= FEW).sort((a, b) => b[1].length - a[1].length).slice(0, ROWS)
    .map(([item, had]) => ({ item, valor: pct(had.length, rows.length), extra: tally(had) }));
}

/** The deck: `campeao` = null (the usual one), 'todos' or a name. */
export function pauseDeck(mine, report, campeao = null) {
  const { champion, rows } = chosen(mine ?? [], { quais: 'todas', campeao });
  const out = [];
  const add = (k, list, more = {}) => { if (list.length) out.push({ k, champion, rows: list, ...more }); };
  const things = (r) => [...r.itens, r.bota].filter(Boolean);
  if (rows.length >= FEW) add('usados', used(rows, things), tally(rows));
  for (const [k, kind] of [['fisica', 'fisica'], ['magica', 'magica'], ['mista', 'mista']]) {
    const a = rows.filter((r) => r.golpes === kind);
    if (a.length >= 2 * FEW) add(k, used(a, things), tally(a));
  }
  const p = (v) => Math.round(100 * v);
  const r = report ?? {};
  add('rotas', (r.rotas?.de ?? []).map((x) => ({ rota: x.rota, valor: p(x.parte), rival: x.rival })), {
    rota: r.rotas?.rota, n: r.rotas?.n,
    ...(r.vida?.certo ? { muita: p(r.vida.muita), pouca: p(r.vida.pouca) } : {}),
  });
  add('fora', (r.fora ?? []).slice(0, ROWS).map((x) => ({ campeao: x.campeao, valor: p(x.parte), extra: { usual: p(x.usual), n: x.n, v: x.v, d: x.n - x.v } })));
  add('itensDano', (r.itensDano ?? []).slice(0, ROWS).map((x) => ({ item: x.id, valor: p(x.mais) * 1, extra: { n: x.n } })), { n: r.partidas });
  const winning = (r.itensVitoria ?? []).slice(0, ROWS);
  add('itensVitoria', winning.map((x) => ({ item: x.id, valor: p(x.venceu), extra: { n: x.n, mais: p(x.mais) } })), { n: r.partidas, sorte: !winning.some((x) => x.certo) });
  const foes = new Map();
  (mine ?? []).forEach((m) => m.inimigos.forEach((name) => foes.set(name, [...(foes.get(name) ?? []), m])));
  add('inimigos', [...foes].filter(([, had]) => had.length >= 2 * FEW).sort((a, b) => b[1].length - a[1].length).slice(0, ROWS)
    .map(([name, had]) => ({ campeao: name, valor: tally(had).pct, extra: tally(had) })));
  return out.map((c) => ({ ...c, rows: c.rows.filter((x) => x.item != null || x.campeao || x.rota) })).filter((c) => c.rows.length);
}

/** The card on now: by the clock, so that the app's preview and OBS show the same one. */
export const cardAt = (deck, now) => (deck.length ? deck[Math.floor(now / 1000 / CARD_SECONDS) % deck.length] : null);
