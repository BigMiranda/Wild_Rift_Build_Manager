/**
 * When the stream's sounds play in the app too (docs/ao-vivo-obs.md, "Os sons no próprio app"), pure: the same turns as the
 * page's transitions (components/obs/Burn.jsx › useBurn), without drawing anything.
 */
import { COVER, kindFor, TOTAL } from './obsBurn.js';

/** Seconds after which a purchase is no news any more. */
const OLD = 5;

/** Nothing played yet: the screen on air is taken as it is. */
export const newTurn = (shown) => ({ drawn: shown, covered: 0, until: 0 });

/**
 * One look at what is on air (`now` in ms): { turn, kind (the transition that starts now, or null), wait (ms until it is
 * worth looking again, or null) }. While the fire climbs, another change goes under the same fire; after it covered, it waits its turn.
 */
export function lookTurn(turn, shown, now, tipo) {
  if (tipo === 'nao') return { turn: newTurn(shown), kind: null, wait: null };
  if (shown === turn.drawn) return { turn, kind: null, wait: null };
  if (now < turn.covered) return { turn: { ...turn, drawn: shown }, kind: null, wait: null };
  if (now < turn.until) return { turn, kind: null, wait: turn.until - now };
  return { turn: { drawn: shown, covered: now + COVER * 1000, until: now + TOTAL * 1000 }, kind: kindFor(tipo, shown), wait: null };
}

/** Whether a purchase told by the reader is hammered now (`last` = the one before it). */
export const buyRings = (event, last, now) => !!event && event.n !== last && event.oque === 'comprou' && (now - event.em) / 1000 < OLD;

// ---------------------------------------------------------------- this browser's own choice

const KEY = 'aovivo.ouvir';
/** { on, volume (0-100, over the scene's own) } */
export function heardHere() {
  try {
    const s = JSON.parse(localStorage.getItem(KEY) ?? '{}');
    return { on: s.on ?? true, volume: Number.isFinite(s.volume) ? Math.min(100, Math.max(0, s.volume)) : 100 };
  } catch {
    return { on: true, volume: 100 };
  }
}
export function keepHeard(v) {
  try { localStorage.setItem(KEY, JSON.stringify(v)); } catch { /* storage unavailable: until the page is closed */ }
}
