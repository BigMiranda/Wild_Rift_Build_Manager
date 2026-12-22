/**
 * Rodada 22, part 3: a guide's tree read as a core and its branches. Mirror of the backend's GuideGraph.shape (the site
 * has no server): every path of the tree ("não" first, so the first path is the core); each other path cut to the piece
 * that differs from the core, leaving after the common start and rejoining where both have the same remaining steps.
 * `describe(cond)` writes a condition (the screen's words); pure.
 */

/** Two decisions that buy the same thing (mirror of Guide.sameStep). */
export function sameStep(a, b) {
  if (!a || !b || (a.decision ?? 'item') !== (b.decision ?? 'item')) return false;
  if (a.decision === 'runas') {
    return !!a.runePage && !!b.runePage && a.runePage.keystone === b.runePage.keystone
      && JSON.stringify(a.runePage.primaryRunes ?? null) === JSON.stringify(b.runePage.primaryRunes ?? null)
      && (a.runePage.secondaryRune ?? null) === (b.runePage.secondaryRune ?? null);
  }
  if (a.decision === 'feiticos') return !!a.spells && JSON.stringify(a.spells) === JSON.stringify(b.spells ?? null);
  if (a.decision === 'estilo') return (a.note ?? null) === (b.note ?? null);
  if (a.decision === 'build') return (a.buildId ?? null) === (b.buildId ?? null);
  if (a.decision === 'saida') return (a.exit ?? null) === (b.exit ?? null);
  // Rodada 39: moments, sales and an edited build's adjustments
  if (a.decision === 'momento') return (a.atMinute ?? null) === (b.atMinute ?? null) && (a.afterMinutes ?? null) === (b.afterMinutes ?? null);
  if (a.decision === 'venda') return (a.sells ?? null) === (b.sells ?? null);
  if (a.decision === 'ajustes') return JSON.stringify(a.setup ?? null) === JSON.stringify(b.setup ?? null);
  return (a.itemId ?? null) === (b.itemId ?? null);
}

/** Every path: { steps, yes: [cond], weight }, "não" first. */
export function walks(nodes) {
  const out = [];
  const expand = (list, i, w) => {
    if (i >= list.length) {
      out.push(w);
      return;
    }
    const n = list[i];
    if (n.kind !== 'condicao') {
      expand(list, i + 1, { ...w, steps: [...w.steps, n] });
      return;
    }
    const f = n.frequency == null ? 0.5 : Math.max(0, Math.min(1, n.frequency));
    const rest = list.slice(i + 1);
    expand([...(n.otherwise ?? []), ...rest], 0, { ...w, weight: w.weight * (1 - f) });
    expand([...(n.then ?? []), ...rest], 0, { ...w, weight: w.weight * f, yes: [...w.yes, n.cond] });
  };
  expand(nodes ?? [], 0, { steps: [], yes: [], weight: 1 });
  return out;
}

const key = (steps) => steps.map((n) => `${n.decision}:${n.itemId}:${n.buildId}:${n.runePage?.keystone ?? ''}:${(n.spells ?? []).join('+')}:${n.sells ?? ''}:${n.atMinute ?? ''}:${n.afterMinutes ?? ''}`).join(',');

/** { core, branches: [{ index, when, at, steps, replaced, rejoin, weight, path }] } */
export function guideShape(nodes, describe = (c) => c?.type ?? '?') {
  const all = walks(nodes);
  if (!all.length) return { core: [], branches: [] };
  const core = all[0].steps;
  const seen = new Map();
  for (const w of all.slice(1)) {
    const p = w.steps;
    let pre = 0;
    while (pre < p.length && pre < core.length && sameStep(p[pre], core[pre])) pre++;
    let suf = 0;
    while (suf < p.length - pre && suf < core.length - pre && sameStep(p[p.length - 1 - suf], core[core.length - 1 - suf])) suf++;
    const own = p.slice(pre, p.length - suf);
    const replaced = core.slice(pre, core.length - suf);
    if (!own.length && !replaced.length) continue;
    const k = `${pre}|${key(own)}|${key(replaced)}`;
    let b = seen.get(k);
    if (!b) {
      b = { index: seen.size, when: [...new Set(w.yes.map(describe))], at: pre, steps: own, replaced, rejoin: suf > 0 ? core.length - suf : null, weight: 0, path: p };
      seen.set(k, b);
    }
    b.weight += w.weight;
  }
  return { core, branches: [...seen.values()] };
}

// ---------------------------------------------------------------- Rodada 28, part 6: the pre-match block

const low = (s) => (s == null ? null : String(s).trim().toLowerCase());
const eq = (a, b) => a != null && b != null && low(a) === low(b);
/** Whether one of a list's entries is in a list separated by commas (mirror of Guide.anyOf). */
const anyOf = (list, csv) => !!list && csv != null && String(csv).split(',').some((w) => list.some((s) => eq(s, w)));

