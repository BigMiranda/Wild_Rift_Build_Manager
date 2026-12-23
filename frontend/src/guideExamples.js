import { api } from './api.js';
import { CAIXA, PUBLIC } from './publicMode.js';

// Rodada 39: the champions as examples, asked once when an explanation opens (the box reads the exported file)
let promise = null;
let last = null;   // the newest answer, shown while a fresher one comes
/** Asks for them ahead (the first answer after the app starts takes some seconds); one that came without the threat
 * profiles, still being worked out, is asked again at the next explanation. */
export function loadExamples() {
  if (PUBLIC && !CAIXA) return Promise.resolve([]);
  promise ??= api.get('/api/guides/exemplos').then((list) => {
    if (!list.some((x) => x.perfil?.length)) promise = null;
    last = list;
    return list;
  }).catch((e) => { promise = null; throw e; });
  return promise;
}
export const lastExamples = () => last;
/** A classification corrected: the next reading asks again. */
export const forgetExamples = () => { promise = null; };
