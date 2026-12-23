/**
 * Rodada 39: what a guide's condition includes, for its explanation: a short text per value, the champions that fit it and
 * why. The champions are `GET /api/guides/exemplos`'s (ChampionExamples), judged by the same rule the guide is read with
 * (guideShape.holds). Pure (`npm test`); the drawing is components/guide/ConditionHelp.jsx.
 */
import { holds } from './guideShape.js';
import { t } from './i18n.js';
import { archName, CLASSES, DAMAGE_KINDS, damageName, groupName, GROUPS, MECHANICS, mechName, PENETRATION, POWER_MARKS, powerName, POWER_SHAPES, purposeName, styleName, SUBCLASSES, valuesOf, wayText } from './guideWords.js';

/** An example as the conditions read a champion. */
export const asEnemy = (x) => ({
  champion: x.campeao, championClass: x.classe, subclasses: x.subclasses ?? [], damage: x.dano, mechanics: x.tem ?? [],
  power: x.poder?.keys ?? [], late: x.poder?.tendencia ?? null, profile: x.perfil ?? [], archetype: x.previa?.arquetipo ?? null, items: x.previa?.itens ?? [],
});

/** The conditions no champion answers by itself (how the match goes, how the user plays). */
const MATCH_ONLY = new Set(['ouro', 'minuto', 'estilo', 'se_demorar', 'meu_pico']);
export const hasExamples = (c) => !!c && !MATCH_ONLY.has(c.type);

/** Whether a champion alone fits a condition ("2 or more" asks how many do: each one is judged on its own). */
export function fits(c, x, groups = Object.fromEntries(GROUPS)) {
  if (!hasExamples(c)) return false;
  if (c.type === 'rota') return (x.rotas ?? []).includes(c.value);
  if (c.type === 'proposito') return (x.propositos ?? []).includes(c.value);
  const e = asEnemy(x);
  return holds({ ...c, count: 1 }, { enemies: [e], laneOpponent: e, me: e, allies: [e], groups });
}

/** The champions of a way: the ones that fit its condition, or, for "nos outros casos" (null), none of the fork's. */
export const examplesOf = (cond, chain, list, groups) => (list ?? []).filter((x) => (cond
  ? fits(cond, x, groups) : chain.every((n) => hasExamples(n.cond)) && !chain.some((n) => fits(n.cond, x, groups))));

// ---------------------------------------------------------------- the whole branch (guideTree.branchAt)

const SIDE_ME = new Set(['meu_poder', 'proposito', 'rota']);
/** Whether a condition is about one known champion (the lane opponent, the user's), not about anyone of a team. */
const ONE = (c) => /^adversario_/.test(c.type) || c.type === 'grupo' || SIDE_ME.has(c.type);

/** Whose champion a condition is about: 'eles' | 'aliados' | 'eu'; null = no champion answers it (gold, minute...). */
export function sideOf(c) {
  if (!hasExamples(c)) return null;
  if (SIDE_ME.has(c.type)) return 'eu';
  return /^aliados?_/.test(c.type) ? 'aliados' : 'eles';
}

/**
 * What a branch asks of one champion of a side: { yes, no, apart }. A way refused before ("nos outros casos", or a later
 * way of the fork) only says something of this champion when it was about the same one: the lane opponent's, when the
 * branch asks for the opponent; the team's, when it asked for a single champion ("not 2 or more" may still be one).
 * `apart`: different champions of the team may answer the parts.
 */
export function asked(branch, side) {
  const yes = branch.map((b) => b.cond).filter((c) => c && sideOf(c) === side);
  const opponent = yes.some(ONE);
  const no = branch.flatMap((b) => b.not ?? []).filter((c) => sideOf(c) === side && (ONE(c) ? opponent || side === 'eu' || !yes.length : !(c.count > 1)));
  return { yes, no, apart: yes.length > 1 && yes.some((c) => !ONE(c)) };
}

/** The champions that alone answer the whole branch. */
export function together(branch, side, list, groups) {
  const { yes, no } = asked(branch, side);
  return (list ?? []).filter((x) => yes.every((c) => fits(c, x, groups)) && !no.some((c) => fits(c, x, groups)));
}

