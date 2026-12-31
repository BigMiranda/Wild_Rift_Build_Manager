/**
 * The user's plan for the match being followed (Partidas > Ao vivo), what the OBS page draws. A small guide: the same nodes
 * as a guide's tree (guideTree.js), kept in the match (`game.plan`):
 *   { me: their card on the ally side, nodes, choice: { fork id: way id | 'else' } (the way clicked), auto, from, hidden,
 *     hipoteses: [{ id, nome, nodes }] (loose proposals, with no place in the plan yet) }
 * `auto` = the user has not touched it yet, so it follows the draft (their saved plan for this opponent, else what real
 * players buy). Pure: the screen and the OBS page read the same path from the same match.
 */
import { editList, findNode, isCond, isMoment, isSale, listOf, loadoutOn, moveTo, newCondition, newId, newStep, placeOf, updateNode, withIds } from './guideTree.js';
import { holds } from './guideShape.js';
import { clockSeconds, componentIds, enemyOf, teamKey } from './liveGame.js';

/** What the match itself answers; anything else in a fork waits for a click. */
const KNOWN = new Set(['item_adversario', 'adversario_campeao', 'adversario_rota', 'inimigos_campeao', 'aliado_campeao', 'rota', 'minuto', 'ouro', 'meu_pico']);
/** Told golds win; without them, the finished items' worth only tells who is ahead by a clear margin. */
const CLEAR_LEAD = 1500;

// ---------------------------------------------------------------- the match

const allyOf = (game) => game?.allySide ?? 'azul';
export const cardOf = (likely, side, i) => likely?.[side]?.[i] ?? null;
const laneOf = (game, likely, side, i) => game[teamKey(side)].players[i]?.lane ?? cardOf(likely, side, i)?.lane ?? null;

/** The user's card: { side, index, player, card (likely), lane, opponent: { index, player, card } | null }; null = not told who they are. */
export function meIn(game, likely) {
  const index = game?.plan?.me;
  const side = allyOf(game);
  const player = index == null ? null : game[teamKey(side)].players[index];
  if (!player?.champion) return null;
  const lane = laneOf(game, likely, side, index);
  const foe = enemyOf(side);
  const at = lane ? game[teamKey(foe)].players.findIndex((p, i) => p.champion && laneOf(game, likely, foe, i) === lane) : -1;
  return { side, index, player, card: cardOf(likely, side, index), lane,
    opponent: at < 0 ? null : { side: foe, index: at, player: game[teamKey(foe)].players[at], card: cardOf(likely, foe, at) } };
}

const worth = (ids, byId) => (ids ?? []).reduce((s, id) => s + (byId.get(id)?.cost ?? 0), 0);

/** What the match tells the plan's conditions (guideShape.holds's context) and what the user has bought. */
export function factsOf(game, likely, byId, now = Date.now()) {
  const me = meIn(game, likely);
  if (!me) return null;
  const foe = me.opponent?.player;
  const as = (p) => ({ champion: p.champion, items: p.items ?? [] });
  const told = me.player.gold != null && foe?.gold != null ? me.player.gold - foe.gold : null;
  const byItems = foe && (me.player.items ?? []).length && (foe.items ?? []).length ? worth(me.player.items, byId) - worth(foe.items, byId) : 0;
  return {
    enemies: game[teamKey(enemyOf(me.side))].players.filter((p) => p.champion).map(as),
    laneOpponent: foe ? as(foe) : null,
    allies: game[teamKey(me.side)].players.filter((p, i) => p.champion && i !== me.index).map(as),
    lane: me.lane,
    minute: clockSeconds(game.clock, now) / 60,
    goldDiff: told ?? (Math.abs(byItems) >= CLEAR_LEAD ? byItems : 0),
    level: me.player.level,
    done: (me.player.items ?? []).length,
    mine: me.player.items ?? [],
    parts: me.player.components ?? [],
    recipe: (id) => componentIds(byId.get(id), [...byId.values()]),
  };
}

const told = (cond, facts) => !!cond && !!facts && KNOWN.has(cond.type) && holds(cond, facts);

