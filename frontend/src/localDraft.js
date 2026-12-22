/**
 * The visitor's followed drafts in the box (Rodada 38, part 2, step 5): kept in this browser (localStorage), answering
 * the calls the local app's backend answers (`/api/draft/jogos...`), so the draft screen does not change. Saving runs
 * the core's own upgrade of a game (`motor.draft({acao: 'jogo'})`), and the next game of a series is the core's too.
 */

const KEY = 'ornn-caixa-drafts';

function load() {
  try {
    const s = JSON.parse(localStorage.getItem(KEY) ?? 'null');
    if (s && Array.isArray(s.games)) return s;
  } catch {
    /* unreadable: start again */
  }
  return { next: 1, games: [] };
}

function store(s) {
  try {
    localStorage.setItem(KEY, JSON.stringify(s));
  } catch {
    throw new Error('O navegador não deixou guardar o draft (armazenamento cheio ou bloqueado).');
  }
}

const now = () => new Date().toISOString();

/** A game as the list shows it (the app's LiveGameRepository.list). */
const row = (g) => ({
  id: g.id, name: g.name, mode: g.mode, fearless: g.fearless, version: g.version, real: false, updatedAt: g.updatedAt,
  blue: (g.blue?.players ?? []).map((p) => p.champion).filter(Boolean),
  red: (g.red?.players ?? []).map((p) => p.champion).filter(Boolean),
});

/**
 * Answers a call about the visitor's drafts; `core(request)` runs the core's draft (upgrade, next in series). Returns
 * `{ value }` when handled, null otherwise.
 */
export async function handleLocalDraft(method, url, body, core) {
  const path = url.split('?')[0];
  if (path === '/api/draft/jogos' && method === 'GET') {
    return { value: load().games.slice().sort((a, b) => String(b.updatedAt).localeCompare(String(a.updatedAt))).map(row) };
  }
  if (path === '/api/draft/jogos' && method === 'POST') {
    const g = await core({ acao: 'jogo', game: { ...body, id: null } });
    const s = load();
    const saved = { ...g, id: s.next++, createdAt: now(), updatedAt: now() };
    s.games.push(saved);
    store(s);
    return { value: saved };
  }
  const m = path.match(/^\/api\/draft\/jogos\/(\d+)(\/proximo)?$/);
  if (!m) return null;
  const id = Number(m[1]);
  const s = load();
  const at = s.games.findIndex((g) => g.id === id);
  if (m[2] && method === 'POST') {
    if (at < 0) throw new Error('Draft não encontrado neste navegador.');
    const n = await core({ acao: 'proximo', game: s.games[at] });
    const saved = { ...n, id: s.next++, createdAt: now(), updatedAt: now() };
    s.games.push(saved);
    store(s);
    return { value: saved };
  }
  if (method === 'GET') {
    if (at < 0) throw new Error('Draft não encontrado neste navegador.');
    return { value: await core({ acao: 'jogo', game: s.games[at] }) };
  }
  if (method === 'PUT') {
    const g = { ...(await core({ acao: 'jogo', game: body })), id, createdAt: s.games[at]?.createdAt ?? now(), updatedAt: now() };
    if (at < 0) s.games.push(g);
    else s.games[at] = g;
    store(s);
    return { value: g };
  }
  if (method === 'DELETE') {
    if (at >= 0) s.games.splice(at, 1);
    store(s);
    return { value: null };
  }
  return null;
}
