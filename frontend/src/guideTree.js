/**
 * The guide as a tree on the screen (pure; tested by `npm test`). The saved model stays the backend's
 * (arena/guide/Guide.java): a list of nodes, a condition with two branches, and what comes after a condition is bought on
 * both. The tree reads it as **forks**: conditions on the same subject chained by their "não" side are one fork with
 * several ways ("adversário de rota": mago / lutador / nos outros casos), and one way of each fork is being followed.
 */

let seq = 0;
export const newId = () => `n${Date.now().toString(36)}${(seq++).toString(36)}`;

/** What a condition is about: a fork only joins conditions of one subject. */
export const SUBJECTS = {
  proposito: ['proposito'],
  estilo: ['estilo'],
  adversario: ['adversario_rota', 'adversario_subclasse', 'adversario_mecanica', 'adversario_perfil', 'adversario_campeao', 'grupo'],
  inimigos: ['inimigos_classe', 'inimigos_subclasse', 'inimigos_dano', 'inimigos_mecanica', 'inimigos_perfil', 'inimigos_arquetipo', 'item_adversario',
    'inimigos_campeao', 'inimigos_grupo'],
  aliados: ['aliados_classe', 'aliados_subclasse', 'aliados_dano', 'aliados_mecanica', 'aliado_campeao', 'aliados_grupo'],
  momento: ['ouro', 'minuto'],
  rota: ['rota'],
};
export const subjectOf = (c) => Object.keys(SUBJECTS).find((k) => SUBJECTS[k].includes(c?.type)) ?? 'outro';

export const newCondition = (cond, then = [], otherwise = []) => ({ id: newId(), kind: 'condicao', cond: { op: '>=', ...cond }, then, otherwise });
export const newStep = (itemId, decision = 'item', extra = {}) => ({ id: newId(), kind: 'decisao', decision, itemId, ...extra });

export const isCond = (n) => n?.kind === 'condicao';
/** Whether a step buys something (the runes and the play instructions do not). */
export const isPurchase = (n) => !isCond(n) && (n.itemId != null || n.decision === 'build');
/** Rodada 38: whether a step sets the loadout (runes or spells). */
export const isLoadout = (n) => !isCond(n) && (n?.decision === 'runas' || n?.decision === 'feiticos');

/**
 * Rodada 38: where a decision "depois" goes in a list: after its leading runes, spells and play instructions, before its
 * first purchase or fork. The last runes / spells on a path win, so a decision put there refines what the list set.
 */
export const afterLoadout = (list) => {
  const i = (list ?? []).findIndex((n) => isCond(n) || isPurchase(n));
  return i < 0 ? (list ?? []).length : i;
};

/** Rodada 38: the page and spells a path ends with (its last runes / spells steps; null = the build's own). */
export function loadoutOn(steps) {
  let page = null;
  let spells = null;
  (steps ?? []).forEach((n) => {
    if (n.decision === 'runas' && n.runePage) page = n.runePage;
    if (n.decision === 'feiticos' && n.spells?.length) spells = n.spells;
  });
  return { page, spells };
}

/**
 * Rodada 38: the old pre-match block (`pre_partida`) as the top of the tree (mirror of Guide.absorbPre): each line with a
 * condition is a condition whose "sim" side sets its runes and spells and whose "não" side goes on to the next line; the
 * line without a condition (the first one) is the last "não"; what the tree had comes after. Ids from the line's place.
 */
export function absorbPre(nodes, block) {
  const rest = [...(nodes ?? [])];
  if (!block?.length) return rest;
  const top = [];
  let into = top;
  for (let i = 0; i < block.length; i++) {
    const p = block[i];
    if (!p) continue;
    const id = `pre${i + 1}`;
    const steps = [];
    if (p.runePage) steps.push({ id: `${id}r`, kind: 'decisao', decision: 'runas', runePage: p.runePage, note: p.note ?? null });
    if (p.spells?.length) steps.push({ id: `${id}f`, kind: 'decisao', decision: 'feiticos', spells: [...p.spells], note: p.runePage ? null : p.note ?? null });
    if (!p.cond) {
      into.push(...steps);
      break;
    }
    const c = { id, kind: 'condicao', cond: p.cond, then: steps, otherwise: [] };
    into.push(c);
    into = c.otherwise;
  }
  return [...top, ...rest];
}