// ---------------------------------------------------------------- the forks

/**
 * The ways of a fork: every condition linked by the "não" side, whatever it is about ("à frente", "ele faz Liandry"), then
 * the default. (The guide's screen joins only conditions of one subject; the reading is the same.)
 */
export function waysOf(fork) {
  const out = [];
  let n = fork;
  for (;;) {
    out.push({ id: n.id, cond: n.cond, steps: n.then ?? [], addr: { id: n.id, side: 'then' } });
    if (n.otherwise?.length === 1 && isCond(n.otherwise[0])) {
      n = n.otherwise[0];
      continue;
    }
    out.push({ id: 'else', cond: null, steps: n.otherwise ?? [], addr: { id: n.id, side: 'otherwise' } });
    return out;
  }
}

const itemsIn = (nodes) => (nodes ?? []).flatMap((n) => (isCond(n) ? [...itemsIn(n.then), ...itemsIn(n.otherwise)] : n.itemId != null ? [n.itemId] : []));

/**
 * The way a match is on, and why: 'mao' (clicked), 'compra' (the user bought an item only that way has), 'fato' (the match
 * tells its condition) or 'padrao'.
 */
export function wayNow(fork, facts, choice = {}) {
  const ways = waysOf(fork);
  const clicked = ways.find((w) => w.id === choice[fork.id]);
  if (clicked) return { way: clicked, why: 'mao', ways };
  const has = ways.map((w) => new Set(itemsIn(w.steps)));
  const bought = ways.filter((_, k) => (facts?.mine ?? []).some((id) => has[k].has(id) && has.every((s, j) => j === k || !s.has(id))));
  if (bought.length === 1) return { way: bought[0], why: 'compra', ways };
  const fact = ways.find((w) => told(w.cond, facts));
  if (fact) return { way: fact, why: 'fato', ways };
  return { way: ways.at(-1), why: 'padrao', ways };
}

/**
 * The path the match is on: `seq` (steps and forks in order, each { step } or { fork, way, why, ways }), its purchases with
 * what is bought, the next one, and the decision ahead (the first fork nothing was bought after; `now` = before the next
 * purchase).
 */
export function readPlan(nodes, facts, choice = {}) {
  const seq = [];
  const walk = (list) => (list ?? []).forEach((n) => {
    if (!isCond(n)) {
      seq.push({ step: n });
      return;
    }
    const w = wayNow(n, facts, choice);
    seq.push({ fork: n, ...w });
    walk(w.way.steps);
  });
  walk(nodes);
  const mine = facts?.mine ?? [];
  const items = boughtOf(seq.filter((x) => x.step && (x.step.itemId != null || isSale(x.step))).map((x) => x.step), facts);
  const next = items.find((x) => !x.bought) ?? null;
  const at = (id) => seq.findIndex((x) => x.step?.id === id);
  const nextAt = next ? at(next.id) : seq.length;
  const lastBought = Math.max(-1, ...items.filter((x) => x.bought).map((x) => at(x.id)));
  const k = seq.findIndex((x, i) => x.fork && i > lastBought && !onlyLoadout(x.ways));
  return {
    seq, items, next,
    others: mine.filter((id) => !items.some((x) => x.itemId === id)),
    decision: k < 0 ? null : { ...seq[k], now: k < nextAt },
    ...loadoutOn(seq.filter((x) => x.step).map((x) => x.step)),
  };
}

/**
 * What of an order is bought: each thing held answers for one purchase of it, so the same component twice needs two; what
 * went into an item already made, and what was sold on the way to a later purchase, was bought too.
 */
