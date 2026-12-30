/**
 * The championship draft of the one OBS page (docs/ao-vivo-obs.md), pure: picks and bans in a strip at the bottom, and
 * above it a stage that speaks of one pick at a time and of the draft as a whole. What it says of a champion comes from
 * the app's own pages (`facts` = /api/draft/obs › fichas): the most used build, and the swaps that real builds make
 * against enemies like these. An ally's champion not confirmed yet never gets here.
 */
import { adaptPath } from './championPage.js';
import { BLUE, LANES, bannedChampions, enemyOf, likelyLane, teamKey } from './liveGame.js';
import { giveWay } from './obsScene.js';

/** Seconds the last champion told stays on the stage, and each of the others after it. */
export const HOLD = 14;
export const EACH = 9;
const STRIP = 0.3;

/** The strip and the stage in a box, both giving way to the see-through areas (the camera) where they touch them. */
export function stageBoxes(all, areas = []) {
  const h = Math.round(all.h * STRIP);
  return {
    stage: giveWay({ ...all, h: all.h - h }, areas),
    strip: giveWay({ ...all, y: all.y + all.h - h, h }, areas),
  };
}

/** The picks told: { ally: [5], enemy: [5] }, each { side, index, name, lane } or null, in the draft's order. */
export function picksOf(game, likely) {
  const ally = game?.allySide ?? BLUE;
  const of = (side) => [0, 1, 2, 3, 4].map((index) => {
    const p = game?.[teamKey(side)]?.players?.[index];
    return p?.champion ? { side, index, name: p.champion, lane: p.lane ?? likelyLane(likely, side, p.champion) } : null;
  });
  return { ally: of(ally), enemy: of(enemyOf(ally)) };
}

/**
 * Who is on the stage `seconds` after the last champion told: that one for a while, then every pick by turns (the
 * allies' and the enemies' alternating). { pick } or { ban: { side, name } }; null = nobody told yet.
 */
export function onStage(game, picks, seconds) {
  const last = game?.lastPick ?? null;
  const turns = [0, 1, 2, 3, 4].flatMap((i) => [picks.ally[i], picks.enemy[i]]).filter(Boolean);
  const at = last?.kind === 'pick' ? turns.findIndex((p) => p.side === last.side && p.name === last.champion) : -1;
  const banned = last?.kind === 'ban' && bannedChampions(game[teamKey(last.side)]).includes(last.champion);
  if (banned && (seconds < HOLD || !turns.length)) return { ban: { side: last.side, name: last.champion } };
  if (!turns.length) return null;
  const k = seconds < HOLD ? 0 : (at >= 0 ? 1 : 0) + Math.floor((seconds - HOLD) / EACH);
  return { pick: turns[(Math.max(0, at) + k) % turns.length] };
}

/**
 * A pick's builds: { name, origin, builds, usual: [item id], now: [{ id, from }], reasons: [{ rule, n, count, has }], whole
 * (the five opponents are known) }; null = the app knows no build of it.
 */
export function buildsOf(pick, picks, facts) {
  const f = facts?.campeoes?.[pick.name];
  if (!f?.itens?.length) return null;
  const against = picks.ally.some((p) => p === pick) ? picks.enemy : picks.ally;
  const enemies = against.map((p) => p && facts.campeoes[p.name]).filter(Boolean);
  const { items, active } = adaptPath({ itens: f.itens, muda: f.muda ?? [] }, facts.regras ?? [], enemies);
  return {
    name: f.nome, origin: f.origem, builds: f.builds,
    usual: f.itens.map((i) => i.id),
    now: items.map((i) => ({ id: i.id, from: i.from ?? null })),
    reasons: active.map((a) => ({ rule: a.rule, count: a.count, has: a.has.length > 0 && !a.swaps.length })).filter((r) => r.has || items.some((i) => i.rule === r.rule)),
    whole: enemies.length === 5,
  };
}

/** The lanes where somebody is known: [{ lane, ally, enemy }], in the map's order. */
export const duelsOf = (picks) => LANES.map((lane) => ({ lane, ally: picks.ally.find((p) => p?.lane === lane) ?? null, enemy: picks.enemy.find((p) => p?.lane === lane) ?? null }))
  .filter((d) => d.ally || d.enemy);

/** What the two teams are compared by. */
const TRAITS = {
  fisico: (f) => f.dano === 'fisico' || f.dano === 'misto',
  magico: (f) => f.dano === 'magico' || f.dano === 'misto',
  frente: (f) => f.classe === 'Tanque' || (f.tem ?? []).includes('linha_de_frente'),
  cura: (f) => (f.tem ?? []).includes('cura'),
  escudos: (f) => (f.tem ?? []).includes('escudos'),
};

/** The draft as a whole: [{ trait, ally: [names], enemy: [names] }]. */
export function teamsOf(picks, facts) {
  const having = (team, test) => team.filter((p) => p && facts?.campeoes?.[p.name] && test(facts.campeoes[p.name])).map((p) => p.name);
  return Object.entries(TRAITS).map(([trait, test]) => ({ trait, ally: having(picks.ally, test), enemy: having(picks.enemy, test) }));
}

/** The user's own matches with the champion (`me`) or with it on the enemy team; null with fewer than `few`. */
export function recordOf(mine, name, me, few = 5) {
  const rows = (mine ?? []).filter((r) => (me ? r.campeao === name : (r.inimigos ?? []).includes(name)));
  const v = rows.filter((r) => r.venceu).length;
  return rows.length < few ? null : { n: rows.length, v, d: rows.length - v };
}
