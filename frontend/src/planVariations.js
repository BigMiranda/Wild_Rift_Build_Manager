/**
 * Variations of a match's plan (docs/ao-vivo-obs.md, "Variações do plano"): written in the analysis after a match, shown
 * again when a draft like that one comes. Pure. A variation is a loose proposal of the guide "Meus planos" with two more
 * fields: `nota` (the user's words) and `contra` = { jogo, em, venceu, adversario, inimigos, sinais }. `sinais` are what of
 * that draft counts, as a guide's own conditions: the server answers them for the next draft as it does a guide's.
 */
import { newId, newStep, withIds } from './guideTree.js';

/** The guide the user's plans are kept in, one way per opponent (its name is stored: the same in both languages). */
export const PLAN_GUIDE = 'Meus planos';
export const planGuide = (guides) => (guides ?? []).find((g) => g.origem !== 'ia' && g.name === PLAN_GUIDE) ?? null;
export const isVariation = (x) => !!x?.contra;

/** What of an enemy team is worth telling, by how many of them: at five the higher count is the one said. */
const TEAM = [
  ['inimigos_dano', 'magico', [4, 3]], ['inimigos_dano', 'fisico', [5, 4]],
  ['inimigos_classe', 'Tanque', [3, 2]], ['inimigos_classe', 'Assassino', [3, 2]], ['inimigos_classe', 'Atirador', [3, 2]],
  ['inimigos_mecanica', 'cura', [3, 2]], ['inimigos_mecanica', 'escudos', [3, 2]],
];
const CLASSES = ['Tanque', 'Lutador', 'Assassino', 'Atirador', 'Mago', 'Controlador'];
const sign = (type, value, count) => ({ id: `${type}|${value}|${count ?? 1}`, type, value, ...(count ? { count } : {}) });
const subject = (s) => `${s.type}|${s.value}`;

/** Every sign a draft may have: { opponent, enemies (names) } -> conditions, to be answered (`asQuestions`). */
export function possibleSigns({ opponent, enemies }) {
  return [
    ...(opponent ? [sign('adversario_campeao', opponent), ...CLASSES.map((c) => sign('adversario_rota', c))] : []),
    ...TEAM.flatMap(([type, value, counts]) => counts.map((n) => sign(type, value, n))),
    ...(enemies ?? []).filter((e) => e !== opponent).map((e) => sign('inimigos_campeao', e)),
  ];
}

/** Signs as the nodes of a tree with nothing in it: what `POST /api/guides/respostas` answers by id. */
export const asQuestions = (signs) => [...new Map(signs.map((s) => [s.id, s])).values()]
  .map(({ id, ...cond }) => ({ id, kind: 'condicao', cond: { op: '>=', ...cond }, then: [], otherwise: [] }));

/** The signs that hold, each subject once (the highest count first in the list wins). */
export function trueSigns(signs, answers) {
  const seen = new Set();
  return signs.filter((s) => answers?.[s.id] && !seen.has(subject(s)) && seen.add(subject(s)));
}

/** What starts marked: the opponent, their class and what the team is made of. Each other champion is there to be marked. */
export const marked = (signs) => signs.filter((s) => s.type !== 'inimigos_campeao');

/**
 * How much a draft is like the one a variation was written for: { hit, miss, fits }. It fits with the same lane opponent, or
 * with half of the signs marked. What the draft has not told yet does not count.
 */
export function likeness(variation, answers) {
  const signs = variation?.contra?.sinais ?? [];
  const hit = signs.filter((s) => answers?.[s.id] === true);
  return { hit, miss: signs.filter((s) => !hit.includes(s)), fits: hit.some((s) => s.type === 'adversario_campeao') || (hit.length > 0 && hit.length * 2 >= signs.length) };
}

/** The variations a draft calls for, the most alike first, then the newest: [{ x, hit, miss }]. */
export function forDraft(list, answers) {
  const same = (r) => r.hit.some((s) => s.type === 'adversario_campeao');
  return (list ?? []).filter((x) => isVariation(x) && x.nodes?.length).map((x) => ({ x, ...likeness(x, answers) })).filter((r) => r.fits)
    .sort((a, b) => same(b) - same(a) || b.hit.length - a.hit.length || String(b.x.contra.em).localeCompare(String(a.x.contra.em)));
}

/** A new one: the purchases it starts from, with the page and the spells when there are. */
export function newVariation(nome, { items = [], page = null, spells = null }, contra) {
  return {
    id: newId(), nome, nota: '', contra,
    nodes: [page?.keystone && newStep(null, 'runas', { runePage: page }), spells?.length === 2 && newStep(null, 'feiticos', { spells }), ...items.map((i) => newStep(i))].filter(Boolean),
  };
}

/**
 * The guide's proposals with the ones on the screen: the shown ones are what the user sees (`shown`), the ones deleted go,
 * and what was not shown stays as it was.
 */
export const joinVariations = (kept, shown, gone) => [...(kept ?? []).filter((x) => !gone.includes(x.id) && !shown.some((y) => y.id === x.id)), ...shown];

/** A variation as the whole plan; without runes or spells of its own, the plan's stay. */
export function asPlan(planNodes, variation) {
  const own = withIds(variation.nodes, true);
  const has = (k) => own.some((n) => n.decision === k);
  const kept = (planNodes ?? []).filter((n) => (n.decision === 'runas' || n.decision === 'feiticos') && !has(n.decision));
  return [...kept, ...own];
}
