/**
 * The app's places (docs/reconstrucao.md), pure (`npm test`): five on the bar, each with its screens, per version (the
 * local app, the site, the old public server). An address of before the reconstruction opens the place that took it.
 */

const BUILD = ['compras', 'numeros', 'kit', 'comparar', 'guias', 'minhas'];

const LOCAL = {
  campeoes: ['lista', 'campeao'],
  build: BUILD,
  arena: ['luta'],
  partidas: ['lista', 'partida', 'relatorios', 'draft'],
  laboratorio: ['inicio', 'partida', 'calculadora', 'descoberta', 'atlas', 'efeitos', 'casos-reais', 'estilos', 'vitoria', 'ranking',
    'efetividade', 'campanhas', 'trilhos', 'aprendizado', 'catalogo', 'fichas', 'patches', 'recebidos', 'sobre'],
};

/** The site (no server): the same screens, without the matches and without what only the local app calculates. */
const CAIXA = {
  campeoes: LOCAL.campeoes,
  build: BUILD,
  arena: LOCAL.arena,
  laboratorio: ['inicio', 'draft', 'patches', 'fichas', 'sobre'],
};

/** The public server of Rodada 11 (kept, not published): it has no champion page. */
const PUBLICO = {
  build: BUILD,
  arena: LOCAL.arena,
  laboratorio: ['inicio', 'descoberta', 'efeitos', 'comunidade', 'sobre'],
};

export const PLACES = { local: LOCAL, caixa: CAIXA, publico: PUBLICO };

/** The laboratory's screens by what they are for, in the order of its first page. */
export const LAB_GROUPS = [
  ['simular', ['draft', 'partida', 'calculadora', 'descoberta', 'atlas', 'efeitos']],
  ['medir', ['casos-reais', 'estilos', 'vitoria', 'ranking', 'efetividade']],
  ['treinar', ['campanhas', 'trilhos', 'aprendizado']],
  ['dados', ['catalogo', 'fichas', 'patches', 'recebidos', 'comunidade', 'sobre']],
];

/** Where each old address went: path -> [path, params added]. */
const MOVED = {
  '/builds/lista': ['/build/minhas'],
  '/builds/comunidade': ['/laboratorio/comunidade'],
  '/builds/sobre': ['/laboratorio/sobre'],
  '/build/loja': ['/build/compras'],
  '/build/sequencia': ['/build/compras'],
  '/build/status': ['/build/numeros'],
  '/build/grafico': ['/build/numeros', { ver: 'grafico' }],
  '/build/comparar-itens': ['/build/comparar', { ver: 'itens' }],
  '/build/comparar-runas': ['/build/comparar', { ver: 'runas' }],
  '/build/runas': ['/build/kit'],
  '/build/habilidades': ['/build/kit', { ver: 'habilidades' }],
  '/relatorios/analise': ['/build/numeros', { ver: 'analise' }],
  '/relatorios/campeao': ['/build/kit', { ver: 'campeao' }],
  '/relatorios/efetividade': ['/build/numeros', { ver: 'efetividade' }],
  '/relatorios/relevancia': ['/build/numeros', { ver: 'relevancia' }],
  '/relatorios/ouro': ['/build/numeros', { ver: 'ouro' }],
  '/relatorios/comparar-builds': ['/build/comparar', { ver: 'builds' }],
  '/relatorios/casos-reais': ['/laboratorio/casos-reais'],
  '/relatorios/estilos': ['/laboratorio/estilos'],
  '/relatorios/vitoria': ['/laboratorio/vitoria'],
  '/relatorios/ranking': ['/laboratorio/ranking'],
  '/simulacoes/arena': ['/arena/luta'],
  '/simulacoes/laboratorio': ['/laboratorio/efeitos'],
  '/simulacoes/partida': ['/laboratorio/partida'],
  '/simulacoes/calculadora': ['/laboratorio/calculadora'],
  '/simulacoes/descoberta': ['/laboratorio/descoberta'],
  '/simulacoes/atlas': ['/laboratorio/atlas'],
  '/simulacoes/draft': ['/partidas/draft'],
  '/admin/catalogo': ['/laboratorio/catalogo'],
  '/admin/fichas': ['/laboratorio/fichas'],
  '/admin/efetividade': ['/laboratorio/efetividade'],
  '/admin/campanhas': ['/laboratorio/campanhas'],
  '/admin/trilhos': ['/laboratorio/trilhos'],
  '/admin/aprendizado': ['/laboratorio/aprendizado'],
  '/admin/patches': ['/laboratorio/patches'],
  '/admin/recebidos': ['/laboratorio/recebidos'],
  '/admin/sobre': ['/laboratorio/sobre'],
};

