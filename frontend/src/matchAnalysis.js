/**
 * The analysis after a match (docs/ao-vivo-analise.md), pure: what the live reader noted while it was played
 * (`game.progress`) joined with the end screens once they are collected (`real` = AfterMatchService). Every number is one
 * the game showed or a count of them; a part whose numbers are not here yet says so instead of guessing.
 */
import { isFinished } from './liveGame.js';

/** The parts, in the order they are worth seeing: the build first, the item and rune numbers before the damage ones. */
export const PARTS = ['build', 'numeros', 'curva', 'dano', 'time', 'destaques'];
/** What each part needs from the end screens. */
const NEEDS = { numeros: (r) => r.numeros?.itens?.length || r.numeros?.runas?.length, dano: (r) => mineOf(r)?.bruto, time: (r) => Object.values(r.jogadores ?? {}).some((p) => p.causou) };
export const ready = (part, real) => (NEEDS[part] ? !!real && !!NEEDS[part](real) : true);
/** The next part worth showing by itself (one with nothing in it is skipped). */
export const nextPart = (part, real) => {
  const k = PARTS.indexOf(part);
  return [...PARTS.slice(k + 1), ...PARTS.slice(0, k + 1)].find((p) => ready(p, real)) ?? part;
};

export const mineOf = (real) => real?.jogadores?.[real.eu] ?? null;
/** How much of the damage that came at a player their defenses stopped (0 to 100); null = one of the two was not read. */
export const stoppedOf = (p) => (p?.bruto && p.sofreu != null ? Math.max(0, 100 * (1 - p.sofreu / p.bruto)) : null);
const sideRows = (real, side) => Object.entries(real?.jogadores ?? {}).filter(([k]) => k.startsWith(side)).map(([k, p]) => ({ k, ...p, barrou: stoppedOf(p) }));
export const teamsOf = (real) => ({ ally: sideRows(real, real?.eu?.[0] ?? 'a'), enemy: sideRows(real, real?.eu?.[0] === 'i' ? 'a' : 'i') });

// ---------------------------------------------------------------- the build

/**
 * What was bought and when: [{ t (s), id, kind: comprou | vendeu, big, seen }], in order. `seen` = not caught as it was
 * bought, so t is only when it was first seen in the shop or on the scoreboard.
 */
export function purchasesOf(progress, champion, byId) {
  const out = [];
  const big = (id) => isFinished(byId.get(id));
  for (const c of progress?.compras ?? []) for (const id of c.itens ?? []) out.push({ t: c.t, id, kind: c.oque, big: big(id), seen: false });
  const caught = new Set(out.filter((x) => x.kind === 'comprou').map((x) => x.id));
  const looks = [
    ...(progress?.loja ?? []).filter((l) => l.campeao == null || l.campeao === champion).map((l) => ({ t: l.t, ids: l.itens })),
    ...(progress?.quadros ?? []).flatMap((q) => [...(q.nos ?? []), ...(q.eles ?? [])].filter((r) => r.campeao === champion).map((r) => ({ t: q.t, ids: r.itens }))),
  ].sort((a, b) => a.t - b.t);
  for (const { t, ids } of looks) {
    for (const id of ids ?? []) {
      if (caught.has(id)) continue;
      caught.add(id);
      out.push({ t, id, kind: 'comprou', big: big(id), seen: true });
    }
  }
  return out.sort((a, b) => a.t - b.t);
}

/** Whether an item goes into another one, directly or not. */
export const goesInto = (id, whole, byId) => (byId?.get(whole)?.components ?? []).some((c) => c.itemId === id || goesInto(id, c.itemId, byId));

/**
 * The plan's items against the ones held at the end: { plan: [{ id, done }], extra: [ids out of the plan], hits }. A step on
 * the way to another item of the plan (the boots before their upgrade) is not counted twice.
 */
export function planVersus(all, finalIds, byId) {
  const planIds = [...new Set(all)].filter((id) => !all.some((x) => goesInto(id, x, byId)));
  const plan = planIds.map((id) => ({ id, done: finalIds.some((x) => x === id || goesInto(id, x, byId)) }));
  return { plan, extra: finalIds.filter((id) => !planIds.some((x) => x === id || goesInto(x, id, byId))), hits: plan.filter((x) => x.done).length };
}

/** The finished items (and boots) at the end: the end screen's when collected, else the last seen. */
export function finalItems(player, real, byName, byId) {
  const read = (mineOf(real)?.itens ?? []).map((i) => byName.get(i.nome)?.id).filter((id) => id != null);
  const ids = read.length ? read : player?.items ?? [];
  const order = player?.items ?? [];
  const at = (id) => (order.includes(id) ? order.indexOf(id) : order.length);
  return ids.filter((id) => isFinished(byId.get(id))).sort((a, b) => at(a) - at(b));
}

// ---------------------------------------------------------------- the curve and its moments

