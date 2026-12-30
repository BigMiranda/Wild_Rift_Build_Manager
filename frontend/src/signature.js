/**
 * Rodada 40: how a champion deals damage and stays alive (`/api/assinaturas/{code}`), pure (`npm test`). The numbers are
 * measured (assinatura_medida_<patch>.yml); here they are read for the open build and the enemies chosen. The formulas
 * mirror SignatureModel (fixture test/assinatura-paridade.json).
 */

export const TYPES = ['fisico', 'magico', 'verdadeiro'];
export const SURVIVAL = ['vida', 'resistencias', 'cura', 'escudo'];
export const MINUTES = [6, 12, 20];

/** The measured minute closest to `minute`. */
export const measuredAt = (minute) => MINUTES.reduce((a, b) => (Math.abs(b - minute) < Math.abs(a - minute) ? b : a));

/** The health of the target a reading is put on. */
const REFERENCE = 2000;

/**
 * A reading with the type of damage counted in real matches (`real` = {jogos, tipo}; the simulator misses it by four
 * times more): each type's rate is scaled to its part, and the whole damage stays the measured one.
 */
export function typed(s, real) {
  if (!s || !real) return s;
  const dealt = Object.fromEntries(TYPES.map((t) => [t, Math.max(0, on(s.ritmo[t], REFERENCE) - s.ritmo[t][4])]));
  const all = sum(Object.values(dealt));
  const ritmo = {};
  for (const t of TYPES) {
    const want = all * real.tipo[t];
    const [flat, max, moving, ignores, idle] = s.ritmo[t];
    // a type the simulator hardly saw has no rate to scale: it comes in as a flat one
    const k = dealt[t] > 0.02 * all ? want / dealt[t] : null;
    ritmo[t] = k === null ? [want, 0, 0, 0, 0] : [flat * k, max * k, moving * k, ignores, idle * k];
  }
  return { ...s, tipo: real.tipo, ritmo };
}

/** Whole percentages that add up to 100 (the largest remainders get what the rounding left). */
export function parts(shares, keys) {
  const raw = keys.map((k) => 100 * (shares?.[k] ?? 0));
  const out = raw.map(Math.floor);
  const missing = Math.round(raw.reduce((a, b) => a + b, 0)) - out.reduce((a, b) => a + b, 0);
  raw.map((v, i) => [v - out[i], i]).sort((a, b) => b[0] - a[0]).slice(0, Math.max(0, missing)).forEach(([, i]) => { out[i] += 1; });
  return keys.map((key, i) => ({ key, pct: out[i] }));
}

/** What is said of the damage, the strongest first: [{ k, pct }]. */
export function damagePhrases(s) {
  const top = [...TYPES].sort((a, b) => s.tipo[b] - s.tipo[a])[0];
  const out = [{ k: `tipo.${top}`, pct: Math.round(100 * s.tipo[top]) }];
  if (s.cresce.vida_max >= 0.15) out.push({ k: 'vida_max', pct: Math.round(100 * s.cresce.vida_max) });
  if (s.explosao >= 2) out.push({ k: 'explosao' });
  else if (s.explosao > 0 && s.explosao < 1.3) out.push({ k: 'longa' });
  return out;
}

/** What answers that damage (the relations of formas_dano_vida: what each way of surviving answers and what passes it). */
export function answers(s) {
  const out = [];
  if (s.tipo.fisico >= 0.35) out.push('armadura');
  if (s.tipo.magico >= 0.35) out.push('rm');
  if (s.tipo.verdadeiro >= 0.15) out.push('verdadeiro');
  if (s.cresce.vida_max >= 0.15) out.push('vida_max');
  if (s.explosao >= 2) out.push('explosao');
  else if (s.explosao > 0 && s.explosao < 1.3) out.push('continuo');
  return out;
}