/** The gold of an order of purchases: a component already bought is discounted from the item that uses it. */
export function goldOf(ids, itemsById) {
  const held = [];
  const missing = (id) => {
    const it = itemsById.get(id);
    const parts = (it?.components ?? []).flatMap((c) => Array(c.quantity ?? 1).fill(c.itemId));
    return (it?.cost ?? 0) - parts.reduce((sum, p) => {
      const i = held.indexOf(p);
      if (i >= 0) held.splice(i, 1);
      const cost = itemsById.get(p)?.cost ?? 0;
      return sum + (i >= 0 ? cost : cost - missing(p));
    }, 0);
  };
  return ids.reduce((sum, id) => { const g = missing(id); held.push(id); return sum + g; }, 0);
}

/** Ids for the nodes that came without one (a suggestion's), and fresh ones for a copy. */
export function withIds(nodes, fresh = false) {
  return (nodes ?? []).map((n) => {
    const out = { ...n, id: fresh || !n.id ? newId() : n.id };
    if (isCond(n)) {
      out.then = withIds(n.then, fresh);
      out.otherwise = withIds(n.otherwise, fresh);
    }
    return out;
  });
}

// ---------------------------------------------------------------- editing (every function gives a new tree)

/** The address of a list: null = the trunk, { id, side } = one side of a condition. */
export function listOf(nodes, addr) {
  if (!addr) return nodes;
  const n = findNode(nodes, addr.id);
  return n ? n[addr.side] ?? [] : null;
}

export function findNode(nodes, id) {
  for (const n of nodes ?? []) {
    if (n.id === id) return n;
    if (isCond(n)) {
      const x = findNode(n.then, id) ?? findNode(n.otherwise, id);
      if (x) return x;
    }
  }
  return null;
}

/** Where a node is: { addr, index } (null when it is not in the tree). */
export function placeOf(nodes, id, addr = null) {
  const index = (nodes ?? []).findIndex((n) => n.id === id);
  if (index >= 0) return { addr, index };
  for (const n of nodes ?? []) {
    if (!isCond(n)) continue;
    const p = placeOf(n.then, id, { id: n.id, side: 'then' }) ?? placeOf(n.otherwise, id, { id: n.id, side: 'otherwise' });
    if (p) return p;
  }
  return null;
}

export function editList(nodes, addr, fn) {
  if (!addr) return fn(nodes);
  return updateNode(nodes, addr.id, (n) => ({ ...n, [addr.side]: fn(n[addr.side] ?? []) }));
}

export function updateNode(nodes, id, fn) {
  return (nodes ?? []).map((n) => {
    if (n.id === id) return fn(n);
    return isCond(n) ? { ...n, then: updateNode(n.then, id, fn), otherwise: updateNode(n.otherwise, id, fn) } : n;
  });
}

const splice = (nodes, id, fn) => {
  const p = placeOf(nodes, id);
  return p ? editList(nodes, p.addr, (l) => [...l.slice(0, p.index), ...fn(l[p.index], l.slice(p.index + 1))]) : nodes;
};

export const insertAt = (nodes, addr, index, node) => editList(nodes, addr, (l) => [...l.slice(0, index), node, ...l.slice(index)]);

export const removeStep = (nodes, id) => splice(nodes, id, (_, rest) => rest);

