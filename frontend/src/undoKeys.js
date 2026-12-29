import { useEffect, useRef } from 'react';

/** Who can undo now: { ref, box } of each mounted place (hidden screens stay mounted and are left out). */
const places = new Set();

/** A field where Ctrl+Z belongs to the text being written. */
export const isWriting = (el) => !!el && (/^textarea$/i.test(el.tagName) || !!el.isContentEditable
  || (/^input$/i.test(el.tagName) && !/^(checkbox|radio|range|button|submit|color)$/i.test(el.type)));

/** What a key asks for: 'undo' (Ctrl+Z), 'redo' (Ctrl+Y, Ctrl+Shift+Z) or null. */
export function undoKey(e) {
  if (!(e.ctrlKey || e.metaKey) || e.altKey) return null;
  const k = String(e.key).toLowerCase();
  return k === 'y' || (k === 'z' && e.shiftKey) ? 'redo' : k === 'z' ? 'undo' : null;
}

/** Of the places able to do it, the one changed last. */
export const lastChanged = (list, what) => list.filter((p) => p[what]).reduce((a, b) => (!a || (b.at ?? 0) > (a.at ?? 0) ? b : a), null);

function onKey(e) {
  const what = undoKey(e);
  if (!what || isWriting(e.target)) return;
  const p = lastChanged([...places].filter((x) => x.ref.current?.offsetParent).map((x) => x.box.current), what);
  if (p) { e.preventDefault(); p[what](); }
}

/**
 * Ctrl+Z / Ctrl+Y for a place on the screen: `undo` and `redo` are null while there is nothing to do, `at` is when it was
 * last changed (two places share a screen: the match and the OBS scene; the key goes to the one changed last).
 */
export function useUndoKeys(ref, { undo, redo = null, at }) {
  const box = useRef(null);
  box.current = { undo, redo, at };
  useEffect(() => {
    const p = { ref, box };
    if (!places.size) window.addEventListener('keydown', onKey);
    places.add(p);
    return () => { places.delete(p); if (!places.size) window.removeEventListener('keydown', onKey); };
  }, [ref]);
}

/** A history of states: { past, now, future, at }. Changes in a quick row (a slider, a key held) are one step. */
export const newHistory = (now) => ({ past: [], now, future: [], at: 0 });
export function record(h, next, at, row = 500) {
  if (JSON.stringify(next) === JSON.stringify(h.now)) return h;
  return { past: at - h.at < row && h.past.length ? h.past : [...h.past.slice(-99), h.now], now: next, future: [], at };
}
/** After a step back or forward, the next change is a step of its own however quick it comes. */
export function travel(h, back) {
  const from = back ? h.past : h.future;
  if (!from.length) return h;
  return back
    ? { past: h.past.slice(0, -1), now: h.past[h.past.length - 1], future: [h.now, ...h.future], at: 0 }
    : { past: [...h.past, h.now], now: h.future[0], future: h.future.slice(1), at: 0 };
}
