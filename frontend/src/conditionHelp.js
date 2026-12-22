/**
 * Rodada 39: what a guide's condition includes, for its explanation: a short text per value, the champions that fit it and
 * why. The champions are `GET /api/guides/exemplos`'s (ChampionExamples), judged by the same rule the guide is read with
 * (guideShape.holds). Pure (`npm test`); the drawing is components/guide/ConditionHelp.jsx.
 */
import { holds } from './guideShape.js';
import { t } from './i18n.js';
import { archName, CLASSES, damageName, groupName, GROUPS, mechName, POWER_MARKS, powerName, POWER_SHAPES, purposeName, styleName, valuesOf, wayText } from './guideWords.js';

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
export const plain = (s) => (s ? s.replace(/\s*\(\{n[íi]vel\}\)/g, '').replace(/\{n[íi]vel\}/g, '').replace(/\{([^}]+)\}/g, ' $1').replace(/ {2,}/g, ' ').trim() : s);

const text = (key) => { const s = t(key); return s === key ? null : s; };

/** One value in words: { value, title, text } (`profiles`: the threat labels, key -> { nome, dica }). */
export function explain(type, value, profiles = {}) {
  switch (kindOfType(type)) {
    case 'classe': return CLASSES.includes(value) ? { value, title: value, text: text(`gh.classe.${value}`) } : { value, title: value, text: t('gh.campeao') };
    case 'subclasse': return { value, title: value, text: text(`gh.sub.${value}`) };
    case 'mecanica': return { value, title: mechName(value), text: text(`gh.tem.${value}`) };
    case 'dano': return { value, title: damageName(value), text: text(`gh.dano.${value}`) };
    case 'perfil': return { value, title: profiles[value]?.nome ?? String(value).replace(/_/g, ' '), text: profiles[value]?.dica ?? null };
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
      if (!known.length) return [{ label: mechName(v), text: (x.subclasses ?? []).join(', ') || x.classe }];
      return known.map((m) => ({ label: mechName(v), where: m.onde, name: m.nome, itemId: m.itemId ?? null, text: plain(m.texto) }));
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
  if (kind === 'proposito') return [{ label: [x.classe, ...(x.subclasses ?? [])].filter(Boolean).join(' · ') }];
  if (kind === 'item_adversario') return [{ label: t('gh.usual'), where: 'item', itemId: c.itemId }];
  return [{ label: [x.classe, ...(x.subclasses ?? [])].filter(Boolean).join(' · ') }];
}
