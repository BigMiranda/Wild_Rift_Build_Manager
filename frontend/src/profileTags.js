/**
 * Rodada 28, part 7: the threat profile tags beside the portraits (`/api/etiquetas-perfil`). A tag is a champion's
 * likeliest style: its lane labels and damage type, its phases and its styles in short. The local app asks for the
 * champions on screen in one batch; the public version and the static site read every tag at once (one file).
 * The pure part (the team summary, the filters) is in profileSummary.js.
 */
import { api } from './api.js';
import { PUBLIC, STATIC } from './publicMode.js';

const cache = new Map();      // champion -> Promise<tag | null>
let all = null;               // Promise<{champion: tag}>
let pending = new Map();      // champion -> resolve
let timer = null;

/** Every tag (the public site's one file; the local app's profiled champions). */
export function loadAllTags() {
  all ??= api.get('/api/etiquetas-perfil').catch(() => ({}));
  return all;
}

function flush() {
  timer = null;
  const batch = pending;
  pending = new Map();
  const names = [...batch.keys()];
  api.get(`/api/etiquetas-perfil?campeoes=${names.map(encodeURIComponent).join(',')}`)
    .then((m) => batch.forEach((resolve, n) => resolve(m?.[n] ?? null)))
    .catch(() => batch.forEach((resolve) => resolve(null)));
}

/** A champion's tag (null with no profile measured), batched with the others asked in the same moment. */
export function loadTag(champion) {
  if (!champion) return Promise.resolve(null);
  if (PUBLIC || STATIC) return loadAllTags().then((m) => m?.[champion] ?? null);
  if (!cache.has(champion)) {
    cache.set(champion, new Promise((resolve) => {
      pending.set(champion, resolve);
      timer ??= setTimeout(flush, 30);
    }));
  }
  return cache.get(champion);
}

export { teamSummary, filterOptions, passes } from './profileSummary.js';