/** A step one place up (-1) or down (+1) in its own list. */
export function moveStep(nodes, id, by) {
  const p = placeOf(nodes, id);
  if (!p) return nodes;
  return editList(nodes, p.addr, (l) => {
    const to = p.index + by;
    if (to < 0 || to >= l.length) return l;
    const out = [...l];
    [out[p.index], out[to]] = [out[to], out[p.index]];
    return out;
  });
}

/**
 * "Variar" a step: it becomes the default way of a fork, and `cond` opens another, empty. `rest` takes everything from
 * the step on (the two ways part for good; the new one starts as a copy of what comes after the step).
 */
export function varyStep(nodes, id, cond, rest = false) {
  const made = newCondition(cond);
  return {
    id: made.id,
    nodes: splice(nodes, id, (n, after) => (rest
      ? [{ ...made, then: withIds(after, true), otherwise: [n, ...after] }]
      : [{ ...made, otherwise: [n] }, ...after])),
  };
}

/** The conditions of the fork that starts at a node: itself and the same-subject ones chained by the "não" side. */
export function chainOf(node) {
  const out = [node];
  const subject = subjectOf(node.cond);
  let n = node;
  while (n.otherwise?.length === 1 && isCond(n.otherwise[0]) && subjectOf(n.otherwise[0].cond) === subject) {
    n = n.otherwise[0];
    out.push(n);
  }
  return out;
}

/** One more way for the fork that starts at `forkId`, before its default. */
export function addWay(nodes, forkId, cond) {
  const fork = findNode(nodes, forkId);
  if (!fork) return { nodes, id: null };
  const last = chainOf(fork).at(-1);
  const made = newCondition(cond, [], last.otherwise ?? []);
  return { id: made.id, nodes: updateNode(nodes, last.id, (n) => ({ ...n, otherwise: [made] })) };
}

/** A way taken out, with its steps; the others stay (the last one out leaves only the default, back in the trunk). */
export const removeWay = (nodes, condId) => splice(nodes, condId, (n, rest) => [...(n.otherwise ?? []), ...rest]);

/** The fork undone: only its default way stays. */
export function removeFork(nodes, forkId) {
  const fork = findNode(nodes, forkId);
  return fork ? splice(nodes, forkId, (_, rest) => [...(chainOf(fork).at(-1).otherwise ?? []), ...rest]) : nodes;
}

// ---------------------------------------------------------------- the way being followed

/**
 * The way followed in a fork: a condition's id, or 'else'. `choice` is fork id -> way. Without a choice the default is
 * followed, as the reading does when nothing holds; a purpose is always some purpose, so there it is the first.
 */
export function wayOf(fork, choice) {
  const chain = chainOf(fork);
  const c = choice?.[fork.id];
  if (c === 'else' || chain.some((n) => n.id === c)) return c;
  return subjectOf(fork.cond) === 'proposito' ? fork.id : 'else';
}

const listOfWay = (chain, way) => (way === 'else' ? chain.at(-1).otherwise : chain.find((n) => n.id === way).then) ?? [];

/** The decisions on the followed path, in order, and the conditions taken on it. */
export function follow(nodes, choice) {
  const steps = [];
  const when = [];
  const walk = (list) => (list ?? []).forEach((n) => {
    if (!isCond(n)) {
      steps.push(n);
      return;
    }
    const chain = chainOf(n);
    const way = wayOf(n, choice);
    if (way !== 'else') when.push(chain.find((x) => x.id === way).cond);
    walk(listOfWay(chain, way));
  });
  walk(nodes);
  return { steps, when };
}

/** The choices that put a way on the path: its own, and the ones of every fork above it. */
export function choicesTo(nodes, forkId, way) {
  const out = { [forkId]: way };
  const search = (list) => (list ?? []).some((n) => {
    if (!isCond(n)) return false;
    if (n.id === forkId) return true;
    const chain = chainOf(n);
    for (const c of chain) {
      if (search(c.then)) {
        out[n.id] = c.id;
        return true;
      }
    }
    if (search(chain.at(-1).otherwise)) {
      out[n.id] = 'else';
      return true;
    }
    return false;
  });
  search(nodes);
  return out;
}

