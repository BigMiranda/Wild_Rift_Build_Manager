import { useEffect, useState } from 'react';
import { CAIXA, PUBLIC } from './publicMode.js';
import { PLACES, makeHash as hashOf, readAddress } from './routes.js';

/**
 * A hand-written hash router over the places of routes.js: `#/<place>/<screen>?key=value`. The browser's back button
 * walks the hashes, and a link opens a screen directly with its build and minute (`#/build/numeros?build=12&min=15`).
 */
export const ROUTES = CAIXA ? PLACES.caixa : PUBLIC ? PLACES.publico : PLACES.local;
export const SUPERS = Object.keys(ROUTES);

export const parseHash = (hash) => readAddress(hash, ROUTES);

/** The hash of a path, an old one as the address that took its place. */
export function makeHash(path, params) {
  const r = readAddress(path, ROUTES);
  return hashOf(r.path, { ...r.params, ...params });
}

const LAST_KEY = 'ornn-planner-route';

/** Goes to a path (new history entry), keeping the params given; `replace` changes the current entry instead. */
export function navigate(path, params, { replace = false } = {}) {
  const hash = makeHash(path, params);
  if (window.location.hash === hash) return;
  if (replace) window.history.replaceState(null, '', hash);
  else window.location.hash = hash;
  if (replace) window.dispatchEvent(new HashChangeEvent('hashchange'));
}

const BACK_KEY = 'ornn-planner-back';

/** Where "← voltar" leads (the screen a cross-screen link left), or null. */
export function backTarget() {
  try {
    return JSON.parse(sessionStorage.getItem(BACK_KEY) ?? 'null');
  } catch {
    return null;
  }
}

/** Forgets the way back. */
export function clearBack() {
  try {
    sessionStorage.removeItem(BACK_KEY);
  } catch {
    /* nothing kept */
  }
  window.dispatchEvent(new Event('ornn-back'));
}

/**
 * Rodada 29, part 7: a link that crosses to another screen (a match opened in the Arena, a match opened from the
 * calibration) remembers where it came from, so the bar shows "← voltar: <label>" until the user goes back or closes it.
 */
export function navigateFrom(path, params, label) {
  try {
    sessionStorage.setItem(BACK_KEY, JSON.stringify({ hash: window.location.hash, label }));
  } catch {
    /* no way back */
  }
  window.dispatchEvent(new Event('ornn-back'));
  navigate(path, params);
}

/**
 * A click that the browser should handle itself: Ctrl / Cmd / Shift / Alt or a button other than the left one (a new
 * tab or window, a download). Route links let those through and take only the plain click.
 */
export function wantsNewTab(e) {
  return e.ctrlKey || e.metaKey || e.shiftKey || e.altKey || (e.button != null && e.button !== 0);
}

/** Opens a route in a new tab (a clickable row, which cannot be an <a>, on Ctrl / middle click). */
export function openInNewTab(path, params) {
  window.open(`${window.location.pathname}${window.location.search}${makeHash(path, params)}`, '_blank', 'noopener');
}

const SCROLL_KEY = 'ornn-planner-scroll';
let scrollHash = null;
let scrollPositions = null;

const positions = () => {
  if (!scrollPositions) {
    try {
      scrollPositions = JSON.parse(sessionStorage.getItem(SCROLL_KEY) ?? '{}') ?? {};
    } catch {
      scrollPositions = {};
    }
  }
  return scrollPositions;
};

/**
 * Each screen keeps its own scroll: leaving a path remembers where the page was, coming back to it (the back button,
 * "← voltar", its tab) scrolls there again; a path never seen opens at the top. The screens stay mounted, so their
 * height is there at once; a screen still loading gets a few frames to grow tall enough.
 */
function followScroll(hash) {
  const all = positions();
  if (scrollHash != null && scrollHash !== hash) all[scrollHash] = window.scrollY;
  const changed = scrollHash != null && scrollHash !== hash;
  scrollHash = hash;
  try {
    sessionStorage.setItem(SCROLL_KEY, JSON.stringify(all));
  } catch {
    /* this tab only */
  }
  if (!changed) return;
  const top = all[hash] ?? 0;
  let tries = 0;
  let stop = false;
  // the user scrolling meanwhile wins
  const quit = () => { stop = true; };
  const events = ['wheel', 'touchstart', 'keydown', 'mousedown'];
  events.forEach((ev) => window.addEventListener(ev, quit, { once: true, passive: true }));
  const go = () => {
    if (!stop) window.scrollTo(0, top);
    if (!stop && Math.abs(window.scrollY - top) > 2 && ++tries < 60) requestAnimationFrame(go);
    else events.forEach((ev) => window.removeEventListener(ev, quit));
  };
  requestAnimationFrame(go);
}

/** The current route, following the hash; the last one is remembered so a bare reload opens where it was. */
export function useRoute() {
  const [route, setRoute] = useState(() => {
    let h = window.location.hash;
    if (!h || h === '#' || h === '#/') {
      try {
        h = localStorage.getItem(LAST_KEY) ?? '';
      } catch {
        h = '';
      }
      if (h) window.history.replaceState(null, '', h.startsWith('#') ? h : `#${h}`);
    }
    return parseHash(h);
  });
  useEffect(() => {
    // the scroll is ours (followScroll): the browser's own restoring would land before the screen is shown
    if ('scrollRestoration' in window.history) window.history.scrollRestoration = 'manual';
    const on = () => {
      const r = parseHash(window.location.hash);
      // an old link (#arena) or an unknown one: show the canonical hash
      const canonical = makeHash(r.path, r.params);
      if (window.location.hash !== canonical) window.history.replaceState(null, '', canonical);
      // by path: a params change (another build, the minute) stays where it is
      followScroll(r.path);
      setRoute(r);
      try {
        localStorage.setItem(LAST_KEY, canonical);
      } catch {
        /* session only */
      }
    };
    on();
    window.addEventListener('hashchange', on);
    return () => window.removeEventListener('hashchange', on);
  }, []);
  return route;
}
