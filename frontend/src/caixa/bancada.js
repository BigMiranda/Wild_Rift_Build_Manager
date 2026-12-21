// Rodada 37: the workbench's numbers (the Build screen and Comparar), pure; `npm test` (frontend/test/bancada.test.mjs).
// An exit carries its stats minute by minute (the app's planner, exported); the enemy changes the numbers where they
// are: its penetration cuts my resistances, and what I take depends on its mix of physical and magic damage.

/** pt-BR numbers: no decimals above 100, one below. */
export function num(v, casas = null) {
  if (v == null || Number.isNaN(v)) return '—';
  const d = casas ?? (Math.abs(v) >= 100 ? 0 : 1);
  return Number(v).toLocaleString('pt-BR', { minimumFractionDigits: 0, maximumFractionDigits: d });
}
export const pct = (f) => `${num(f * 100, 0)}%`;

/** The point of a series at a minute: the last one already reached (the first one before it starts). */
export function pontoEm(serie, minuto) {
  let best = serie?.[0] ?? null;
  for (const p of serie ?? []) if (p.m <= minuto + 1e-9) best = p;
  return best;
}

/** The share of damage a resistance takes away (negative resistance: more damage). */
export const reducao = (res) => (res >= 0 ? res / (100 + res) : 100 / (100 - res) - 1);

/** A resistance against penetration: the % first, then the flat part; penetration never takes it below zero. */
export function resistenciaContra(res, pctPen = 0, plana = 0) {
  if (!(res > 0)) return res ?? 0;
  return Math.max(0, res * (1 - (pctPen || 0) / 100) - (plana || 0));
}

const st = (p, k) => p?.s?.[k] ?? 0;

/** A damage mix {fisico, magico, verdadeiro} as shares that add up to 1 (a champion with none counts as physical). */
export function mistura(d) {
  const f = Math.max(0, d?.fisico ?? 0);
  const m = Math.max(0, d?.magico ?? 0);
  const v = Math.max(0, d?.verdadeiro ?? 0);
  const t = f + m + v;
  return t > 0 ? { fisico: f / t, magico: m / t, verdadeiro: v / t } : { fisico: 1, magico: 0, verdadeiro: 0 };
}

/**
 * What one side takes from the other at a moment: `alvo` and `atacante` are series points, `dano` the attacker's mix.
 * Gives the target's resistances before and after the attacker's penetration, and how much of the attacker's damage the
 * target's health holds (its health over the part of each hit that gets through).
 */
export function aguenta(alvo, atacante, dano) {
  const mix = mistura(dano);
  const arm = st(alvo, 'Armor');
  const rm = st(alvo, 'Magic Resistance');
  const armDepois = atacante ? resistenciaContra(arm, st(atacante, '% Armor Penetration'), st(atacante, 'Armor Penetration')) : arm;
  const rmDepois = atacante ? resistenciaContra(rm, st(atacante, '% Magic Penetration'), st(atacante, 'Magic Penetration')) : rm;
  const corte = 1 - Math.min(0.9, st(alvo, '% Damage Reduction') / 100);
  const passa = (mix.fisico * (1 - reducao(armDepois)) + mix.magico * (1 - reducao(rmDepois)) + mix.verdadeiro) * corte;
  const vida = st(alvo, 'Max Health');
  return {
    armadura: { antes: arm, depois: armDepois },
    rm: { antes: rm, depois: rmDepois },
    vida,
    vidaFisica: vida / Math.max(0.05, (1 - reducao(armDepois)) * corte),
    vidaMagica: vida / Math.max(0.05, (1 - reducao(rmDepois)) * corte),
    total: vida / Math.max(0.05, passa),
    mix,
  };
}

const forte = (a) => (a.vidaFisica >= a.vidaMagica * 1.08 ? 'físico' : a.vidaMagica >= a.vidaFisica * 1.08 ? 'mágico' : null);

/** The one-line summary without an enemy: what the build holds at the minute. */
export function resumoSozinho(p, nItens) {
  if (!p) return 'Sem números para este minuto.';
  const a = aguenta(p, null, { fisico: 1 });
  const f = forte(a);
  const itens = nItens === 0 ? 'sem item completo' : nItens === 1 ? '1 item completo' : `${nItens} itens completos`;
  return `Aos ${num(p.m, 0)} min (nível ${p.nv}, ${itens}): aguenta ${num(a.vidaFisica)} de dano físico e ${num(a.vidaMagica)} de dano mágico`
    + (f ? `; mais resistente a dano ${f}.` : '; tão resistente a um quanto ao outro.');
}

/**
 * The one-line summary against an enemy card: how much of the enemy's damage I hold against how much of mine it holds.
 * `eu`/`ele`: points at the same minute; `meuDano`/`danoDele`: the mixes.
 */
export function resumoContra(eu, ele, meuDano, danoDele, nomeInimigo) {
  if (!eu || !ele) return 'Sem números para este minuto.';
  const mim = aguenta(eu, ele, danoDele);
  const dele = aguenta(ele, eu, meuDano);
  const r = mim.total / Math.max(1, dele.total);
  const lado = r >= 1.15 ? `você aguenta ${num(r, 1)}× o que ele aguenta` : r <= 0.87 ? `ele aguenta ${num(1 / r, 1)}× o que você aguenta`
    : 'os dois aguentam quase o mesmo';
  return `Contra ${nomeInimigo} aos ${num(eu.m, 0)} min: você aguenta ${num(mim.total)} do dano dele e ele aguenta ${num(dele.total)} do seu; ${lado}.`;
}

/** The finished items bought by a minute (components left out). */
export function itensAte(compras, minuto, finais) {
  const ids = (compras ?? []).filter((c) => !c.comp && c.min <= minuto + 1e-9).map((c) => c.id);
  return finais ? ids.filter((id) => finais.has(id)) : ids;
}

/** The stats that differ between two points (Comparar shows only these), biggest change first. */
export function diferencas(a, b, stats, minimo = 0.5) {
  const out = [];
  for (const k of stats) {
    const va = st(a, k);
    const vb = st(b, k);
    if (Math.abs(va - vb) >= minimo) out.push({ stat: k, a: va, b: vb, delta: vb - va, rel: Math.abs(vb - va) / Math.max(1, Math.abs(va), Math.abs(vb)) });
  }
  return out.sort((x, y) => y.rel - x.rel);
}

/** Items in one list and not in the other (a repeated item counts twice). */
export function soEmUm(a, b) {
  const resto = [...(b ?? [])];
  const so = [];
  for (const x of a ?? []) {
    const i = resto.indexOf(x);
    if (i >= 0) resto.splice(i, 1);
    else so.push(x);
  }
  return so;
}
