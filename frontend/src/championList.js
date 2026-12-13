import { api } from './api.js';

/** Champion summaries (code, nome, titulo, recurso, habilidades, efeitos), loaded once. */
let cache = null;
export function loadChampions() {
  if (!cache) cache = api.get('/api/champions').catch((e) => { cache = null; throw e; });
  return cache;
}