/** The choices of a match: `answers` is condition id -> true / false, without the ones the match does not tell. */
export function choicesOf(nodes, answers) {
  const out = {};
  const walk = (list) => (list ?? []).forEach((n) => {
    if (!isCond(n)) return;
    const chain = chainOf(n);
    const yes = chain.find((c) => answers[c.id] === true);
    if (yes) out[n.id] = yes.id;
    else if (chain.every((c) => answers[c.id] === false)) out[n.id] = 'else';
    chain.forEach((c) => walk(c.then));
    walk(chain.at(-1).otherwise);
  });
  walk(nodes);
  return out;
}

/** How many whole builds a guide holds (its different paths). */
export const countPaths = (nodes) => (nodes ?? []).reduce((p, n) => {
  if (!isCond(n)) return p;
  const chain = chainOf(n);
  return p * (chain.reduce((s, c) => s + countPaths(c.then), 0) + countPaths(chain.at(-1).otherwise));
}, 1);

const countSteps = (nodes) => (nodes ?? []).reduce((s, n) => s + (isCond(n) ? countSteps(n.then) + countSteps(n.otherwise) : 1), 0);

// ---------------------------------------------------------------- the drawing

export const SIZE = { w: 208, step: 46, note: 18, way: 34, head: 26, gap: 40, col: 28, split: 34, merge: 34, tail: 36, line: 30 };

/** How many lines a text takes in a card (an estimate by its length; the card cuts what is over). */
const lines = (text, max) => (text ? Math.min(max, Math.ceil(String(text).length / SIZE.line)) : 0);

/**
 * The places of everything on the canvas, top to bottom: { w, h, boxes, edges }. A box is { kind: 'step' | 'head' |
 * 'way' | 'add' | 'more', ... } centred on x; an edge is { x1, y1, x2, y2, on }. `on` marks what is on the followed
 * path; `order` is a purchase's place in it. `collapsed` holds the ways folded up ("condId" or "forkId:else"),
 * `wayText` writes a way (its length decides its height), `editable` leaves room for the "+" at the ends.
 */
