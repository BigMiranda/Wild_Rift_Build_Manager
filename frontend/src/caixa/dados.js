// Rodada 37: the box's data, files next to the page (tools/exportar_caixa.py writes them into public-caixa/). The
// index and the catalog load once; a champion's file when it is opened.
import { useEffect, useState } from 'react';

const cache = new Map();

/** A path of the site (relative to the page, so the site works under /<repo>/ on GitHub Pages). */
export const caminho = (rel) => `./${String(rel).replace(/^\.?\//, '')}`;

export function carregar(rel) {
  if (!cache.has(rel)) {
    cache.set(rel, fetch(caminho(rel)).then((r) => {
      // a missing file is a 404 on GitHub Pages and the page itself on a dev server
      if (!r.ok || !(r.headers.get('content-type') ?? '').includes('json')) throw new Error(r.status === 404 || r.ok ? 'não existe no site' : `${rel}: ${r.status}`);
      return r.json();
    }).catch((e) => {
      cache.delete(rel);
      throw e;
    }));
  }
  return cache.get(rel);
}

export const indice = () => carregar('dados/indice.json');
export const catalogo = () => carregar('dados/catalogo.json');
export const campeao = (codigo) => carregar(`dados/campeoes/${codigo}.json`);

/** A value that loads: { valor, erro, carregando }. `chave` = when it changes, load again. */
export function useCarga(fn, chave) {
  const [estado, setEstado] = useState({ valor: null, erro: null, carregando: true });
  useEffect(() => {
    let vivo = true;
    setEstado((e) => ({ ...e, carregando: true, erro: null }));
    Promise.resolve(fn()).then((valor) => vivo && setEstado({ valor, erro: null, carregando: false }))
      .catch((erro) => vivo && setEstado({ valor: null, erro, carregando: false }));
    return () => { vivo = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [chave]);
  return estado;
}

/** The catalog as lookups: items by id, runes and spells by name. */
export function indexar(cat) {
  const itens = new Map((cat?.itens ?? []).map((i) => [i.id, i]));
  // finished: the shop's upgraded and evolved items, and the boots past the first pair
  const bota = (i) => (i.abas ?? []).includes('Botas');
  const finais = new Set((cat?.itens ?? []).filter((i) => i.secao === 'aprimorado' || i.secao === 'evolucao' || (bota(i) && i.secao !== 'basico')).map((i) => i.id));
  const botas = new Set((cat?.itens ?? []).filter(bota).map((i) => i.id));
  const runas = new Map();
  for (const r of [...(cat?.runas?.keystones ?? []), ...(cat?.runas?.runes ?? [])]) runas.set(r.name, r);
  const feiticos = new Map((cat?.runas?.spells ?? []).map((s) => [s.name, s]));
  return { itens, finais, botas, runas, feiticos };
}
