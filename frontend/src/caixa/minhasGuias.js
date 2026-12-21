// Rodada 37: the visitor's guides, copies of a published one kept in this browser (localStorage), with export and
// import as JSON. Pure but for the storage, which is passed in (`npm test` gives a Map). Nothing leaves the browser.

export const CHAVE = 'caixa.minhasGuias.v1';
export const FORMATO = 'caixa-guia';

const lerTudo = (store) => {
  try {
    const v = JSON.parse(store.getItem(CHAVE) ?? '[]');
    return Array.isArray(v) ? v : [];
  } catch {
    return [];
  }
};
const gravarTudo = (store, lista) => store.setItem(CHAVE, JSON.stringify(lista));

export const listar = (store) => lerTudo(store);
export const achar = (store, id) => lerTudo(store).find((g) => g.id === id) ?? null;

let seq = 0;
const novoId = () => `g${Date.now().toString(36)}${(seq++).toString(36)}`;

/** A copy of a champion's guide: its tree and its exits, under a name the visitor can change. */
export function copiar(store, campeao, guia, saidas, nome) {
  const g = {
    id: novoId(), formato: FORMATO, codigo: campeao.codigo, campeao: campeao.nome, nome: nome ?? `${campeao.nome} (minha)`,
    nodes: JSON.parse(JSON.stringify(guia.nodes ?? [])), saidas: JSON.parse(JSON.stringify(saidas ?? [])),
    criada: new Date().toISOString(),
  };
  gravarTudo(store, [...lerTudo(store), g]);
  return g;
}

export function salvar(store, guia) {
  const lista = lerTudo(store);
  const i = lista.findIndex((g) => g.id === guia.id);
  if (i < 0) lista.push(guia);
  else lista[i] = guia;
  gravarTudo(store, lista);
  return guia;
}

export function apagar(store, id) {
  gravarTudo(store, lerTudo(store).filter((g) => g.id !== id));
}

/** The text of an export: one guide, readable. */
export const exportar = (guia) => JSON.stringify({ ...guia, formato: FORMATO }, null, 2);

/** Checks what came from a file: a guide of this site, with a tree; gives the guide (a fresh id) or throws why not. */
export function validar(texto) {
  let g;
  try {
    g = JSON.parse(texto);
  } catch {
    throw new Error('O arquivo não é um JSON.');
  }
  if (!g || g.formato !== FORMATO) throw new Error('O arquivo não é uma guia exportada deste site.');
  if (!Array.isArray(g.nodes)) throw new Error('A guia não tem a árvore.');
  if (typeof g.codigo !== 'string' || !g.codigo) throw new Error('A guia não diz de que campeão é.');
  const conta = (nodes) => (nodes ?? []).reduce((s, n) => s + 1 + conta(n.then) + conta(n.otherwise), 0);
  if (conta(g.nodes) > 400) throw new Error('A guia é grande demais (mais de 400 passos).');
  return { ...g, id: novoId(), nome: String(g.nome ?? g.campeao ?? 'Guia importada').slice(0, 80) };
}

export function importar(store, texto) {
  const g = validar(texto);
  gravarTudo(store, [...lerTudo(store), g]);
  return g;
}