/** What is said of how it stays alive: the largest part, then heals and shields when they weigh. */
export function survivalPhrases(s) {
  const top = [...SURVIVAL].sort((a, b) => s.sobrevive[b] - s.sobrevive[a])[0];
  const out = [{ k: `vive.${top}`, pct: Math.round(100 * s.sobrevive[top]) }];
  const extra = s.sobrevive.cura + s.sobrevive.escudo;
  if (top !== 'cura' && top !== 'escudo' && extra >= 0.15) out.push({ k: 'corta', pct: Math.round(100 * extra) });
  return out;
}

const on = ([flat, max, moving], health) => flat + max * health + (moving * health) / 2;

/** The part of the victim's bar the attacker takes in a second, by type, with a match's basic attacks. */
function part(attacker, victim, type) {
  const r = attacker.ritmo[type];
  const armor = victim.resistencia[type];
  const holds = (victim.aguenta[type] * (100 + armor * (1 - r[3]))) / (100 + armor);
  return (on(r, victim.vida) - r[4]) / Math.max(1, holds);
}

const sum = (list) => list.reduce((a, b) => a + b, 0);

/** Seconds until these enemies, all on it and hitting everything, bring the victim down. */
export const standing = (enemies, victim) => 1 / Math.max(1e-6, sum(enemies.flatMap((e) => TYPES.map((t) => part(e, victim, t)))));

/** What each type weighs in bringing it down (adds up to 1). */
export function pressure(enemies, victim) {
  const by = TYPES.map((t) => sum(enemies.map((e) => part(e, victim, t))));
  const all = sum(by);
  return Object.fromEntries(TYPES.map((t, i) => [t, all > 0 ? by[i] / all : 0]));
}

function withMore(v, health, armor, mr) {
  const more = { fisico: armor, magico: mr, verdadeiro: 0 };
  const out = { vida: v.vida + health, resistencia: {}, aguenta: {} };
  for (const t of TYPES) {
    const had = v.resistencia[t];
    out.resistencia[t] = had + more[t];
    out.aguenta[t] = (((v.aguenta[t] * out.vida) / v.vida) * (100 + had + more[t])) / (100 + had);
  }
  return out;
}

/** How many times longer it stands after `gold` only in health, only in armor, only in magic resist. */
export function closes(enemies, victim, prices, gold = 1000) {
  const now = standing(enemies, victim);
  return {
    vida: standing(enemies, withMore(victim, gold / prices.vida, 0, 0)) / now,
    armadura: standing(enemies, withMore(victim, 0, gold / prices.armadura, 0)) / now,
    rm: standing(enemies, withMore(victim, 0, 0, gold / prices.rm)) / now,
  };
}

/** Below this gap between the best and the second, no defense is better than another. */
export const SAME = 0.03;

/** { best, second, same } of {@link closes}. */
export function bestDefense(gains) {
  const order = Object.entries(gains).sort((a, b) => b[1] - a[1]);
  return { best: order[0][0], gain: order[0][1], second: order[1][0], same: order[0][1] / order[1][1] - 1 < SAME };
}

/**
 * The champion with the open build: its health and resistances of the minute (`total`, `cut` = the % each type loses, as
 * format.js damageCut) in place of the measured build's; what its heals and shields add (measured) stays in proportion.
 */
export function withBuild(measured, total, cut) {
  const vida = total?.['Max Health'];
  if (!vida) return measured;
  const out = { ...measured, vida, resistencia: {}, aguenta: {} };
  for (const t of TYPES) {
    const extra = measured.aguenta[t] / ((measured.vida * (100 + measured.resistencia[t])) / 100);
    const passes = t === 'verdadeiro' ? 1 : Math.max(0.05, 1 - cut[t] / 100);
    out.resistencia[t] = 100 / passes - 100;
    out.aguenta[t] = (vida / passes) * extra;
  }
  return out;
}

/** The items of a confirmed order, among those the champion's players buy: [{ id, name }], the best per gold first. */
export function order(side, ids, itemsById, limit = 5) {
  if (!side?.confirmada) return [];
  const bought = new Map(ids.map((id) => [itemsById.get(id)?.name, id]));
  return Object.keys(side.itens).filter((n) => bought.has(n)).slice(0, limit).map((name) => ({ id: bought.get(name), name }));
}