export function layoutTree(nodes, { choice = {}, collapsed = new Set(), wayText = () => '', editable = true } = {}) {
  const boxes = [];
  const edges = [];
  let order = 0;

  const waysOf = (fork) => {
    const chain = chainOf(fork);
    const way = wayOf(fork, choice);
    const ways = chain.map((n) => ({ key: n.id, way: n.id, node: n, list: n.then ?? [], addr: { id: n.id, side: 'then' } }));
    ways.push({ key: `${fork.id}:else`, way: 'else', node: null, list: chain.at(-1).otherwise ?? [], addr: { id: chain.at(-1).id, side: 'otherwise' } });
    return ways.map((w) => ({
      ...w, followed: w.way === way, folded: collapsed.has(w.key),
      h: SIZE.way + (lines(wayText(w.node?.cond ?? null, fork), 2) > 1 ? 16 : 0) + SIZE.note * lines(w.node?.note, 2),
    }));
  };
  const stepHeight = (n) => SIZE.step + (n.note ? 2 + SIZE.note * lines(n.note, 3) : 0);

  const widthOf = (list) => (list ?? []).reduce((w, n) => Math.max(w, isCond(n)
    ? waysOf(n).reduce((s, x) => s + (x.folded ? SIZE.w : widthOf(x.list)) + SIZE.col, -SIZE.col) : SIZE.w), SIZE.w);

  /** Places a list from (cx, y) down; gives where it ends. `joins`: something comes after it, so its end is drawn to it. */
  const place = (list, addr, cx, y0, on, joins) => {
    let y = y0;
    let from = y0;
    const link = (to) => edges.push({ x1: cx, y1: from, x2: cx, y2: to, on });
    list.forEach((n, i) => {
      const top = y + SIZE.gap;
      link(top);
      if (editable) boxes.push({ kind: 'add', key: `${addr?.id ?? 'root'}:${addr?.side ?? ''}:${i}`, x: cx, y: from + (top - from) / 2, addr, index: i, on });
      if (!isCond(n)) {
        const h = stepHeight(n);
        boxes.push({ kind: 'step', key: n.id, x: cx, y: top, w: SIZE.w, h, node: n, on, order: on && isPurchase(n) ? ++order : null, first: i === 0, last: i === list.length - 1 });
        y = top + h;
        from = y;
        return;
      }
      // a fork: its subject, then the ways side by side
      boxes.push({ kind: 'head', key: n.id, x: cx, y: top, w: SIZE.w, h: SIZE.head, node: n, on });
      const ways = waysOf(n);
      const widths = ways.map((w) => (w.folded ? SIZE.w : widthOf(w.list)));
      let left = cx - (widths.reduce((a, b) => a + b, 0) + SIZE.col * (ways.length - 1)) / 2;
      const top2 = top + SIZE.head + SIZE.split;
      const goesOn = joins || i < list.length - 1;
      const ends = ways.map((w, k) => {
        const x = left + widths[k] / 2;
        left += widths[k] + SIZE.col;
        const onWay = on && w.followed;
        edges.push({ x1: cx, y1: top + SIZE.head, x2: x, y2: top2, on: onWay });
        const steps = countSteps(w.list);
        boxes.push({ kind: 'way', key: w.key, x, y: top2, w: SIZE.w, h: w.h, fork: n, way: w.way, node: w.node, on: onWay, followed: w.followed, folded: w.folded, steps, ways: ways.length });
        const bottom = top2 + w.h;
        return { x, on: onWay, y: w.folded ? bottom : place(w.list, w.addr, x, bottom, onWay, goesOn) };
      });
      const low = Math.max(...ends.map((e) => e.y));
      if (goesOn) {
        y = low + SIZE.merge;
        ends.forEach((e) => edges.push({ x1: e.x, y1: e.y, x2: cx, y2: y, on: e.on, join: true, low }));
      } else {
        y = low;
      }
      from = y;
      boxes.push({ kind: 'merge', key: `${n.id}:m`, x: cx, y, on, goesOn });
    });
    const lastFork = list.length > 0 && isCond(list.at(-1));
    if (editable) {
      // the end of the list: a "+" that stays visible (after a fork, "for every case")
      const at = y + SIZE.tail;
      if (!lastFork || joins) edges.push({ x1: cx, y1: from, x2: cx, y2: at, on, faint: !joins });
      boxes.push({ kind: 'add', key: `${addr?.id ?? 'root'}:${addr?.side ?? ''}:end`, x: cx, y: at, addr, index: list.length, on, end: true, all: lastFork, empty: list.length === 0 });
      return at + (joins ? 0 : 14);
    }
    return y;
  };

  const w = widthOf(nodes);
  const h = place(nodes ?? [], null, w / 2, 0, true, false);
  return { w, h, boxes, edges };
}

/** An edge as an SVG path: straight down, or an elbow with round corners (a join turns below the longest way). */
export function edgePath(e, r = 12) {
  const { x1, y1, x2, y2 } = e;
  if (Math.abs(x1 - x2) < 1) return `M${x1} ${y1}V${y2}`;
  const mid = e.join ? Math.max(e.low, y1) + (y2 - Math.max(e.low, y1)) / 2 : (y1 + y2) / 2;
  const dir = x2 > x1 ? 1 : -1;
  const c = Math.max(0, Math.min(r, Math.abs(x2 - x1) / 2, mid - y1, y2 - mid));
  return `M${x1} ${y1}V${mid - c}Q${x1} ${mid} ${x1 + dir * c} ${mid}H${x2 - dir * c}Q${x2} ${mid} ${x2} ${mid + c}V${y2}`;
}