/** The gold difference, ours minus theirs: the points of the end screens' chart, else the scoreboards the user opened. */
export function curveOf(progress, real) {
  const read = (key) => (real?.curvas?.[key] ?? []).map(([s, v]) => ({ m: s / 60, v }));
  if (read('ouro').length > 2) return { source: 'fim', gold: read('ouro'), exp: read('exp') };
  const sum = (rows) => (rows?.length === 5 && rows.every((r) => r.ouro != null) ? rows.reduce((s, r) => s + r.ouro, 0) : null);
  const gold = (progress?.quadros ?? []).map((q) => ({ m: q.t / 60, v: sum(q.nos) == null || sum(q.eles) == null ? null : sum(q.nos) - sum(q.eles) })).filter((p) => p.v != null);
  return { source: gold.length ? 'placar' : null, gold, exp: [] };
}

/** Gold under this is not a lead. */
const LEAD = 500;

/**
 * The moments worth looking at again, by the curve: 'melhor' (the losers' biggest lead), 'subida' (where the winners' climb
 * to their biggest lead starts, with its end and gain), 'virada' (the lead changes hands for good), 'salto' (the biggest
 * minute) and 'pico' (the biggest lead). [{ kind, m, to, v, ours }], in time; `ours` = good for the user's side.
 */
export function momentsOf(points, won) {
  if (points.length < 4) return [];
  const s = (won ?? points.at(-1).v >= 0) ? 1 : -1;
  const val = points.map((p) => p.v * s);
  const out = [];
  const add = (kind, i, extra = {}) => out.push({ kind, m: points[i].m, v: Math.abs(points[i].v), ours: (kind === 'melhor' ? -s : s) > 0, ...extra });
  const top = val.indexOf(Math.max(...val));
  const low = val.indexOf(Math.min(...val));
  if (val[low] <= -LEAD) add('melhor', low);
  let from = 0;
  for (let i = 0; i <= top; i++) if (val[i] <= val[from]) from = i;
  if (val[top] - val[from] >= 2 * LEAD && top > from) add('subida', from, { to: points[top].m, v: val[top] - val[from] });
  let turn = -1;
  for (let i = 1; i < val.length; i++) if (val[i - 1] <= 0 && val[i] > 0) turn = i;
  if (turn > 0 && val.slice(0, turn).some((v) => v <= -LEAD) && val.slice(turn).every((v) => v > 0)) add('virada', turn);
  // the biggest minute: against the point a minute before (a short match has a point every half minute)
  const within = (i) => { let k = i - 1; while (k > 0 && points[i].m - points[k].m < 0.99) k--; return val[i] - val[k]; };
  let jump = 1;
  for (let i = 1; i < val.length; i++) if (Math.abs(within(i)) > Math.abs(within(jump))) jump = i;
  const by = within(jump);
  if (Math.abs(by) >= 2 * LEAD) out.push({ kind: 'salto', m: points[jump].m, v: Math.abs(by), ours: by * s > 0 });
  if (val[top] >= LEAD) add('pico', top);
  return out.sort((a, b) => a.m - b.m);
}

/** The user's kills, deaths and assists as they came, and the fights: { mine: [{ t, k, d, a }], fights: [{ t, nos, eles }] }. */
export function eventsOf(progress) {
  const mine = [];
  const bursts = [];
  let kda = null;
  let kills = null;
  for (const p of progress?.pontos ?? []) {
    if (p.kda) {
      if (kda) {
        const [k, d, a] = p.kda.map((v, i) => v - kda[i]);
        if (k || d || a) mine.push({ t: p.t, k, d, a });
      }
      kda = p.kda;
    }
    if (p.abates) {
      const [nos, eles] = kills ? p.abates.map((v, i) => v - kills[i]) : [0, 0];
      const last = bursts.at(-1);
      if (nos || eles) {
        if (last && p.t - last.end <= 25) Object.assign(last, { end: p.t, nos: last.nos + nos, eles: last.eles + eles });
        else bursts.push({ t: p.t, end: p.t, nos, eles });
      }
      kills = p.abates;
    }
  }
  return { mine, fights: bursts.filter((b) => b.nos + b.eles >= 3).map(({ t, nos, eles }) => ({ t, nos, eles })) };
}

// ---------------------------------------------------------------- the damage

/** What came at the user: { raw, taken, stopped, share (0-1), by: [{ campeao, valor, fisico, magico, verdadeiro }] }; null = not read. */
export function sufferedOf(real) {
  const p = mineOf(real);
  if (!p?.bruto || p.sofreu == null) return null;
  return { raw: p.bruto, taken: p.sofreu, stopped: Math.max(0, p.bruto - p.sofreu), share: Math.max(0, 1 - p.sofreu / p.bruto), by: [...(p.por ?? [])].sort((a, b) => b.valor - a.valor) };
}

export const TYPES = ['fisico', 'magico', 'verdadeiro'];
/** What the user dealt: { total, tipos: { fisico, magico, verdadeiro } | null, em: [{ campeao, valor, fisico... }] }; null = not read. */
export function dealtOf(real) {
  const p = mineOf(real);
  if (!p?.causou) return null;
  return { total: p.causou, tipos: p.tipos ?? null, em: p.tipos ? [...(p.em ?? [])].sort((a, b) => b.valor - a.valor) : [] };
}

