// The damage aimed at the champions before mitigation, per player of a real match (Partidas > Partida > Dano). Pure.

export const DAMAGE_TYPES = ['fisico', 'magico', 'verdadeiro'];
const PRE_TIP = 'Dano pré-mitigação sofrido';

/**
 * The potential damage of each player: what it aimed at the enemy champions before their armor, resistances and
 * reductions, read from each victim's "Dano pré-mitigação sofrido" tooltip (who hit it, by type), next to what got
 * through (its "Dano causado" tooltip), both by type. Victims whose tooltip was not read count as nothing.
 * `executions` ({victim: {attacker: amount}}, from the backend's PreMitigation) is the true damage A Coletora's
 * executions added to those tooltips: it is taken off.
 */
export function potentialDamage(players, executions = {}) {
  const out = Object.fromEntries(players.map((p) => [p.jogador, { fisico: 0, magico: 0, verdadeiro: 0, total: 0, to: {}, real: 0, dealt: { fisico: 0, magico: 0, verdadeiro: 0 } }]));
  let read = 0;
  for (const v of players) {
    const lines = v.medidas?.dicas?.dano_sofrido?.[PRE_TIP]?.linhas ?? [];
    if (lines.length) read += 1;
    for (const l of lines) {
      const a = out[l.jogador];
      if (!a) continue;
      const extra = Number(executions?.[v.jogador]?.[l.jogador] ?? 0);
      const value = Math.max(0, Number(l.valor ?? 0) - extra);
      for (const k of DAMAGE_TYPES) a[k] += Number(l.dano?.[k] ?? 0) - (k === 'verdadeiro' ? extra : 0);
      a.total += value;
      a.to[v.jogador] = value;
    }
  }
  for (const p of players) {
    for (const l of p.medidas?.dicas?.geral?.['Dano causado']?.linhas ?? []) {
      const a = out[p.jogador];
      a.real += Number(l.valor ?? 0);
      // a line without its split (bar not measured) counts as its whole value of no type: kept apart by the chart
      if (l.dano) for (const k of DAMAGE_TYPES) a.dealt[k] += Number(l.dano[k] ?? 0);
    }
  }
  return { by: out, read };
}
