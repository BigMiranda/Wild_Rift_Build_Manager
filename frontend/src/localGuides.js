/**
 * The visitor's guides in the box (Rodada 38, part 2): kept in this browser (localStorage), answering the same calls the
 * local app's backend answers (`/api/guides...`), so the guide screen does not change. Local ids are negative; the
 * published guides (positive ids, the exported files) are read-only: a change to one is saved as the visitor's copy.
 */

const KEY = 'ornn-caixa-guias';

function load() {
  try {
    const s = JSON.parse(localStorage.getItem(KEY) ?? 'null');
    if (s && Array.isArray(s.guides)) return s;
  } catch {
    /* unreadable: start again */
  }
  return { next: 1, guides: [] };
}

function store(s) {
  try {
    localStorage.setItem(KEY, JSON.stringify(s));
  } catch {
    throw new Error('O navegador não deixou guardar a guia (armazenamento cheio ou bloqueado).');
  }
}

const now = () => new Date().toISOString();

function checked(g) {
  if (!g?.unitCode) throw new Error('Guia sem campeão.');
  if (!Array.isArray(g.nodes)) throw new Error('Guia sem árvore.');
  const { local, readOnly, ...rest } = g;
  return { ...rest, publico: false };
}

/** All the visitor's guides (for an export). */
export function localGuides() {
  return load().guides;
}

/**
 * Answers a call about guides when it is the visitor's; `others(method, url)` reads the published ones. Returns
 * `{ value }` when handled, null otherwise.
 */
export async function handleLocalGuides(method, url, body, others) {
  const [path, query = ''] = url.split('?');
  let m;
  if (path === '/api/guides' && method === 'GET') {
    const unit = new URLSearchParams(query).get('unit');
    const published = await others('GET', url).catch(() => []);
    const mine = load().guides.filter((g) => !unit || g.unitCode === unit).map((g) => ({ ...g, local: true }));
    return { value: [...mine, ...published.map((g) => ({ ...g, readOnly: true }))] };
  }
  if (path === '/api/guides' && method === 'POST') {
    const s = load();
    const g = { ...checked(body), id: -s.next++, createdAt: now(), updatedAt: now() };
    s.guides.push(g);
    store(s);
    return { value: g };
  }
  if ((m = path.match(/^\/api\/guides\/(-?\d+)$/))) {
    const id = Number(m[1]);
    const s = load();
    const i = s.guides.findIndex((g) => g.id === id);
    if (method === 'GET' && i >= 0) return { value: s.guides[i] };
    if (method === 'PUT') {
      if (i < 0) {
        // a published guide changed: kept as the visitor's copy (the screen follows the new id)
        const g = { ...checked(body), id: -s.next++, createdAt: now(), updatedAt: now() };
        s.guides.push(g);
        store(s);
        return { value: g };
      }
      const g = { ...checked(body), id, createdAt: s.guides[i].createdAt, updatedAt: now() };
      s.guides[i] = g;
      store(s);
      return { value: g };
    }
    if (method === 'DELETE') {
      if (i < 0) throw new Error('As guias publicadas não podem ser apagadas.');
      s.guides.splice(i, 1);
      store(s);
      return { value: null };
    }
  }
  return null;
}