/** An old super tab alone (`#/relatorios`), and the names of the single bar of before Rodada 8 (`#arena`). */
const OLD_PLACE = { builds: '/build/minhas', relatorios: '/build/numeros', simulacoes: '/arena/luta', admin: '/laboratorio/inicio' };
const OLD_TAB = {
  planner: '/build/compras', arena: '/arena/luta', match: '/laboratorio/partida', effectiveness: '/laboratorio/efetividade',
  calculator: '/laboratorio/calculadora', ranking: '/laboratorio/ranking', admin: '/laboratorio/catalogo', about: '/laboratorio/sobre',
};

/** The first screens of the box had their own addresses (`#/guia/ORNN`, `#/build/ORNN/ornn-tanque`, `#/minhas`). */
function oldBox([first, second]) {
  if ((first === 'guia' || first === 'build') && /^[A-Z][A-Z0-9_]*$/.test(second ?? '')) return `/campeoes/${second}`;
  return { guia: '/campeoes/lista', comparar: '/build/comparar', minhas: '/build/minhas', sobre: '/laboratorio/sobre' }[first] ?? null;
}

/** Places whose screen may be a record: `#/partidas/12` (a match's id), `#/campeoes/ORNN` (a champion's code). */
const RECORD = { partidas: ['partida', /^\d+$/, Number], campeoes: ['campeao', /^[A-Z][A-Z0-9_]*$/, String] };

/**
 * An address (with or without '#') in `places` as { sup, sub, id, path, params }. An address nobody knows opens the
 * first place; a known place with an unknown screen, its first screen.
 */
export function readAddress(hash, places) {
  const [rawPath, query = ''] = String(hash ?? '').replace(/^#/, '').split('?');
  let params = {};
  for (const part of query.split('&')) {
    if (!part) continue;
    const i = part.indexOf('=');
    params[decodeURIComponent(i < 0 ? part : part.slice(0, i))] = i < 0 ? '' : decodeURIComponent(part.slice(i + 1));
  }
  let path = rawPath.startsWith('/') ? rawPath : OLD_TAB[rawPath] ?? `/${rawPath}`;
  const parts = path.split('/').filter(Boolean);
  const box = oldBox(parts);
  if (box) path = box;
  else if (MOVED[path]) {
    params = { ...MOVED[path][1], ...params };
    [path] = MOVED[path];
  } else if (parts.length === 1 && OLD_PLACE[parts[0]]) path = OLD_PLACE[parts[0]];

  let [sup, sub] = path.split('/').filter(Boolean);
  // the draft is one of the matches' screens in the local app; the site has no matches
  if (sup === 'partidas' && sub === 'draft' && !places.partidas && places.laboratorio?.includes('draft')) sup = 'laboratorio';
  if (sup === 'laboratorio' && sub === 'draft' && places.partidas) sup = 'partidas';
  if (!places[sup]) [sup, sub] = [Object.keys(places)[0], undefined];
  let id = null;
  const record = RECORD[sup];
  if (record && record[1].test(sub ?? '')) {
    id = record[2](sub);
    [sub] = record;
  }
  if (!places[sup].includes(sub) || (sup === 'campeoes' && sub === 'campeao' && id == null)) [sub] = places[sup];
  return { sup, sub, id, params, path: id != null ? `/${sup}/${id}` : `/${sup}/${sub}` };
}

/** The hash of an address: `#/place/screen?k=v` (null / empty params left out). */
export function makeHash(path, params) {
  const q = Object.entries(params ?? {}).filter(([, v]) => v != null && v !== '')
    .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');
  return `#${path}${q ? `?${q}` : ''}`;
}