function boughtOf(steps, facts) {
  const out = steps.map((s) => ({ id: s.id, itemId: s.itemId, sells: isSale(s) ? s.sells : null, bought: false }));
  const take = (list, id) => { const k = list.indexOf(id); if (k >= 0) list.splice(k, 1); return k >= 0; };
  // the items made first, each saying its components were bought (from the end: the nearest ones are its own); what is
  // still loose in the bag then answers for the first ones left
  const opened = new Set();
  const answer = (held) => {
    out.forEach((x) => { if (x.itemId != null && !x.bought) x.bought = take(held, x.itemId); });
    for (let i = out.length - 1; i >= 0; i--) if (out[i].bought && !opened.has(i)) { opened.add(i); open(i); }
  };
  const open = (i) => {
    const spent = [...(facts?.recipe?.(out[i].itemId) ?? [])];
    for (let j = i - 1; j >= 0; j--) {
      if (out[j].itemId == null || out[j].bought || !take(spent, out[j].itemId)) continue;
      out[j].bought = true;
      opened.add(j);   // what it was made of is already in the recipe being read
    }
  };
  answer([...(facts?.mine ?? [])]);
  answer([...(facts?.parts ?? [])]);
  out.forEach((x, k) => {
    if (x.sells == null || !out.slice(k + 1).some((y) => y.bought)) return;
    const sold = out.slice(0, k).findLast((y) => y.itemId === x.sells && !y.bought);
    if (sold) sold.bought = true;
  });
  return out.filter((x) => x.itemId != null).map(({ id, itemId, bought }) => ({ id, itemId, bought }));
}

/** A fork that only changes runes and spells is settled before the match. */
const onlyLoadout = (ways) => ways.every((w) => !itemsIn(w.steps).length);

/** The first purchases of a way that the other ways do not start with (what the decision buys). */
export function buysOf(way, max = 3) {
  const out = [];
  const walk = (list) => (list ?? []).forEach((n) => {
    if (out.length >= max) return;
    if (isCond(n)) walk(waysOf(n).at(-1).steps);
    else if (n.itemId != null) out.push(n.itemId);
  });
  walk(way.steps);
  return out;
}

/** The runes and spells on screen: what the user told of the match, else the plan's, else the likely ones. */
export function loadoutNow(me, read) {
  const p = me?.player;
  const page = p?.runes?.keystone ? p.runes : read?.page ?? me?.card?.runePage ?? null;
  const own = p?.runes?.keystone && !(p.runes.primaryRunes ?? []).filter(Boolean).length;
  const whole = own ? [read?.page, me?.card?.runePage].find((x) => x?.keystone === p.runes.keystone) ?? page : page;
  return { page: whole, spells: p?.spells?.length === 2 ? p.spells : read?.spells?.length ? read.spells : me?.card?.spells ?? [] };
}

// ---------------------------------------------------------------- where a plan starts

/** A guide's tree with the forks the draft answers already taken (`answers`: node id -> yes / no). */
export function reduceBy(nodes, answers) {
  return (nodes ?? []).flatMap((n) => {
    if (!isCond(n)) return [n];
    if (answers[n.id] != null) return reduceBy(answers[n.id] ? n.then : n.otherwise, answers);
    return [{ ...n, then: reduceBy(n.then, answers), otherwise: reduceBy(n.otherwise, answers) }];
  });
}

/** The plan with the match's own runes and spells on the path being played: what the screens show is what is kept. */
export function withLoadout(nodes, read, load) {
  return read.seq.reduce((l, { step }) => {
    if (step?.decision === 'runas' && load.page) return updateNode(l, step.id, (n) => ({ ...n, runePage: load.page }));
    if (step?.decision === 'feiticos' && load.spells?.length === 2) return updateNode(l, step.id, (n) => ({ ...n, spells: load.spells }));
    return l;
  }, nodes);
}

/** What real players do, as a plan: the page, the spells and the likely purchases; what the user told of the match wins. */
export function likelyNodes(me) {
  const card = me?.card;
  if (!card) return [];
  const { page, spells } = loadoutNow(me, null);
  return [
    page?.keystone && newStep(null, 'runas', { runePage: page }),
    spells?.length === 2 && newStep(null, 'feiticos', { spells }),
    ...(card.items ?? []).map((i) => newStep(i.itemId)),
  ].filter(Boolean);
}

/** Two trees that say the same: ids apart, and with the empty fields apart too (the server's answer leaves them out). */
export const sameNodes = (a, b) => JSON.stringify(bare(a), noEmpty) === JSON.stringify(bare(b), noEmpty);
const noEmpty = (key, value) => value ?? undefined;
const bare = (nodes) => (nodes ?? []).map(({ id, ...n }) => (n.kind === 'condicao' ? { ...n, then: bare(n.then), otherwise: bare(n.otherwise) } : n));

