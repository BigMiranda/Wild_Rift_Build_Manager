import { useEffect, useState, useSyncExternalStore } from 'react';
import { api } from './api.js';
import { pointAt } from './components/MomentPanels.jsx';

/** The champions' grid and pages, asked once each, and the enemies chosen (the same for the page and the bench). */

let index = null;
const pages = new Map();
const lines = new Map();

const once = (map, key, ask) => {
  if (!map.has(key)) map.set(key, ask().catch((e) => { map.delete(key); throw e; }));
  return map.get(key);
};

export function loadIndex() {
  if (!index) index = api.get('/api/campeoes').catch((e) => { index = null; throw e; });
  return index;
}
export const loadPage = (code) => once(pages, code, () => api.get(`/api/campeoes/${code}`));

/** A classification corrected: the grid and the pages are asked again. */
export function forgetChampions() {
  index = null;
  pages.clear();
}

/** A promise as { value, error }: a new key forgets the last answer. */
export function useLoaded(load, key) {
  const [state, setState] = useState({ key: null });
  useEffect(() => {
    if (key == null) return undefined;
    let live = true;
    load().then((value) => live && setState({ key, value })).catch((error) => live && setState({ key, error }));
    return () => { live = false; };
    // the key says what is asked
  }, [key]);
  return state.key === key ? state : { key };
}
export const useIndex = () => useLoaded(loadIndex, 'index');

/** The timeline of a build (kept by its content). */
export const loadLine = (build) => once(lines, JSON.stringify(build), () => api.post('/api/calculate', build));

// ------------------------------------------------------------------ the enemies

const KEY = 'ornn-planner-inimigos';
export const MAX_ENEMIES = 5;
const listeners = new Set();
let enemies = [];
try {
  enemies = JSON.parse(sessionStorage.getItem(KEY) ?? '[]').slice(0, MAX_ENEMIES);
} catch {
  /* none kept */
}

export function setEnemies(codes) {
  enemies = [...new Set(codes)].slice(0, MAX_ENEMIES);
  try {
    sessionStorage.setItem(KEY, JSON.stringify(enemies));
  } catch {
    /* this screen only */
  }
  listeners.forEach((l) => l());
}

export const toggleEnemy = (code) => setEnemies(enemies.includes(code) ? enemies.filter((c) => c !== code) : [...enemies, code]);

const subscribe = (l) => {
  listeners.add(l);
  return () => listeners.delete(l);
};
/** The codes of the enemies chosen (up to five), kept while the browser tab lives. */
export const useEnemies = () => useSyncExternalStore(subscribe, () => enemies);

/** Each enemy with its first path's stats at the minute (no `total` = no build read): [{ page, total, level }]. */
export function useEnemyStats(codes, minute) {
  const key = codes.join(',');
  const { value } = useLoaded(async () => {
    const all = await Promise.all(codes.map(async (code) => {
      const page = await loadPage(code);
      const build = page.caminhos[0]?.build;
      return { page, line: build ? await loadLine(build) : null };
    }));
    return all;
  }, key || null);
  if (!key || !value) return [];
  return value.map(({ page, line }) => {
    const p = line && pointAt(line.series, minute ?? 15);
    return { page, total: p?.total, level: p?.level };
  });
}