/** Whether a champion has one of the mechanics or attributes (Rodada 39) of a list separated by commas (mirror of Guide.has). */
const has = (e, csv) => anyOf(e.mechanics, csv) || anyOf(e.attributes, csv);

/** The conditions the draft decides (mirror of Guide.DRAFT). */
export const DRAFT = new Set(['inimigos_classe', 'inimigos_dano', 'inimigos_subclasse', 'inimigos_mecanica', 'adversario_rota',
  'adversario_subclasse', 'adversario_mecanica', 'rota', 'estilo', 'adversario_perfil', 'inimigos_perfil', 'aliados_classe',
  'aliados_subclasse', 'aliados_dano', 'aliados_mecanica', 'proposito', 'adversario_campeao', 'inimigos_campeao', 'aliado_campeao',
  'grupo', 'inimigos_grupo', 'aliados_grupo', 'adversario_poder', 'inimigos_poder', 'aliados_poder', 'meu_poder', 'se_demorar']);

/**
 * Whether a condition holds in a context (mirror of Guide.holds). ctx: { enemies: [{ champion, championClass, archetype,
 * subclasses, damage, items, mechanics, profile, power, late }], laneOpponent, me, allies (my team without me), purpose,
 * goldDiff, minute, level, done, style, lane, groups: { key: { campeoes } } }; the enemies' profile
 * is already read (the site has no server to ask).
 */
export function holds(c, ctx) {
  if (!c || !c.type) return false;
  const need = c.count == null ? 1 : c.count;
  const enemies = ctx.enemies ?? [];
  const lo = ctx.laneOpponent;
  const count = (f) => enemies.filter(f).length >= need;
  const mine = (f) => (ctx.allies ?? []).filter(f).length >= need;
  switch (c.type) {
    case 'inimigos_arquetipo': return count((e) => eq(e.archetype, c.value));
    case 'inimigos_classe': return count((e) => eq(e.championClass, c.value));
    case 'inimigos_dano': return count((e) => eq(e.damage, c.value));
    case 'adversario_rota': return !!lo && (eq(lo.champion, c.value) || eq(lo.championClass, c.value));
    case 'ouro': return c.value === 'frente' ? (ctx.goldDiff ?? 0) > 0 : c.value === 'atras' && (ctx.goldDiff ?? 0) < 0;
    case 'minuto': {
      const m = c.number == null ? 0 : c.number;
      return c.op === '<' ? (ctx.minute ?? 0) < m : (ctx.minute ?? 0) >= m;
    }
    case 'item_adversario': return c.itemId != null && enemies.some((e) => (e.items ?? []).includes(c.itemId));
    case 'inimigos_subclasse': return count((e) => anyOf(e.subclasses, c.value));
    case 'adversario_subclasse': return !!lo && anyOf(lo.subclasses, c.value);
    case 'inimigos_mecanica': return count((e) => has(e, c.value));
    case 'adversario_mecanica': return !!lo && has(lo, c.value);
    case 'adversario_perfil': return !!lo && anyOf(lo.profile ?? [], c.value);
    case 'inimigos_perfil': return count((e) => anyOf(e.profile ?? [], c.value));
    case 'aliados_classe': return mine((e) => eq(e.championClass, c.value));
    case 'aliados_subclasse': return mine((e) => anyOf(e.subclasses, c.value));
    case 'aliados_dano': return mine((e) => eq(e.damage, c.value));
    case 'aliados_mecanica': return mine((e) => has(e, c.value));
    // the power timing (PowerCurveCatalog)
    case 'adversario_poder': return !!lo && anyOf(lo.power, c.value);
    case 'inimigos_poder': return count((e) => anyOf(e.power, c.value));
    case 'aliados_poder': return mine((e) => anyOf(e.power, c.value));
    case 'meu_poder': return !!ctx.me && anyOf(ctx.me.power, c.value);
    case 'se_demorar': return eq(whoScales(ctx), c.value);
    case 'meu_pico': return ctx.level != null && ctx.done != null && ctx.level >= (c.number ?? 0) && ctx.done >= (c.count ?? 0);
    case 'proposito': return eq(ctx.purpose, c.value);
    case 'estilo': return eq(ctx.style, c.value);
    case 'rota': return eq(ctx.lane, c.value);
    // Rodada 34, part 2: champions by name and groups of the library
    case 'adversario_campeao': return !!lo && anyOf([lo.champion], c.value);
    case 'inimigos_campeao': return count((e) => anyOf([e.champion], c.value));
    case 'aliado_campeao': return mine((e) => anyOf([e.champion], c.value));
    case 'grupo': return !!lo && inGroup(ctx, c.value, lo.champion);
    case 'inimigos_grupo': return count((e) => inGroup(ctx, c.value, e.champion));
    case 'aliados_grupo': return mine((e) => inGroup(ctx, c.value, e.champion));
    default: return false;
  }
}

