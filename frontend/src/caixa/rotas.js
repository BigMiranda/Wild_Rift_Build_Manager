// Rodada 37: the box's routes, by hash (GitHub Pages serves one page; no 404.html needed). Pure; `npm test`.
//   #/                          Campeões
//   #/sobre
// Rodada 38, step 6: the old screens (#/guia/ORNN, #/build/ORNN/ornn-tanque, #/comparar, #/arena/..., #/minhas) are read
// only to send an old link to the app's screen that replaced them (app.html, `noApp`).

export const TELAS = ['campeoes', 'guia', 'build', 'comparar', 'arena', 'minhas', 'sobre'];

/** A hash as { tela, partes, q }: an unknown screen is the champions'. */
export function lerRota(hash) {
  const raw = String(hash ?? '').replace(/^#\/?/, '');
  const [path, query = ''] = raw.split('?');
  const partes = path.split('/').filter(Boolean).map((p) => decodeURIComponent(p));
  const tela = TELAS.includes(partes[0]) ? partes.shift() : (partes.length ? 'campeoes' : 'campeoes');
  if (tela === 'campeoes' && partes.length && !TELAS.includes(partes[0])) partes.length = 0;
  const q = {};
  for (const kv of query.split('&').filter(Boolean)) {
    const i = kv.indexOf('=');
    const k = decodeURIComponent(i < 0 ? kv : kv.slice(0, i));
    q[k] = i < 0 ? '' : decodeURIComponent(kv.slice(i + 1).replace(/\+/g, ' '));
  }
  return { tela, partes, q };
}

/** An address of the app's screens in the box (app.html): `path` is the app's route, `q` its query. */
export function noApp(path, q = {}) {
  const qs = Object.entries(q).filter(([, v]) => v != null && v !== '').map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');
  return `./app.html#${path}${qs ? `?${qs}` : ''}`;
}

/** The hash of a screen: empty parts and empty query values are left out. */
export function rota(tela, partes = [], q = {}) {
  const path = [tela === 'campeoes' ? '' : tela, ...partes.filter((p) => p != null && p !== '')]
    .filter((p, i) => i > 0 || p !== '').map(encodeURIComponent).join('/');
  const qs = Object.entries(q).filter(([, v]) => v != null && v !== '').map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');
  return `#/${path}${qs ? `?${qs}` : ''}`;
}

/** Where an old screen of the box lives now (null = it is still here). */
export function destinoAntigo(r, indice) {
  const primeira = (codigo) => indice?.campeoes?.find((c) => c.codigo === codigo)?.builds?.[0];
  const comBuild = (path, codigo) => noApp(path, primeira(codigo) != null ? { build: primeira(codigo) } : {});
  if (r.tela === 'guia') return comBuild('/build/guias', r.partes[0]);
  if (r.tela === 'build') return comBuild('/build/loja', r.partes[0]);
  if (r.tela === 'arena') return noApp('/simulacoes/arena');
  if (r.tela === 'comparar') return noApp('/build/comparar-itens');
  if (r.tela === 'minhas') return noApp('/build/guias');
  return null;
}
