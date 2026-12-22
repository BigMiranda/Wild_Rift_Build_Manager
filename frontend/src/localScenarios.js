/**
 * The visitor's Arena scenarios in the box (Rodada 38, part 2, step 3): kept in this browser (localStorage), answering
 * the calls the local app's backend answers (`/api/arena/scenarios...`), so the Arena screen does not change. The
 * scenario keeps its builds by id (the visitor's are negative, the published ones are the site's files).
 */

const KEY = 'ornn-caixa-cenarios';

function load() {
  try {
    const s = JSON.parse(localStorage.getItem(KEY) ?? 'null');
    if (s && Array.isArray(s.scenarios)) return s;
  } catch {
    /* unreadable: start again */
  }
  return { next: 1, scenarios: [] };
}

function store(s) {
  try {
    localStorage.setItem(KEY, JSON.stringify(s));
  } catch {
    throw new Error('O navegador não deixou guardar o cenário (armazenamento cheio ou bloqueado).');
  }
}

const now = () => new Date().toISOString();

/** A scenario as stored: no inline builds (the app never stores them either). */
function stored(sc, id) {
  const fighters = (sc.fighters ?? []).map(({ build, ...f }) => f);
  return { ...sc, fighters, id, name: sc.name?.trim() || 'Cenário sem nome', updatedAt: now() };
}

/** The visitor's marks on the Arena's sheets (Admin › Fichas: "revisar", notes per ability), champion -> mark. */
const MARKS = 'ornn-caixa-marcas-fichas';

function marks() {
  try {
    return JSON.parse(localStorage.getItem(MARKS) ?? '{}') ?? {};
  } catch {
    return {};
  }
}

/** Answers a call about scenarios or sheet marks; returns `{ value }` when handled, null otherwise. */
export function handleLocalScenarios(method, url, body) {
  const path = url.split('?')[0];
  if (path === '/api/arena/kits/marks' && method === 'GET') return { value: marks() };
  const mark = path.match(/^\/api\/arena\/kits\/marks\/(.+)$/);
  if (mark && method === 'PUT') {
    const all = { ...marks(), [decodeURIComponent(mark[1])]: body };
    try {
      localStorage.setItem(MARKS, JSON.stringify(all));
    } catch {
      throw new Error('O navegador não deixou guardar a marcação.');
    }
    return { value: all };
  }
  if (path === '/api/arena/scenarios' && method === 'GET') {
    return { value: load().scenarios.map((s) => ({ id: s.id, name: s.name, updatedAt: s.updatedAt })) };
  }
  if (path === '/api/arena/scenarios' && method === 'POST') {
    const s = load();
    const sc = stored(body ?? {}, s.next++);
    s.scenarios.push(sc);
    store(s);
    return { value: sc };
  }
  const m = path.match(/^\/api\/arena\/scenarios\/(-?\d+)$/);
  if (!m) return null;
  const id = Number(m[1]);
  const s = load();
  const at = s.scenarios.findIndex((x) => x.id === id);
  if (method === 'GET') {
    if (at < 0) throw new Error('Cenário não encontrado neste navegador.');
    return { value: s.scenarios[at] };
  }
  if (method === 'PUT') {
    const sc = stored(body ?? {}, id);
    if (at < 0) s.scenarios.push(sc);
    else s.scenarios[at] = sc;
    store(s);
    return { value: sc };
  }
  if (method === 'DELETE') {
    if (at >= 0) s.scenarios.splice(at, 1);
    store(s);
    return { value: null };
  }
  return null;
}
