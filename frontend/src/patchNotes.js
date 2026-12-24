/** A patch in words (`GET /api/impacto-patch/notas`), pure but the loading (`npm test`). */
import { api } from './api.js';

let notes;
/** The patches, the newest first; none where the server does not have them. */
export const loadNotes = () => (notes ??= api.get('/api/impacto-patch/notas').catch(() => { notes = null; return []; }));

/** Below this, or inside the fights' luck (two standard errors), the measured force says "about the same". */
export const SMALL = 0.5;

/** 'up' | 'down' | 'same' | 'part' (it lacks some changed line) | 'out' (it has none of them) | null (not measured). */
export function verdict(champion, measured) {
  if (champion.linhas.every((l) => l.nao_medido)) return 'out';
  const force = measured?.forca;
  if (force == null) return null;
  if (champion.linhas.some((l) => l.nao_medido)) return 'part';
  return Math.abs(force) < Math.max(SMALL, 2 * (measured.ruido ?? 0)) ? 'same' : force > 0 ? 'up' : 'down';
}

/** The changed champions, the ones that gained the most first; what is not simulated or not measured at the end. */
export function ranked(note) {
  const rows = (note.campeoes ?? []).map((c) => {
    const m = note.medido?.campeoes?.[c.nome];
    const v = verdict(c, m);
    return { ...c, verdict: v, force: v === 'out' ? null : m?.forca ?? null, parts: v === 'out' || !m ? null : m.partes, margin: m?.ruido_duelos == null ? null : 2 * m.ruido_duelos };
  });
  return rows.sort((a, b) => (b.force ?? -Infinity) - (a.force ?? -Infinity) || a.nome.localeCompare(b.nome));
}

/** What a patch changed of a champion's page: the champion itself and the items of its build. */
export function touched(note, champion, items) {
  const own = (note.campeoes ?? []).some((c) => c.nome === champion) ? [champion] : [];
  const changed = new Set((note.itens ?? []).map((i) => i.nome));
  return [...own, ...items.filter((i) => changed.has(i))];
}

/** A text of the seed: the same in both languages, or [pt, en]. */
export const inLang = (x, lang) => (Array.isArray(x) ? x[lang === 'en' ? 1 : 0] : x);