/** The champions one part away from the whole branch: [{ x, missing }]. */
export function almost(branch, side, list, groups) {
  const { yes, no } = asked(branch, side);
  if (yes.length < 2) return [];
  return (list ?? []).filter((x) => !no.some((c) => fits(c, x, groups)))
    .map((x) => ({ x, lacks: yes.filter((c) => !fits(c, x, groups)) }))
    .filter((r) => r.lacks.length === 1).map((r) => ({ x: r.x, missing: r.lacks[0] }));
}

/** The branch step by step: each decision with how many champions are still left after it (null = it is not about this side). */
export const funnel = (branch, side, list, groups) => branch.map((b, i) => ({ ...b,
  left: list && [b.cond, ...(b.cond ? [] : b.not)].some((c) => c && sideOf(c) === side) ? together(branch.slice(0, i + 1), side, list, groups).length : null }));

/** The side a branch is explained by: its last decision's, else the nearest one above that is about champions. */
export function sideOfBranch(branch) {
  for (const b of [...branch].reverse()) {
    const s = sideOf(b.cond ?? b.not?.[0]);
    if (s) return s;
  }
  return null;
}

/** What champions have in common: { damage: [[dano, n]], items: [[itemId, n]] } (the items in half of the common builds or more). */
export function common(list) {
  const count = (values) => {
    const m = new Map();
    values.forEach((v) => m.set(v, (m.get(v) ?? 0) + 1));
    return [...m].sort((a, b) => b[1] - a[1]);
  };
  const builds = list.filter((x) => x.previa?.itens?.length);
  return { damage: count(list.map((x) => x.dano).filter(Boolean)), builds: builds.length,
    items: count(builds.flatMap((x) => [...new Set(x.previa.itens)])).filter(([, n]) => n * 2 >= builds.length).slice(0, 5) };
}

/** The kind of value a condition type holds: what its texts are written by. */
export function kindOfType(type) {
  const s = String(type ?? '');
  if (s === 'adversario_rota' || s.endsWith('_classe')) return 'classe';
  for (const k of ['subclasse', 'mecanica', 'dano', 'perfil', 'campeao', 'arquetipo', 'poder']) if (s.endsWith(`_${k}`)) return k;
  if (s === 'grupo' || s.endsWith('_grupo')) return 'grupo';
  return s;
}

/** A champion's power timing in words: { shape, peak, marks, sure, note } (null = not measured). */
export function powerText(p) {
  if (!p) return null;
  const peak = p.picoNivel == null ? null : t(p.picoItens === 1 ? 'g.pow.peakOne' : 'g.pow.peak', { level: p.picoNivel, items: p.picoItens ?? 0 });
  return { shape: p.forma && POWER_SHAPES.includes(p.forma) ? powerName(p.forma) : t('g.pow.none'), peak,
    marks: (p.keys ?? []).filter((k) => POWER_MARKS.includes(k)).map(powerName), sure: p.confianca ? t(`g.pow.sure.${p.confianca}`) : null, note: p.ressalva ?? null };
}

/** An ability's sentence as people read it: the stats by their name, without the marks of what grows by level. */
/** "26% do dano do kit" is written by the backend: the number, in the language of the screen. */
const share = (s) => { const n = /^(\d+)% do dano do kit$/.exec(s ?? ''); return n ? t('gh.share', { n: n[1] }) : null; };
export const plain = (s) => (s ? s.replace(/\s*\(\{n[íi]vel\}\)/g, '').replace(/\{n[íi]vel\}/g, '').replace(/\{([^}]+)\}/g, ' $1').replace(/ {2,}/g, ' ').trim() : s);

const text = (key) => { const s = t(key); return s === key ? null : s; };

/** The damage labels of a threat profile, written by their words ("físico + verdadeiro"), not in the seed's list. */
const DAMAGE_WORDS = { físico: () => damageName('fisico'), mágico: () => damageName('magico'), misto: () => damageName('misto'), verdadeiro: () => mechName('dano_verdadeiro') };

