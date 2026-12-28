import { t } from './i18n.js';
import { mmss } from './format.js';
import { subjectOf } from './guideTree.js';

/** The values a guide's conditions are made of (the names the backend compares with) and how the tree writes them. */
export const CLASSES = ['Tanque', 'Lutador', 'Assassino', 'Atirador', 'Mago', 'Controlador'];
/** The wiki's subclasses, as the champions' seed has them. */
export const SUBCLASSES = ['Vanguarda', 'Guardião', 'Colosso', 'Mergulhador', 'Escaramuçador', 'Artilharia', 'Explosivo', 'Mago de Batalha', 'Encantador', 'Captor'];
export const MECHANICS = ['cura', 'escudos', 'linha_de_frente', 'linha_sem_fuga', 'saltos_curtos', 'projeteis', 'dano_pct_vida', 'item_feridas', 'item_corta_escudo', 'item_de_lentidao', 'anula_projetil', 'split'];
/** Rodada 39: what a champion "tem" besides the mechanics: penetration, resistance reduction, damage types. */
export const PENETRATION = ['pen_pct', 'pen_fixa', 'red_pct', 'red_fixa'];
export const DAMAGE_KINDS = ['dano_fisico', 'dano_magico', 'dano_verdadeiro'];
/** The power timing (PowerCurveCatalog's keys): the shape of the curve, the marks and the peak by finished items. */
export const POWER_SHAPES = ['cedo', 'sempre', 'meio', 'fim'];
export const POWER_MARKS = ['vantagem', 'acumulos'];
export const POWER_PEAKS = ['pico_1', 'pico_2', 'pico_3', 'pico_4'];
export const WHO_SCALES = ['nos', 'eles', 'parelho'];
export const PURPOSES = ['controle_e_protecao', 'anti_carregador', 'linha_de_frente_que_inicia', 'dano_sustentado_ataques', 'rajada', 'dano_continuo_habilidades', 'duelista_lateral'];
/** The lane styles of a match (macro_<patch>.yml, estilos_rota): what a seat's style is compared with. */
export const LANE_STYLES = ['padrao', 'trocas_curtas', 'trocas_longas', 'recuado', 'pressao', 'roaming', 'ganks', 'visao'];
export const LANES = ['Barão', 'Selva', 'Meio', 'Dragão', 'Suporte'];
/** The condition types whose value may be several, any of them (Guide.anyOf). */
export const MANY = /_(subclasse|mecanica|perfil|campeao|poder)$/;

/** Rodada 34, part 2: the groups of champions by key (the library), kept here once loaded so the tree writes their names. */
export const GROUPS = new Map();
export const setGroups = (list) => { GROUPS.clear(); (list ?? []).forEach((g) => GROUPS.set(g.chave, g)); };
export const groupName = (key) => GROUPS.get(key)?.nome ?? String(key ?? '—');

const name = (prefix, v) => {
  const s = t(`${prefix}.${v}`);
  return s === `${prefix}.${v}` ? String(v ?? '—').replace(/_/g, ' ') : s;
};
export const purposeName = (v) => name('g.purp', v);
/** A threat profile's label and a game plan, by their keys (the seeds' names). */
export const profileName = (v) => name('g34.profile', v);
export const planName = (v) => name('g34.plan', v);
export const styleName = (v) => name('g.style', v);
export const mechName = (v) => name('guide.mech', v);
export const powerName = (v) => name('g.pow', v);
export const archName = (v) => name('arch', v);
export const valuesOf = (c) => String(c?.value ?? '').split(',').map((x) => x.trim()).filter(Boolean);

const or = (list) => (list.length ? list.join(` ${t('g.w.or')} `) : '—');
const cap = (s) => (s ? s[0].toUpperCase() + s.slice(1) : s);
export const damageName = (v) => ({ fisico: t('g.w.physical'), magico: t('g.w.magic'), misto: t('g.w.mixed') }[v] ?? v);

/** A way of a fork in a few words ("Mago", "2 ou mais: com cura"); null = the default way. The subject is on the fork. */
export function wayText(c, itemName = (id) => `item ${id}`) {
  if (!c) return t('g.otherwise');
  const v = valuesOf(c);
  const many = (s) => (c.count > 1 ? t('g.w.many', { n: c.count, v: s }) : cap(s));
  const type = String(c.type ?? '');
  switch (type) {
    case 'proposito': return purposeName(c.value);
    case 'estilo': return styleName(c.value);
    case 'rota':
    case 'adversario_rota': return String(c.value ?? '—');
    case 'ouro': return t(c.value === 'atras' ? 'g.w.behind' : 'g.w.ahead');
    case 'minuto': return `${t(c.op === '<' ? 'g.minuteBefore' : 'g.minuteFrom')} ${c.number ?? 0} min`;
    case 'se_demorar': return t(`g.late.${c.value}`);
    case 'meu_pico': return t(c.count === 1 ? 'g.w.peakOne' : 'g.w.peak', { level: c.number ?? 1, items: c.count ?? 0 });
    case 'situacao': return cap(String(c.value ?? '—'));
    case 'hipotese': return c.value ? cap(String(c.value)) : t('g.w.hypothesis');
    case 'item_adversario': return cap(t('g.w.item', { v: c.itemId ? itemName(c.itemId) : '—' }));
    case 'inimigos_arquetipo': return many(t('g.w.build', { v: archName(c.value) }));
    case 'adversario_campeao': return or(v);
    case 'inimigos_campeao':
    case 'aliado_campeao': return many(or(v));
    case 'grupo': return t('g34.w.group', { v: groupName(c.value) });
    case 'inimigos_grupo':
    case 'aliados_grupo': return many(t('g34.w.group', { v: groupName(c.value) }));
    default:
  }
  if (type.endsWith('_dano')) return many(damageName(c.value));
  if (type.endsWith('_classe') || type.endsWith('_subclasse')) return many(or(v));
  if (type.endsWith('_poder')) return many(or(v.map(powerName)));
  if (type.endsWith('_mecanica')) return many(t('g.w.with', { v: or(v.map(mechName)) }));
  if (type.endsWith('_perfil')) return many(t('g.w.with', { v: or(v.map(profileName)) }));
  return `${type || '?'} ${c.value ?? ''}`.replace(/_/g, ' ');
}

/** The question a fork asks. */
export const askText = (c) => t(`g.subj.${subjectOf(c)}.ask`);

/** A condition on its own, with its subject ("Adversário de rota: Mago"). */
export const fullText = (c, itemName) => `${t(c?.type === 'se_demorar' ? 'g.powerLate' : `g.subj.${subjectOf(c)}`)}: ${wayText(c, itemName)}`;

/** A purchase moment in words: "às 9:30" / "2:00 depois da compra anterior". */
export const momentText = (n) => (n.atMinute != null ? t('g.momentAt', { time: mmss(n.atMinute) }) : t('moment.afterRule', { time: mmss(n.afterMinutes ?? 0) }));