// ---------------------------------------------------------------- editing

/**
 * "E se…": a fork opened at a place of the plan. What came after it is the default way; the new way starts as a copy of
 * that, to swap what changes. Where a fork already is, it is one more of its ways.
 */
export function addIf(nodes, addr, index, cond) {
  const list = listOf(nodes, addr) ?? [];
  const here = list[index];
  if (isCond(here)) {
    const last = waysOf(here).at(-1);
    const made = newCondition(cond, withIds(last.steps, true), last.steps);
    return { id: made.id, fork: here.id, nodes: updateNode(nodes, last.addr.id, (n) => ({ ...n, otherwise: [made] })) };
  }
  const rest = list.slice(index);
  const made = newCondition(cond, withIds(rest, true), rest);
  return { id: made.id, fork: made.id, nodes: editList(nodes, addr, (l) => [...l.slice(0, index), made]) };
}

/** Another item in a step's place; one that is already in the same list trades places with it (`once`: a component may repeat). */
export function swapItem(nodes, id, itemId, once = true) {
  const p = placeOf(nodes, id);
  return p ? editList(nodes, p.addr, (l) => l.map((n, k) => (k === p.index ? { ...n, itemId }
    : once && !isCond(n) && n.itemId === itemId ? { ...n, itemId: l[p.index].itemId } : n))) : nodes;
}

/** A purchase put in a list; a finished item (`once`) that was later in it comes to here, a component is one more. */
export function putItem(nodes, addr, index, itemId, once = true) {
  return editList(nodes, addr, (l) => [...l.slice(0, index), newStep(itemId), ...l.slice(index).filter((n) => !once || isCond(n) || n.itemId !== itemId)]);
}

/** A purchase dragged to another place of the plan; the list it lands on keeps one of each finished item (`once`). */
export function dragItem(nodes, id, addr, index, once = true) {
  const n = findNode(nodes, id);
  const out = moveTo(nodes, id, addr, index);
  return out === nodes || n.itemId == null || !once ? out : editList(out, addr, (l) => l.filter((x) => isCond(x) || x.id === id || x.itemId !== n.itemId));
}

// ---------------------------------------------------------------- loose proposals ("hipóteses soltas")

/** A proposal with no place yet: a name and a list of purchases. */
export const newLoose = (n, itemIds = []) => ({ id: newId(), nome: `${n}`, nodes: itemIds.map((i) => newStep(i)) });

/** A loose proposal as a way of the plan, before its first purchase: a way with no reason, chosen only by a click. */
export function looseToWay(nodes, loose) {
  const list = nodes ?? [];
  const at = list.findIndex((n) => isCond(n) || n.itemId != null);
  const r = addIf(list, null, at < 0 ? list.length : at, { type: 'hipotese', value: loose.nome });
  return { ...r, nodes: updateNode(r.nodes, r.id, (n) => ({ ...n, then: withIds(loose.nodes, true) })) };
}

/** The other way around: a way's purchases kept apart as a loose proposal. */
export const wayToLoose = (way, nome) => ({ id: newId(), nome, nodes: buysOf(way, 12).map((i) => newStep(i)) });

/** The guide's proposals with the plan's: the same one (by id) is replaced. */
export const mergeLoose = (kept, own) => [...(kept ?? []).filter((x) => !(own ?? []).some((y) => y.id === x.id)), ...(own ?? [])].filter((x) => x.nodes?.length);

/** A way taken out; the last one out leaves only the default. */
export function dropWay(nodes, condId) {
  const p = placeOf(nodes, condId);
  return p ? editList(nodes, p.addr, (l) => [...l.slice(0, p.index), ...(l[p.index].otherwise ?? []), ...l.slice(p.index + 1)]) : nodes;
}

// ---------------------------------------------------------------- the user's guide

