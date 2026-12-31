/**
 * The match by the clock (docs/ao-vivo-analise.md, "A linha do tempo"), pure: the gold curve with what happened on it. The
 * objectives and the fights are the marks under the game's own end chart (`real.eventos`); the kills of each fight, the
 * purchases and the scoreboards come from the live reader. Times in seconds of the match.
 */
/** How long after an objective its gold is still coming (s): what `gain` measures. */
export const AFTER = 120;
/** The minutes the lanes are compared at. */
export const CHECKS = [5, 10, 15];
/** A scoreboard says how a moment was up to this far from it (s), and things this near are one moment. */
const NEAR_BOARD = 75;
const SAME = 20;
/** The reader sees a kill about 2 s after it; a fight's mark is at its first kill. */
const FIGHT = [-8, 40];

/** The gold difference at a second of the match, between the two points around it; null = out of the curve. */
export function goldAt(gold, t) {
  const k = gold.findIndex((p) => p.t >= t);
  if (k < 0 || t < gold[0].t) return null;
  if (k === 0) return gold[0].v;
  const [a, b] = [gold[k - 1], gold[k]];
  return a.v + ((b.v - a.v) * (t - a.t)) / (b.t - a.t);
}

/** The charts of a stored match (partida_importada.graficos) in the shape of AfterMatchService's `real`. */
export function realOfCharts(charts) {
  const curve = (c) => c?.curva ?? (c?.pontos ?? []).map((v, i) => [Math.max(0, 60 * i - 30), v]).filter((p) => p[1] != null);
  return { curvas: { ouro: curve(charts?.ouro), exp: curve(charts?.exp) }, eventos: charts?.eventos ?? null };
}

/** Every kill the reader saw: [{ t, ours }]. */
function killsOf(progress) {
  const out = [];
  let last = null;
  for (const p of progress?.pontos ?? []) {
    if (!p.abates) continue;
    if (last) p.abates.forEach((v, side) => { for (let k = last[side]; k < v; k++) out.push({ t: p.t, ours: side === 0 }); });
    last = p.abates;
  }
  return out;
}

/** The fights: the game's own marks with the kills counted live, or only these when the end screens are not here. */
function fightsOf(real, progress) {
  const kills = killsOf(progress);
  const fights = (real?.eventos?.lutas ?? []).map((l) => ({ t: l.t, ours: l.lado === 'nos', big: !!l.grande, nos: 0, eles: 0 }));
  if (fights.length) {
    for (const k of kills) {
      const near = fights.filter((f) => k.t - f.t >= FIGHT[0] && k.t - f.t <= FIGHT[1]).sort((a, b) => Math.abs(k.t - a.t) - Math.abs(k.t - b.t))[0];
      if (near) near[k.ours ? 'nos' : 'eles'] += 1;
    }
    return fights;
  }
  for (const k of kills) {
    const last = fights.at(-1);
    const f = last && k.t - last.end <= 25 ? last : { t: k.t, nos: 0, eles: 0 };
    if (f !== last) fights.push(f);
    f.end = k.t;
    f[k.ours ? 'nos' : 'eles'] += 1;
  }
  return fights.map(({ end, ...f }) => ({ ...f, ours: f.nos >= f.eles, big: f.nos + f.eles >= 5 }));
}

/**
 * { end, gold: [{ t, v }], objectives: [{ t, ours, kind, gain }], fights: [{ t, ours, big, nos, eles }] (no kills = not
 * counted), buys (the finished items), boards, checks: [{ t, v }] } of a match; `gain` = how the gold difference moved in the
 * two minutes after it. `curve` = matchAnalysis.curveOf's gold, `buys` = purchasesOf.
 */