/** One value in words: { value, title, text } (`profiles`: the threat labels, key -> { nome, dica }). */
export function explain(type, value, profiles = {}) {
  switch (kindOfType(type)) {
    case 'classe': return CLASSES.includes(value) || value === 'Especialista' ? { value, title: value, text: text(`gh.classe.${value}`) } : { value, title: value, text: t('gh.campeao') };
    case 'subclasse': return { value, title: value, text: text(`gh.sub.${value}`) ?? text(`gh.classe.${value}`) };
    case 'mecanica': return { value, title: mechName(value), text: text(`gh.tem.${value}`) };
    case 'dano': return { value, title: damageName(value), text: text(`gh.dano.${value}`) };
    case 'perfil': return { value, title: profiles[value]?.nome ?? String(value).split(' + ').map((v) => DAMAGE_WORDS[v]?.() ?? v.replace(/_/g, ' ')).join(' + '), text: profiles[value]?.dica ?? null };
    case 'campeao': return { value, title: value, text: t('gh.campeao') };
    case 'arquetipo': return { value, title: archName(value), text: t('gh.arquetipo') };
    case 'poder': return { value, title: powerName(value), text: text(`gh.poder.${value}`) };
    case 'se_demorar': return { value, title: t(`g.late.${value}`), text: t('gh.late') };
    case 'grupo': return { value, title: groupName(value), text: GROUPS.get(value)?.motivo || t('gh.grupo') };
    case 'proposito': return { value, title: purposeName(value), text: text(`g.purp.${value}.help`) ?? t('g.ownWordsHelp') };
    case 'estilo': return { value, title: styleName(value), text: text(`gh.estilo.${value}`) };
    case 'rota': return { value, title: value, text: t('gh.rota') };
    default: return { value, title: String(value ?? ''), text: text(`gh.${type}`) };
  }
}

/** Every value of a condition explained (a gold, minute or item condition is one value). */
export function explainCond(c, profiles, itemName = (id) => `item ${id}`) {
  if (c.type === 'item_adversario') return [{ value: c.itemId, title: itemName(c.itemId), text: t('gh.item_adversario') }];
  if (c.type === 'ouro') return [{ value: c.value, title: t(c.value === 'atras' ? 'g.w.behind' : 'g.w.ahead'), text: t('gh.ouro') }];
  if (c.type === 'minuto') return [{ value: c.number, title: `${t(c.op === '<' ? 'g.minuteBefore' : 'g.minuteFrom')} ${c.number ?? 0} min`, text: t('gh.minuto') }];
  if (c.type === 'meu_pico') return [{ value: 'pico', title: wayText(c), text: t('gh.peak') }];
  return (/_(subclasse|mecanica|perfil|campeao|poder)$/.test(c.type) ? valuesOf(c) : [c.value]).map((v) => explain(c.type, v, profiles));
}

/**
 * Why a champion fits: [{ label, where, name, itemId, text }]. The mechanics and attributes say where they were read
 * from (an ability with its sentence, an item of the common build, the kit); the other kinds say the champion's own.
 */
export function reasons(c, x, profiles = {}) {
  const kind = kindOfType(c?.type);
  if (kind === 'mecanica') {
    return valuesOf(c).filter((v) => (x.tem ?? []).includes(v)).flatMap((v) => {
      const from = x.motivos?.[v] ?? [];
      const known = from.filter((m) => m.nome || m.texto);
      // read in the kit but in no ability by name (the passive, the attacks), in the app's own list, or by hand
      if (!known.length && from.length) return [{ label: mechName(v), where: from[0].onde, text: t(`gh.from.${['lista', 'correcao'].includes(from[0].onde) ? from[0].onde : 'kit'}`) }];
      if (!known.length) return [{ label: mechName(v), text: (x.subclasses ?? []).join(', ') || x.classe }];
      return known.map((m) => ({ label: mechName(v), where: m.onde, name: m.nome, itemId: m.itemId ?? null, text: share(m.texto) ?? plain(m.texto) }));
    });
  }
  if (kind === 'dano') {
    const pct = Math.round(100 * (c.value === 'magico' ? x.magico : x.fisico));
    return [{ label: damageName(c.value), text: t('gh.share', { n: pct }) }];
  }
  if (kind === 'perfil') return valuesOf(c).filter((v) => (x.perfil ?? []).includes(v)).map((v) => ({ label: explain(c.type, v, profiles).title }));
  if (kind === 'poder') {
    const w = powerText(x.poder);
    return w ? [{ label: w.shape, text: [w.peak, ...w.marks, w.sure].filter(Boolean).join(' · ') }, ...(w.note ? [{ label: t('g.pow.note'), text: w.note }] : [])] : [];
  }
  if (kind === 'subclasse') return [{ label: (x.subclasses ?? []).join(', ') }];
  if (kind === 'proposito') return [{ label: uniq([x.classe, ...(x.subclasses ?? [])]).join(' · ') }];
  if (kind === 'item_adversario') return [{ label: t('gh.usual'), where: 'item', itemId: c.itemId }];
  return [{ label: uniq([x.classe, ...(x.subclasses ?? [])]).join(' · ') }];
}

