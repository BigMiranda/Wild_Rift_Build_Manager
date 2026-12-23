/**
 * The champion's page, pure (docs/reconstrucao.md; `npm test`): the build for the enemies chosen, and what each side
 * takes from the other by the sheet. The swaps come from the backend (ChampionPageService), only the ones whose
 * hypothesis holds in the real matches; here they are applied to who is on the other side.
 */

/** Whether a champion (its row in the grid's index) is of the kind a rule counts. */
const KIND = {
  magico: (e) => e.dano === 'magico',
  magico_frageis: (e) => e.dano === 'magico',
  cura: (e) => (e.tem ?? []).includes('cura'),
  tanques: (e) => e.classe === 'Tanque',
};

export const countOf = (rule, enemies) => enemies.filter((e) => KIND[rule]?.(e)).length;

/**
 * A path's items for the enemies chosen: { items: [{ id, ..., from, rule }], active: [{ rule, count, swaps, has }] }.
 * A slot changes once: the first rule that asks for it wins, and an item never comes in twice.
 */
export function adaptPath(path, rules, enemies) {
  const items = path.itens.map((i) => ({ ...i }));
  const active = [];
  for (const m of path.muda ?? []) {
    const rule = rules.find((r) => r.chave === m.regra);
    const count = rule ? countOf(rule.chave, enemies) : 0;
    if (!rule || count < rule.aPartirDe) continue;
    const swaps = [];
    for (const s of m.trocas ?? []) {
      const at = items.findIndex((i) => i.id === s.sai && i.from == null);
      if (at < 0 || items.some((i) => i.id === s.entra)) continue;
      items[at] = { id: s.entra, bota: items[at].bota, nucleo: false, from: s.sai, rule: rule.chave };
      swaps.push(s);
    }
    active.push({ rule: rule.chave, count, swaps, has: m.jaTem ?? [] });
  }
  return { items, active };
}

/** A path's build with other items in the same order. */
export const withItems = (build, items) => ({
  ...build,
  steps: items.map((i) => ({ itemId: i.id, includeConditional: true })),
});

/** Resistance left of `resist` after the attacker's penetration (DamageRules.mitigation: % first, then flat). */
const left = (resist, pct, flat) => (resist > 0 ? Math.max(0, resist * (1 - pct / 100) - flat) : resist);
const passes = (resist) => (resist >= 0 ? 100 / (100 + resist) : 2 - 100 / (100 - resist));

/** The part (0-1) of `from`'s damage that gets through `to`; `kind` fisico | magico | misto (half of each). */
export function through(from, to, kind) {
  const n = (total, stat) => total?.[stat] ?? 0;
  const physical = passes(left(n(to, 'Armor'), n(from, '% Armor Penetration'), n(from, 'Armor Penetration')));
  const magic = passes(left(n(to, 'Magic Resistance'), n(from, '% Magic Penetration'), n(from, 'Magic Penetration')));
  return kind === 'fisico' ? physical : kind === 'magico' ? magic : (physical + magic) / 2;
}

/** How much damage of that kind it takes to bring `to` down, by health and resistance alone. */
export const holds = (from, to, kind) => (to?.['Max Health'] ?? 0) / through(from, to, kind);

/** The matches of a champion among the user's: { all, wins, losses, last } (the newest first). */
export function myMatches(list, name, last = 6) {
  const all = (list ?? []).filter((m) => m.meu_campeao === name && !m.colega);
  const sorted = [...all].sort((a, b) => String(b.data_hora ?? '').localeCompare(String(a.data_hora ?? '')));
  return {
    all: all.length,
    wins: all.filter((m) => m.resultado === 'vitoria').length,
    losses: all.filter((m) => m.resultado === 'derrota').length,
    last: sorted.slice(0, last),
  };
}

/** The five enemies of a match, in the lanes' order. */
export const enemiesOf = (m) => {
  const mine = m.meu_lado ?? 'a';
  const side = mine === 'a' ? 'i' : 'a';
  return [1, 2, 3, 4, 5].map((n) => m.campeoes?.[`${side}${n}`]).filter(Boolean);
};

const plain = (s) => String(s ?? '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^a-z0-9]+/g, '');

/** The grid's champions by the text and the lane; a name that starts with the text comes first. */
export function search(list, text, lane) {
  const q = plain(text);
  const hit = list.filter((c) => (!lane || (c.rotas ?? []).includes(lane)) && plain(c.nome).includes(q));
  return q ? hit.sort((a, b) => plain(b.nome).startsWith(q) - plain(a.nome).startsWith(q)) : hit;
}
