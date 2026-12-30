/**
 * The match's moments worth seeing again in its video (docs/ao-vivo-estudio.md), pure. The reader sees the clock, so a
 * moment of the match is a second of the video: `zero` = the video's second at the match's 0:00.
 */
/** A moment is seen from this long before it, for this long (s): what is read on the screen comes a little after it happens. */
export const BEFORE = 14;
export const LASTS = 20;
const MOST = 8;

/**
 * The clips of an analysis (`events` = matchAnalysis.eventsOf, `moments` = momentsOf): [{ t (match's s), k: luta | abates |
 * morte | virada, vars }] in time; near ones are one, the one that says more.
 */
export function clipsOf(events, moments) {
  const all = [
    ...(events?.fights ?? []).map((f) => ({ t: f.t, k: 'luta', vars: { a: f.nos, b: f.eles }, worth: 10 + f.nos + f.eles })),
    ...(moments ?? []).filter((m) => m.kind === 'virada').map((m) => ({ t: m.m * 60, k: 'virada', vars: {}, worth: 9 })),
    ...(events?.mine ?? []).filter((x) => x.k > 0).map((x) => ({ t: x.t, k: 'abates', vars: { n: x.k }, worth: 5 + x.k })),
    ...(events?.mine ?? []).filter((x) => x.d > 0 && !x.k).map((x) => ({ t: x.t, k: 'morte', vars: {}, worth: 2 })),
  ].sort((a, b) => b.worth - a.worth);
  const out = [];
  for (const c of all) if (out.length < MOST && !out.some((x) => Math.abs(x.t - c.t) < LASTS)) out.push(c);
  return out.sort((a, b) => a.t - b.t).map(({ worth, ...c }) => c);
}

/** Where a clip starts in the video (s); null = the video does not have it. */
export function startOf(video, t) {
  if (video?.zero == null) return null;
  const at = video.zero + t - BEFORE;
  return at + BEFORE < 0 || at > video.segundos ? null : Math.max(0, at);
}

/** The video of a followed match, the newest when there are two. */
export const videoOf = (videos, game) => (videos ?? []).find((v) => v.jogo === game && v.existe) ?? null;
