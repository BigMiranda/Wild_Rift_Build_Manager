/**
 * Rodada 39: what a visitor of the box sends for review (a guide recommended, a guide or a sheet reported). It goes to a
 * Google script of the site's owner, only when the visitor presses "Enviar". Pure but for `sendToInbox`; `npm test`.
 */
import { guideToFile } from './guideFile.js';
import { newStep, withIds } from './guideTree.js';

/** Public address: it only takes messages (reading them asks for a key that is not here). */
export const INBOX = 'https://script.google.com/macros/s/AKfycbz2EYhaVf3qSjkpdIPLdDh_Nfwws9DXtttH6l23p9Ck0j1QoavOqg6IpSZAPy7IF69b/exec';
export const MAX_TITLE = 120;
export const MAX_MESSAGE = 2000;
export const MAX_DATA = 180000;

/** The builds a guide calls: they live in this browser (or the site), so their items go in the guide's own steps. */
export function buildsCalled(nodes, out = new Set()) {
  (nodes ?? []).forEach((n) => {
    if (n.decision === 'build' && n.buildId != null) out.add(n.buildId);
    buildsCalled(n.then, out);
    buildsCalled(n.otherwise, out);
  });
  return [...out];
}

/** A guide's tree with each called build in items; `called`: id -> its steps. */
function inline(nodes, called) {
  return (nodes ?? []).flatMap((n) => {
    if (n.decision === 'build') {
      const ids = [...new Set((called.get(n.buildId) ?? []).filter((s) => s.itemId != null && s.kind !== 'sell').map((s) => s.itemId))];
      return ids.map((id) => newStep(id));
    }
    return [n.kind === 'condicao' ? { ...n, then: inline(n.then, called), otherwise: inline(n.otherwise, called) } : n];
  });
}

/** The guide as it is sent: what it is, with no id of this browser, dates or marks, and nothing it depends on. */
export const guideData = (doc, called = new Map()) => JSON.parse(guideToFile({ ...doc, nodes: withIds(inline(doc.nodes, called), true) }));

/** The body of a send. Throws the script's own error name when it is out of its limits. */
export function message({ kind, title, text, data }) {
  const name = String(title ?? '').trim().slice(0, MAX_TITLE);
  const words = String(text ?? '').trim();
  if (words.length > MAX_MESSAGE || JSON.stringify(data ?? {}).length > MAX_DATA) throw new Error('tamanho');
  return { acao: 'enviar', tipo: kind, titulo: name, mensagem: words, dados: data ?? {}, site: '' };
}

/**
 * Sends it; gives its number or throws the error's name (repetido, limite, ocupado...; `rede` = no answer). A plain-text
 * body: the browser asks the script no permission first. The script always answers 200: `ok` tells.
 */
export async function sendToInbox(body, get = fetch) {
  let r;
  try {
    const res = await get(INBOX, { method: 'POST', headers: { 'Content-Type': 'text/plain;charset=utf-8' }, body: JSON.stringify(body), credentials: 'omit', referrerPolicy: 'no-referrer' });
    r = await res.json();
  } catch {
    throw new Error('rede');
  }
  if (!r?.ok) throw new Error(r?.erro ?? 'interno');
  return r.id;
}