/** The way of a guide written for an opponent (adversario_campeao with only that name), or null. */
export function planAgainst(nodes, opponent) {
  if (!opponent || nodes?.length !== 1 || !isCond(nodes[0])) return null;
  const same = (s) => String(s ?? '').trim().toLowerCase() === opponent.trim().toLowerCase();
  return waysOf(nodes[0]).find((w) => w.cond?.type === 'adversario_campeao' && same(w.cond.value)) ?? null;
}

/**
 * The plan kept in the user's guide as the way for this opponent (again = replaced); without an opponent, or in a guide
 * still empty, also what it does "nos outros casos".
 */
export function keepPlan(guideNodes, opponent, planNodes) {
  const plan = withIds(planNodes, true);
  const nodes = guideNodes ?? [];
  if (!opponent) {
    const only = nodes.length === 1 && isCond(nodes[0]) && waysOf(nodes[0]).every((w) => !w.cond || w.cond.type === 'adversario_campeao');
    return only ? updateNode(nodes, waysOf(nodes[0]).at(-1).addr.id, (n) => ({ ...n, otherwise: plan })) : plan;
  }
  const old = planAgainst(nodes, opponent);
  if (old) return updateNode(nodes, old.id, (n) => ({ ...n, then: plan }));
  return [newCondition({ type: 'adversario_campeao', value: opponent }, plan, nodes.length ? nodes : withIds(planNodes, true))];
}

/** A guide's nodes as a plan holds them: purchases, sales, moments, runes, spells and the forks (notes and called builds stay in the guide). */
export const planNodes = (nodes) => closed(simple(nodes));

/** Every fork the last of its list: what came after it goes to the end of each of its ways (the screen shows whole ways). */
function closed(list) {
  const k = list.findIndex(isCond);
  if (k < 0) return list;
  const rest = list.slice(k + 1);
  const into = (n) => ({ ...n, then: closed([...n.then, ...withIds(rest, true)]),
    otherwise: n.otherwise.length === 1 && isCond(n.otherwise[0]) ? [into(n.otherwise[0])] : closed([...n.otherwise, ...withIds(rest, true)]) });
  return [...list.slice(0, k), into(list[k])];
}

function simple(nodes) {
  return (nodes ?? []).flatMap((n) => {
    if (isCond(n)) return [{ id: n.id, kind: n.kind, cond: n.cond, then: simple(n.then), otherwise: simple(n.otherwise) }];
    if (n.decision === 'runas') return n.runePage ? [newStep(null, 'runas', { runePage: n.runePage })] : [];
    if (n.decision === 'feiticos') return n.spells?.length ? [newStep(null, 'feiticos', { spells: n.spells })] : [];
    if (isSale(n) || isMoment(n)) return [n];
    return n.itemId != null ? [{ ...newStep(n.itemId), id: n.id }] : [];
  });
}

/** The items the plan's conditions wait for an enemy to finish. */
export const watchedItems = (nodes) => [...new Set((nodes ?? []).flatMap((n) => (isCond(n)
  ? [...(n.cond?.type === 'item_adversario' && n.cond.itemId != null ? [n.cond.itemId] : []), ...watchedItems(n.then), ...watchedItems(n.otherwise)] : [])))];

// ---------------------------------------------------------------- the OBS page: one address, drawn by the source's size

/** 'faixa' (a long strip), 'coluna' (the strip standing up), 'quadro' (near a square: over the map) or 'tela' (the whole plan). */
export function shapeOf(w, h) {
  const r = w / Math.max(1, h);
  return r >= 2.6 ? 'faixa' : r <= 0.6 ? 'coluna' : r < 1.45 ? 'quadro' : 'tela';
}

/** How many item columns and rows of ways the whole plan takes (each way of a fork is a row of its own). */
export function treeSize(nodes) {
  let cols = 0;
  let rows = 1;
  for (const n of nodes ?? []) {
    if (isCond(n)) {
      const ways = waysOf(n).map((w) => treeSize(w.steps));
      cols += Math.max(1, ...ways.map((w) => w.cols));
      rows = Math.max(rows, ways.reduce((s, w) => s + w.rows, 0));
    } else if (n.itemId != null) cols += 1;
  }
  return { cols, rows };
}
