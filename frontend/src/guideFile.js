// Rodada 38, step 6: a guide as a file, for the box (the public site): the visitor exports a guide to send it in an issue
// ("Enviar uma guia") and imports one back. Pure; `npm test`. Reads the old box's files too (formato 'caixa-guia', Rodada 37).

export const FORMAT = 'forja-guia';

/** The file's text: what a guide is (champion, name, tree, exits), with no id, dates or marks of this browser. */
export function guideToFile(doc) {
  const g = {
    formato: FORMAT, versao: 1, unitCode: doc.unitCode, name: doc.name ?? '',
    nodes: doc.nodes ?? [],
  };
  if (doc.saidas?.length) g.saidas = doc.saidas;
  if (doc.hipoteses?.length) g.hipoteses = doc.hipoteses;
  if (doc.pre_partida) g.pre_partida = doc.pre_partida;
  return JSON.stringify(g, null, 2);
}

/** A file name for it: the champion and the name, in plain letters. */
export function guideFileName(doc) {
  const plain = (s) => String(s ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^A-Za-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '').toLowerCase();
  return `guia-${[plain(doc.unitCode), plain(doc.name)].filter(Boolean).join('-') || 'sem-nome'}.json`;
}

/**
 * A file read back: { unitCode, name, nodes, saidas? } to open as a new guide. Throws with a message for the visitor
 * when it is not a guide.
 */
export function guideFromFile(text) {
  let g;
  try {
    g = JSON.parse(text);
  } catch {
    throw new Error('O arquivo não é um JSON.');
  }
  if (!g || typeof g !== 'object') throw new Error('O arquivo não é uma guia.');
  const unitCode = g.unitCode ?? g.codigo;
  if (!unitCode || !Array.isArray(g.nodes)) throw new Error('O arquivo não é uma guia (falta o campeão ou a árvore).');
  const out = { unitCode, name: g.name ?? g.nome ?? '', nodes: g.nodes };
  if (Array.isArray(g.saidas) && g.saidas.length) out.saidas = g.saidas;
  if (Array.isArray(g.hipoteses) && g.hipoteses.length) out.hipoteses = g.hipoteses;
  if (g.pre_partida) out.pre_partida = g.pre_partida;
  return out;
}