/**
 * What the items gathered, by the number over their icons: Map of id -> { valor, certo }. The end screens' when collected,
 * else the last one read during the match (`certo` false = at least that: the thousand may not be on the screen).
 */
export function stacksOf(progress, real, byName) {
  const out = new Map();
  for (const x of progress?.acumulos ?? []) out.set(x.item, { valor: x.valor, certo: x.certo });
  for (const i of mineOf(real)?.itens ?? []) if (i.acumulos != null && byName?.get(i.nome)) out.set(byName.get(i.nome).id, { valor: i.acumulos, certo: true });
  return out;
}

/** The ten side by side: { measure: biggest } and each player's own; `participacao` is a percentage. */
export const MEASURES = ['causou', 'bruto', 'sofreu', 'barrou', 'ouro', 'participacao'];
/** The measures that are a percentage. */
export const PERCENT = ['barrou', 'participacao'];
export const topsOf = (real) => Object.fromEntries(MEASURES.map((k) => [k, Math.max(1, ...[...sideRows(real, 'a'), ...sideRows(real, 'i')].map((p) => p[k] ?? 0))]));

/** The cards of the user's items and runes: what the game counted, then what the item's stats did by estimate; one with neither is left out. */
export function numberCards(real) {
  const { itens = [], runas = [], estimativas = {} } = real?.numeros ?? {};
  const card = (kind) => (x) => ({ kind, nome: x.nome, linhas: x.numeros.map((v, k) => ({ v, label: x.rotulos?.[k] ?? null })).filter((l) => l.v != null), estimativas: kind === 'i' ? estimativas[x.nome] ?? [] : [] });
  return [...itens.map(card('i')), ...runas.map(card('r'))].filter((c) => c.linhas.length || c.estimativas.length);
}

// ---------------------------------------------------------------- the highlights

const share = (rows, key, own) => {
  const all = rows.reduce((s, p) => s + (p[key] ?? 0), 0);
  return all > 0 && own?.[key] != null ? own[key] / all : null;
};
const pct = (v) => Math.round(v * 100);

/**
 * What the match says of the user, the strongest first: [{ k, vars, champion?, itemName? }]. `k` is a text's key; each is a
 * number of the match said in words, never advice.
 */
export function highlightsOf({ real, versus, moments, events }) {
  const out = [];
  const me = mineOf(real);
  const { ally } = teamsOf(real);
  const hit = sufferedOf(real);
  if (versus?.plan.length) out.push({ k: versus.hits === versus.plan.length ? 'plano.tudo' : 'plano', vars: { n: versus.hits, m: versus.plan.length } });
  if (hit) {
    out.push({ k: 'parou', vars: { bruto: hit.raw, passou: hit.taken, p: pct(hit.share) } });
    const first = hit.by[0];
    if (first) out.push({ k: 'bateu', champion: first.campeao, vars: { name: first.campeao, p: pct(first.valor / hit.by.reduce((s, x) => s + x.valor, 0)) } });
  }
  const front = me && share(ally, 'bruto', me);
  if (front != null && front >= 0.25) out.push({ k: 'frente', vars: { p: pct(front) } });
  const dealt = me && share(ally, 'causou', me);
  const gold = me && share(ally, 'ouro', me);
  if (dealt != null && gold != null) out.push({ k: dealt >= gold ? 'rendeu' : 'dano', vars: { p: pct(dealt), g: pct(gold) } });
  if (me?.participacao != null) {
    const place = 1 + ally.filter((p) => (p.participacao ?? 0) > me.participacao).length;
    out.push({ k: place === 1 ? 'participou.mais' : 'participou', vars: { p: Math.round(me.participacao), n: place } });
  }
  const best = bestNumber(real);
  if (best) out.push({ k: `item.${best.tipo}`, itemName: best.nome, vars: { item: best.nome, n: best.valor } });
  const turn = moments?.find((m) => m.kind === 'virada');
  if (turn) out.push({ k: turn.ours ? 'virou' : 'viraram', vars: { m: Math.floor(turn.m) } });
  const fight = [...(events?.fights ?? [])].sort((a, b) => Math.abs(b.nos - b.eles) - Math.abs(a.nos - a.eles))[0];
  if (fight && fight.nos !== fight.eles) out.push({ k: fight.nos > fight.eles ? 'luta.boa' : 'luta.ruim', vars: { a: fight.nos, b: fight.eles, m: Math.floor(fight.t / 60) } });
  return out;
}

/** The item of the user with the biggest amount of damage, healing or damage stopped, as the game counted it. */
function bestNumber(real) {
  let best = null;
  for (const i of real?.numeros?.itens ?? []) {
    i.numeros.forEach((v, k) => {
      const label = i.rotulos?.[k];
      if (v != null && !label?.unidade && ['dano', 'cura', 'escudo', 'mitigado'].includes(label?.tipo) && (!best || v > best.valor)) best = { nome: i.nome, tipo: label.tipo, valor: v };
    });
  }
  return best;
}