// ---------------------------------------------------------------- what the app takes a champion for (components/ChampionTraits.jsx)

const TYPE_OF = { classe: 'adversario_rota', subclasse: 'adversario_subclasse', dano: 'adversario_dano', tem: 'adversario_mecanica', rota: 'rota',
  perfil: 'adversario_perfil', proposito: 'proposito', poder: 'adversario_poder' };
/** The condition type that reads a field of a champion. */
export const typeOf = (campo) => TYPE_OF[campo] ?? null;
/** What the user corrects by hand (the others are measured or come from other rules; ClassificationService). */
export const FIXABLE = ['classe', 'subclasse', 'dano', 'tem'];
const uniq = (list) => [...new Set((list ?? []).filter((v) => v != null && v !== ''))];

/** Every classification of a champion (an example) by field; an empty field is left out, but what it "has". */
export const traitRows = (x) => [['classe', [x.classe]], ['subclasse', x.subclasses], ['dano', [x.dano]], ['tem', x.tem], ['perfil', x.perfil],
  ['proposito', x.propositos], ['poder', x.poder?.keys], ['rota', x.rotas]]
  .map(([campo, values]) => ({ campo, values: uniq(values) })).filter((r) => r.values.length || r.campo === 'tem');

const NAMES = { classe: 'class', subclasse: 'cl.sub', rota: 'lane' };
export const traitName = (campo, value, profiles = {}) => (NAMES[campo] ? text(`${NAMES[campo]}.${value}`) ?? String(value ?? '') : typeOf(campo) ? explain(typeOf(campo), value, profiles).title : String(value ?? ''));

/** What a champion may be that no guide condition asks for: the class and kinds without one, the traits only the draft reads. */
const ALSO = { classe: ['Especialista'], subclasse: ['Atirador', 'Assassino'], tem: ['lentidao_no_kit', 'dano_pct_vida_itens', 'vida_alta_sem_escudo'] };

/** What the user took out of a champion (shown struck in the user's app, to be put back). */
export const takenOut = (x) => (x.corrigido ?? []).filter((k) => k.startsWith('tem.')).map((k) => k.slice(4)).filter((k) => !x.tem?.includes(k));

/** The values a field may take that the champion does not have (one taken out by hand is put back from its own chip). */
export function traitOptions(campo, x) {
  const all = [...({ classe: CLASSES, subclasse: SUBCLASSES, dano: ['fisico', 'magico', 'misto'], tem: [...MECHANICS, ...PENETRATION, ...DAMAGE_KINDS] }[campo] ?? []), ...(ALSO[campo] ?? [])];
  const has = traitRows(x).find((r) => r.campo === campo)?.values ?? [];
  const out = campo === 'tem' ? takenOut(x) : [];
  return all.filter((v) => !has.includes(v) && !out.includes(v));
}

/** The change a report or a correction asks for; `value` null = to add `to`. Null while there is nothing to ask. */
export function askedChange(campo, value, to) {
  if (!FIXABLE.includes(campo)) return null;
  if (campo === 'classe' || campo === 'dano') return to ? { campo, valor: to, acao: 'trocar' } : null;
  if (value != null) return { campo, valor: value, acao: 'tirar' };
  return to ? { campo, valor: to, acao: 'por' } : null;
}

/** The change inside a report that came from the site, checked: a stranger wrote it. Null when it is not one. */
export function changeOf(data) {
  const p = data?.alvo === 'classificacao' && typeof data.campeao === 'string' ? data.pedido : null;
  const known = p && FIXABLE.includes(p.campo) && typeof p.valor === 'string' && ({ classe: ['trocar'], dano: ['trocar'] }[p.campo] ?? ['por', 'tirar']).includes(p.acao);
  return known ? { campo: p.campo, valor: p.valor.slice(0, 60), acao: p.acao } : null;
}
