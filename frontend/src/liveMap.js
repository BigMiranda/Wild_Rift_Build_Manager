/**
 * Rodada 23, part 1: the Rift map of Draft e partida's match stage. Pure helpers: each player's spot and state on the
 * map (kept in the player of the live game: `map: { x, y, hp, flashAt, ultAt }`), and the objectives' clocks.
 */
import { clone, teamKey } from './liveGame.js';

/** The Herald by the Guia do Rift (07/11/2026, objetivos_7_3d.yml › arauto, not modeled in the fights): once, at 6:00, gone at 11:30. */
export const HERALD = { appears: 360, leaves: 690 };

const value = (rules, path, dflt) => {
  let v = rules;
  for (const k of path) v = v?.[k];
  return typeof v === 'number' ? v : (v?.valor ?? dflt);
};

/**
 * The objectives' clocks at second `now`: the next dragon, the Herald and Baron, by the seed's times (/api/arena/rift-rules)
 * and the events told (kind dragao / arauto / barao, at their second `t`). Each: { key, state: 'vivo' | 'espera' |
 * 'fora', at: the second it (re)appears, in: seconds left }.
 */
export function objectiveClocks(game, rules, now) {
  const events = game?.events ?? [];
  const last = (kind) => events.filter((e) => e.kind === kind).reduce((m, e) => Math.max(m, e.t ?? 0), -1);
  const clock = (key, appears, respawn, gone) => {
    const taken = last(key);
    let at = taken < 0 ? appears : respawn == null ? null : taken + respawn;
    if (gone != null && now >= gone && taken < 0) return { key, state: 'fora', at: null, in: null };
    if (at == null) return { key, state: 'fora', at: null, in: null };
    return { key, state: now >= at ? 'vivo' : 'espera', at, in: Math.max(0, at - now) };
  };
  return [
    clock('dragao', value(rules, ['dragao', 'aparece'], 360), value(rules, ['dragao', 'renasce'], 255), null),
    clock('arauto', HERALD.appears, null, HERALD.leaves),
    clock('barao', value(rules, ['barao', 'aparece'], 660), value(rules, ['barao', 'renasce'], 210), null),
  ];
}

/** A player's map state, with defaults (no spot yet, full health, spells ready). */
export const mapOf = (p) => ({ x: null, y: null, hp: 1, flashAt: null, ultAt: null, ...(p?.map ?? {}) });

/** A copy of the game with a player's map state changed by `patch`. */
export function setMap(game, side, index, patch) {
  const out = clone(game);
  const p = out[teamKey(side)].players[index];
  p.map = { ...mapOf(p), ...patch };
  return out;
}

/** Whether a spell used at `at` is still down at `now` (cooldown in seconds); null when it was never marked. */
export const downFor = (at, now, cooldown) => (at == null ? null : Math.max(0, at + cooldown - now));