export function timelineOf({ curve, buys = [], real, progress }) {
  const gold = curve.map((p) => ({ t: p.m * 60, v: p.v }));
  const last = gold.at(-1)?.t ?? 0;
  const objectives = (real?.eventos?.objetivos ?? []).map((o) => {
    const to = goldAt(gold, o.t + AFTER);
    const from = goldAt(gold, o.t);
    return { t: o.t, ours: o.lado === 'nos', kind: o.oque, gain: to == null || from == null ? null : to - from };
  });
  const fights = fightsOf(real, progress);
  const kept = buys.filter((b) => b.big && b.kind === 'comprou');
  const end = Math.max(60, last, ...objectives.map((o) => o.t), ...fights.map((f) => f.t), ...kept.map((b) => b.t));
  return {
    end, gold, objectives, fights, buys: kept,
    boards: (progress?.quadros ?? []).filter((q) => q.t >= 30 && q.nos?.length && q.eles?.length),
    checks: CHECKS.map((m) => ({ t: m * 60, v: goldAt(gold, m * 60) })).filter((c) => c.v != null),
  };
}

/** What each side took: { ours: { dragao: 2... }, theirs }. */
export function tallyOf(objectives) {
  const out = { ours: {}, theirs: {} };
  for (const o of objectives) out[o.ours ? 'ours' : 'theirs'][o.kind] = (out[o.ours ? 'ours' : 'theirs'][o.kind] ?? 0) + 1;
  return out;
}

/** The moment the mouse is at: the nearest thing that happened within `reach` s, else the second itself. */
export function snap(line, t, reach) {
  const all = [...line.objectives, ...line.fights, ...line.buys].map((x) => x.t);
  const near = all.reduce((best, x) => (Math.abs(x - t) < Math.abs(best - t) ? x : best), Infinity);
  return Math.round(Math.abs(near - t) <= reach ? near : Math.min(line.end, Math.max(0, t)));
}

/** How the match was at a second: { t, gold, gain, objectives, fights, buys, score: [ours, theirs], board (with `off` = how far) }. */
export function momentAt(line, progress, t) {
  const near = (list) => list.filter((x) => Math.abs(x.t - t) <= SAME);
  const board = line.boards.map((b) => ({ ...b, off: b.t - t })).sort((a, b) => Math.abs(a.off) - Math.abs(b.off))[0];
  const gold = goldAt(line.gold, t);
  const later = goldAt(line.gold, t + AFTER);
  return {
    t, gold, gain: gold == null || later == null ? null : later - gold,
    objectives: near(line.objectives), fights: near(line.fights), buys: near(line.buys),
    score: [...(progress?.pontos ?? [])].reverse().find((p) => p.abates && p.t <= t + 3)?.abates ?? null,
    board: board && Math.abs(board.off) <= NEAR_BOARD ? board : null,
  };
}

/** The objective whose two minutes after moved the gold the most for the side that took it; null = none worth saying. */
export function weightiest(objectives, least = 1000) {
  const worth = (o) => (o.ours ? o.gain : -o.gain);
  const top = objectives.filter((o) => o.gain != null).sort((a, b) => worth(b) - worth(a))[0];
  return top && worth(top) >= least ? top : null;
}

/**
 * Marks on one line, moved apart when they would cover each other: [{ ...x, at }] in the same unit as `place(t)`; a pile
 * stays centred on where its marks were.
 */
export function apart(marks, place, width) {
  const groups = [];
  for (const x of marks.map((m) => ({ ...m, at: place(m.t) })).sort((a, b) => a.at - b.at)) {
    let g = { list: [x], from: x.at };
    while (groups.length && groups.at(-1).from + groups.at(-1).list.length * width > g.from) {
      const p = groups.pop();
      const list = [...p.list, ...g.list];
      const middle = list.reduce((s, m) => s + m.at, 0) / list.length;
      g = { list, from: middle - ((list.length - 1) * width) / 2 };
    }
    groups.push(g);
  }
  return groups.flatMap((g) => g.list.map((m, i) => ({ ...m, was: m.at, at: g.from + i * width })));
}
