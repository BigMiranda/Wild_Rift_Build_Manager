// Rodada 37: the box's routes, by hash (GitHub Pages serves one page; no 404.html needed). Pure; `npm test`.
//   #/                          Campeões
//   #/guia/ORNN                 the champion's guide (its tree, the reading, the exits)
//   #/build/ORNN/ornn-tanque    the workbench of an exit (?min=15&contra=atirador)
//   #/comparar?a=ORNN/ornn-tanque&b=DARIUS/darius-lutador
//   #/arena/ORNN/ornn-tanque    fights of an exit against the enemy cards
//   #/minhas                    the visitor's guides (copies kept in this browser)
//   #/sobre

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

/** The hash of a screen: empty parts and empty query values are left out. */
export function rota(tela, partes = [], q = {}) {
  const path = [tela === 'campeoes' ? '' : tela, ...partes.filter((p) => p != null && p !== '')]
    .filter((p, i) => i > 0 || p !== '').map(encodeURIComponent).join('/');
  const qs = Object.entries(q).filter(([, v]) => v != null && v !== '').map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');
  return `#/${path}${qs ? `?${qs}` : ''}`;
}
