import { useEffect, useState } from 'react';
import { PUBLIC } from './publicMode.js';

/**
 * A hand-written hash router: `#/<super>/<sub>?key=value`. The browser's back button walks the hashes, and a link opens
 * a screen directly with its build and minute (`#/relatorios/efetividade?build=12&min=15`).
 */

/** Super tabs and their sub tabs, in the bar's order (the first sub tab is the super tab's default). */
const LOCAL_ROUTES = {
  builds: ['lista'],
  build: ['loja', 'sequencia', 'grafico', 'status', 'comparar-itens', 'comparar-runas', 'runas', 'habilidades', 'guias'],
  relatorios: ['analise', 'campeao', 'efetividade', 'casos-reais', 'estilos', 'vitoria', 'relevancia', 'ouro', 'ranking', 'comparar-builds'],
  simulacoes: ['arena', 'laboratorio', 'partida', 'calculadora', 'descoberta', 'atlas', 'draft'],
  // Rodada 29: the real matches on screens of their own; `#/partidas/12` is the match 12 (route.id)
  partidas: ['lista', 'partida', 'relatorios'],
  admin: ['catalogo', 'fichas', 'efetividade', 'campanhas', 'aprendizado', 'patches', 'sobre'],
};

/**
 * The public version (Rodada 11): no Admin, no training, laboratory, whole match or calculator, no ranking (they run
 * fights the public server does not); the laboratory keeps only "seen under effects"; the discovery shows what was
 * calculated before the export. "Sobre" moves to Builds, next to the guides of the administrator and of the community.
 */
const PUBLIC_ROUTES = {
  builds: ['lista', 'comunidade', 'sobre'],
  build: LOCAL_ROUTES.build,
  relatorios: ['analise', 'campeao', 'efetividade', 'relevancia', 'ouro', 'comparar-builds'],
  simulacoes: ['arena', 'laboratorio', 'descoberta'],
};

export const ROUTES = PUBLIC ? PUBLIC_ROUTES : LOCAL_ROUTES;
export const SUPERS = Object.keys(ROUTES);
export const DEFAULT_PATH = '/build/loja';

/**
 * Where the old screens went: the tab names of the single bar (still sent by `ornn-open-tab` and found in old links
 * such as `#arena`) → the new path.
 */
export const LEGACY = PUBLIC ? {
  planner: '/build/loja',
  arena: '/simulacoes/arena',
} : {
  planner: '/build/loja',
  arena: '/simulacoes/arena',
  match: '/simulacoes/partida',
  effectiveness: '/admin/efetividade',
  calculator: '/simulacoes/calculadora',
  ranking: '/relatorios/ranking',
  admin: '/admin/catalogo',
  about: '/admin/sobre',
};

/** Super tabs whose sub tab may be a number: `#/partidas/12` is the sub tab `partida` of the record 12 (route.id). */
const RECORD_SUB = { partidas: 'partida' };

/**
 * Parses a hash (with or without '#'): { sup, sub, params, path, id }. Unknown paths fall back to the default; a number
 * in place of the sub tab of {@link RECORD_SUB} is the record's id (its path keeps the number).
 */
export function parseHash(hash) {
  let h = (hash ?? '').replace(/^#/, '');
  const [rawPath, query = ''] = h.split('?');
  let path = rawPath;
  if (!path.startsWith('/')) path = LEGACY[path] ?? (path ? `/${path}` : DEFAULT_PATH);
  let [, sup, sub] = path.split('/');
  let id = null;
  if (!ROUTES[sup]) [, sup, sub] = DEFAULT_PATH.split('/');
  if (RECORD_SUB[sup] && /^\d+$/.test(sub ?? '')) {
    id = Number(sub);
    sub = RECORD_SUB[sup];
  }
  if (!ROUTES[sup].includes(sub)) sub = ROUTES[sup][0];
  const params = {};
  for (const part of query.split('&')) {
    if (!part) continue;
    const [k, v = ''] = part.split('=');
    params[decodeURIComponent(k)] = decodeURIComponent(v);
  }
  return { sup, sub, params, id, path: id != null ? `/${sup}/${id}` : `/${sup}/${sub}` };
}

/** The hash of a route: `#/sup/sub?k=v` (null / empty params left out). */
export function makeHash(path, params) {
  const q = Object.entries(params ?? {}).filter(([, v]) => v != null && v !== '')
    .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');
  return `#${path}${q ? `?${q}` : ''}`;
}

const LAST_KEY = 'ornn-planner-route';

/** Goes to a path (new history entry), keeping the params given; `replace` changes the current entry instead. */
export function navigate(path, params, { replace = false } = {}) {
  const resolved = path.startsWith('/') ? path : LEGACY[path] ?? DEFAULT_PATH;
  const hash = makeHash(resolved, params);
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
    const on = () => {
      const r = parseHash(window.location.hash);
      // an old link (#arena) or an unknown one: show the canonical hash
      const canonical = makeHash(r.path, r.params);
      if (window.location.hash !== canonical) window.history.replaceState(null, '', canonical);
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
