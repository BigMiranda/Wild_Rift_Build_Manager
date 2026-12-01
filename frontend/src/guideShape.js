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
  if (a.decision === 'estilo') return (a.note ?? null) === (b.note ?? null);
  if (a.decision === 'build') return (a.buildId ?? null) === (b.buildId ?? null);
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

const key = (steps) => steps.map((n) => `${n.decision}:${n.itemId}:${n.buildId}:${n.runePage?.keystone ?? ''}`).join(',');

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