const SCALES = 0.25;
/** Who gains if the match goes long: nos | eles | parelho; null with fewer than three measured in a team (mirror of Guide.whoScales). */
export function whoScales(ctx) {
  const mean = (list) => {
    const known = list.filter((e) => e?.late != null);
    return known.length < 3 ? null : known.reduce((a, e) => a + e.late, 0) / known.length;
  };
  const mine = mean([...(ctx.allies ?? []), ...(ctx.me ? [ctx.me] : [])]);
  const theirs = mean(ctx.enemies ?? []);
  if (mine == null || theirs == null) return null;
  return mine - theirs >= SCALES ? 'nos' : mine - theirs <= -SCALES ? 'eles' : 'parelho';
}

/** Whether a champion is in a group of the context (mirror of Guide.inGroup). */
function inGroup(ctx, key, champion) {
  const g = key == null ? null : ctx.groups?.[String(key).trim()];
  return !!g && champion != null && (g.campeoes ?? []).some((x) => eq(x, champion));
}

/** The pre-match line a context takes: the first that holds, a line without a condition always (mirror of Guide.preMatch). */
export function preMatch(block, ctx) {
  for (const p of block ?? []) {
    if (p && (!p.cond || holds(p.cond, ctx))) return p;
  }
  return null;
}

/** The block reduced to a match whose draft is known (mirror of Guide.reducePre); `describe` writes a condition. */
export function reducePre(block, ctx, known = DRAFT, describe = (c) => c?.type ?? '?') {
  const out = [];
  for (const p of block ?? []) {
    if (!p) continue;
    if (!p.cond || (known.has(p.cond.type) && holds(p.cond, ctx))) {
      out.push({ cond: null, runePage: p.runePage ?? null, spells: p.spells ?? null, note: p.note == null && p.cond ? describe(p.cond) : (p.note ?? null) });
      break;
    }
    if (!known.has(p.cond.type)) out.push(p);
  }
  return out;
}

/** The conditions a context can answer (mirror of Guide.known): no allies, no ally conditions; no purpose, none of it. */
export function known(ctx) {
  const out = new Set(DRAFT);
  if (ctx.allies == null) [...out].filter((x) => x.startsWith('aliados_') || x === 'aliado_campeao').forEach((x) => out.delete(x));
  if (ctx.purpose == null) out.delete('proposito');
  if (ctx.me == null) out.delete('meu_poder');
  if (whoScales(ctx) == null) out.delete('se_demorar');
  return out;
}

/** What each condition answers in a context: node id -> yes / no, the unknown ones left out (mirror of Guide.answers). */
export function answers(nodes, ctx, knownSet = known(ctx)) {
  const out = {};
  for (const n of nodes ?? []) {
    if (n?.kind !== 'condicao') continue;
    if (n.id != null && n.cond && knownSet.has(n.cond.type)) out[n.id] = holds(n.cond, ctx);
    Object.assign(out, answers(n.then, ctx, knownSet), answers(n.otherwise, ctx, knownSet));
  }
  return out;
}

/**
 * Rodada 38: the answers of POST /api/guides/respostas without a server (mirror of GuideService.answers): `draft` is
 * that call's ({campeao, adversario, inimigos, aliados, rota, estilo, minuto, ouro, proposito}), `enemyOf(name)` a champion as a
 * guide reads it (GET /api/caixa/inimigos), `groups` the library by key.
 */
export function draftAnswers(nodes, draft, enemyOf, groups) {
  const d = draft ?? {};
  const as = (name) => ({ ...(enemyOf(name) ?? { champion: name, subclasses: [], items: [], mechanics: [] }), champion: name });
  const ctx = { enemies: [], laneOpponent: null, allies: null, purpose: d.proposito ?? null, lane: d.rota ?? null,
    style: d.estilo ?? null, minute: d.minuto ?? 0, goldDiff: d.ouro ?? 0, groups };
  for (const c of d.inimigos ?? []) {
    const e = as(c);
    ctx.enemies.push(e);
    if (c === d.adversario) ctx.laneOpponent = e;
  }
  if (!ctx.laneOpponent && d.adversario != null) ctx.laneOpponent = as(d.adversario);
  if (d.aliados != null) ctx.allies = d.aliados.map(as);
  if (d.campeao != null) ctx.me = as(d.campeao);
  const k = known(ctx);
  if ((d.ouro ?? 0) !== 0) k.add('ouro');
  if ((d.minuto ?? 0) > 0) k.add('minuto');
  if (d.estilo == null) k.delete('estilo');
  if (d.rota == null) k.delete('rota');
  if (!ctx.laneOpponent) [...k].filter((x) => x.startsWith('adversario_')).forEach((x) => k.delete(x));
  if (!ctx.enemies.length) [...k].filter((x) => x.startsWith('inimigos_')).forEach((x) => k.delete(x));
  return answers(nodes, ctx, k);
}
