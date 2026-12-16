/**
 * The general confirmation of the real matches' readings (pure, tested by `npm test`): no match asks for its own
 * confirmation; the screen confirms them all at once and shows only the cases that do not fit the others, each one a
 * click away from its fix.
 */

export const KEYS = ['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5'];
export const SLOTS = { itens: 6, runas: 5, feiticos: 2 };
// the reader's distance past which an icon is worth a look (it was accepted only for being ahead of the second one)
export const DOUBT = { itens: 0.55, runas: 0.5, feiticos: 0.5 };
// a champion suggestion is taken as it is when it comes from a confirmed portrait this close, or from the seed's icon this close
export const CHAMPION_OK = { confirmado: 0.3, referencia: 0.15 };

/** The six item slots as the game shows them: the boots always in the last one, the other items in the first five. */
export const BOOT_SLOT = 5;
export function itemSlots(list, nameOf, boots) {
  const isBoot = (e) => !!boots?.has(nameOf(e));
  const rest = list.filter((e) => e != null && nameOf(e) && !isBoot(e));
  const boot = list.find((e) => e != null && isBoot(e));
  const out = rest.slice(0, BOOT_SLOT);
  while (out.length < BOOT_SLOT) out.push(null);
  out.push(boot ?? rest[BOOT_SLOT] ?? null);
  return out;
}

/**
 * Where the reader looked for one icon (mirror of tools/leitor/partida.py, on its 2756 x 1268 screen): the screen it
 * read (`print`: the file's name start; items and runes from the side columns, the same on every player's tab, so the
 * player's own tab is shown; spells from the scoreboard) and the icon's box as fractions of the screen {x, y, w, h}.
 * `slot` is the game's slot (items: the boots in the 6th, as `itemSlots` puts them). Null for an unknown kind or slot.
 */
const SCREEN = { w: 2756, h: 1268 };
const SIDE_ROWS = [280, 455, 630, 805, 980];
const ITEM_X = { a: 365, i: 2280 };
const RUNE_X = { a: [390, 450, 504, 558, 614], i: [2299, 2357, 2411, 2465, 2520] };
const RUNE_R = [30, 25, 25, 25, 25];
const SPELL_X = { a: 754, i: 1882 };
const SPELL_Y = [270, 440, 610, 780, 950];
export function iconBox(kind, k, slot) {
  const side = k?.[0];
  const n = Number(k?.slice(1)) - 1;
  if (!(side in ITEM_X) || !(n >= 0 && n < 5) || !(slot >= 0 && slot < (SLOTS[kind] ?? 0))) return null;
  if (kind === 'itens') {
    const x = ITEM_X[side] + 51 * slot;
    return { print: `30-item-${k}`, box: frac(x, SIDE_ROWS[n] - 20, x + 41, SIDE_ROWS[n] + 21) };
  }
  if (kind === 'runas') {
    const [x, y, r] = [RUNE_X[side][slot], SIDE_ROWS[n], RUNE_R[slot]];
    return { print: `20-runa-${k}`, box: frac(x - r, y - r, x + r, y + r) };
  }
  const [x, y, r] = [SPELL_X[side], SPELL_Y[n] + 66 * slot, 20];
  return { print: '01-placar', box: frac(x - r, y - r, x + r, y + r) };
}

/**
 * The Dados tab's views and their cells (mirror of tools/coletor/telas.yml › estatisticas.dados, read by
 * tools/leitor/ler_print.py › cell_box; test/readingCheck.test.mjs checks it against the yml): the views in the menu's
 * order (the screens are `10-dados-<i>-<view>`), each view's columns, the columns' x per side and the rows' y.
 */
export const DADOS_VIEWS = ['geral', 'equipe', 'dano_causado', 'dano_sofrido', 'ouro', 'visao', 'exp'];
export const DADOS_TITLES = {
  geral: ['Dano causado', 'Total de dano sofrido', 'Total de cura e Escudo', 'Participação em confrontos de equipe', 'Total de ouro'],
  equipe: ['Participação em confrontos de equipe', 'Total de cura e Escudo', 'Duração do Controle de Grupo', 'Participação no controle de Dragões', 'Roubos de Dragão'],
  dano_causado: ['Dano', 'Multiplicador de conversão de dano', 'Abates de Campeões', 'Abates solo', 'Dano a estruturas'],
  dano_sofrido: ['Total de dano sofrido', 'Dano pré-mitigação sofrido', 'Dano sofrido por morte', 'Taxa de mitigação de dano', 'Mortes de alto valor'],
  ouro: ['Total de ouro', 'Abates de Campeões', 'Abates de tropas', 'Abates de monstros', 'Torres destruídas'],
  visao: ['Placar de Visão', 'Sentinelas posicionadas', 'Sentinelas destruídas'],
  exp: ['EXP total', 'Abates de Campeões', 'Abates de tropas', 'Abates de monstros', 'Assistências'],
};
export const DADOS_LAYOUTS = {
  cinco: { a: [480, 670, 860, 1048, 1236], i: [1648, 1838, 2028, 2216, 2404] },
  tres: { a: [480, 794, 1110], i: [1648, 1962, 2276] },
};
export const DADOS_ROWS = [346, 504, 662, 820, 980];
// the Item and Rune tabs' middle panel (mirror of tools/leitor/estatisticas.py › LAYOUT): each row's centre, its half
// height, and from the row's icon to the right end of its numbers
const PANEL = {
  itens: { rows: [245, 395, 539, 684, 827, 971], half: 72, x: [790, 1885] },
  runas: { rows: [257, 428, 613, 786, 959], half: 86, x: [860, 1900] },
};
const frac = (x0, y0, x1, y1) => ({ x: x0 / SCREEN.w, y: y0 / SCREEN.h, w: (x1 - x0) / SCREEN.w, h: (y1 - y0) / SCREEN.h });

/** The box the reader read one Dados cell from (the number and its %, above the bar), or null. */
export function cellBox(view, k, column) {
  const titles = DADOS_TITLES[view];
  const col = typeof column === 'number' ? column : titles?.indexOf(column);
  const xs = DADOS_LAYOUTS[titles?.length === 3 ? 'tres' : 'cinco'][k?.[0]];
  const row = Number(k?.slice(1)) - 1;
  if (!xs || !(col >= 0 && col < xs.length) || !(row >= 0 && row < 5)) return null;
  const x0 = xs[col] - 62;
  const x1 = col + 1 < xs.length ? xs[col + 1] - 66 : x0 + (xs[1] - xs[0]) - 6;
  return frac(x0, DADOS_ROWS[row] - 36, x1, DADOS_ROWS[row] - 12);
}

/**
 * The game's screens of a place being corrected (ReadingFix), each with the boxes the reader read there:
 * [{print, boxes: [{box, label}]}]. A K / D / A is not read from the scoreboard (shown as it is) but from the Dados
 * cells of kills, damage taken and damage taken per death; a Dados cell is its own box; the Item / Rune tab's numbers are
 * the row of the middle panel (the reader's rows with an icon, in order).
 */
export function spotShots(spot) {
  const dados = (view) => `10-dados-${DADOS_VIEWS.indexOf(view)}-${view}`;
  const cells = (view, cols) => ({ print: dados(view), boxes: cols.map((c) => ({ box: cellBox(view, spot.k, c), label: c })).filter((b) => b.box) });
  if (spot.tipo === 'kda') {
    return [{ print: '01-placar', boxes: [] }, cells('dano_causado', ['Abates de Campeões']),
      cells('dano_sofrido', ['Total de dano sofrido', 'Dano sofrido por morte'])];
  }
  if (spot.tipo === 'celula') return [cells(spot.visao, [spot.coluna])];
  const p = PANEL[spot.aba === 'runas' ? 'runas' : 'itens'];
  const y = p.rows[Number(spot.linha)];
  const print = `${spot.aba === 'runas' ? '20-runa' : '30-item'}-${spot.k}`;
  return [{ print, boxes: y == null ? [] : [{ box: frac(p.x[0], y - p.half, p.x[1], y + p.half), label: spot.nome ?? null }] }];
}

/** The shop's exclusive groups a player's items break: [{group, items}]. */
export function exclusiveClashes(names, groups) {
  const by = {};
  for (const n of new Set((names ?? []).filter(Boolean))) {
    for (const g of groups?.[n] ?? []) (by[g] ??= []).push(n);
  }
  return Object.entries(by).filter(([, items]) => items.length > 1).map(([group, items]) => ({ group, items }));
}

const parse = (s) => {
  if (s && typeof s === 'object') return s;
  try {
    return JSON.parse(s ?? '{}');
  } catch {
    return {};
  }
};

/** Whether a champion suggestion is sure enough to be confirmed with the rest. */
export function championSure(sug) {
  if (!sug?.campeao) return false;
  const limit = CHAMPION_OK[sug.fonte];
  return limit != null && Number(sug.distancia) <= limit;
}

/**
 * The cases of one imported match (the `/api/partidas-importadas/{id}` payload) that do not fit: a champion missing,
 * unsure or repeated in the match; an icon read with doubt; items the shop never sells together. A player already
 * confirmed and a kind already corrected by the user are left alone.
 */
export function matchCases(m, cat) {
  const out = [];
  const players = Object.fromEntries((m?.jogadores ?? []).map((p) => [`${p.lado}${p.n}`, p]));
  const fixes = m?.anotacao?.correcoes ?? {};
  const seen = {};
  for (const k of KEYS) {
    const c = players[k]?.campeao;
    if (c) (seen[c] ??= []).push(k);
  }
  for (const k of KEYS) {
    const p = players[k];
    if (!p) continue;
    const champ = p.campeao || null;
    const sug = m.sugestoes?.[k];
    const base = { partida: m.id, data_hora: m.data_hora, k, campeao: champ };
    if (!champ) out.push({ ...base, kind: 'campeao', reason: 'falta', options: sug?.opcoes ?? [] });
    else if (seen[champ]?.length > 1) out.push({ ...base, kind: 'campeao', reason: 'repetido', options: sug?.opcoes ?? [] });
    else if (p.confirmado !== 1 && !(championSure(sug) && sug.campeao === champ)) {
      out.push({ ...base, kind: 'campeao', reason: 'incerto', distancia: sug?.distancia, fonte: sug?.fonte, options: sug?.opcoes ?? [] });
    }
    const x = parse(p.medidas);
    for (const kind of Object.keys(SLOTS)) {
      if (fixes[k]?.[kind]) continue;
      let read = x.equipamento?.[kind] ?? [];
      if (kind === 'itens') read = itemSlots(read, (e) => e?.nome, cat?.boots);
      read.forEach((r, slot) => {
        if (r?.nome && Number(r.distancia) > DOUBT[kind]) {
          out.push({ ...base, kind, reason: 'incerto', slot, read: r.nome, distancia: r.distancia });
        }
      });
      if (kind === 'itens') {
        for (const c of exclusiveClashes(read.map((r) => r?.nome), cat?.groups)) {
          out.push({ ...base, kind, reason: 'conflito', slot: read.findIndex((r) => r?.nome === c.items[1]), read: c.items.join(' + '), group: c.group });
        }
      }
    }
  }
  return out;
}

/**
 * The cases of many matches put side by side: a champion's unsure readings grouped by the champion read (the portraits
 * that do not look like the others stand out), the icons by the name read. Groups with more cases first.
 */
export function groupCases(cases) {
  const by = new Map();
  for (const c of cases) {
    const key = c.kind === 'campeao' ? `campeao|${c.reason === 'falta' ? '' : c.campeao}` : `${c.kind}|${c.reason}|${c.read}`;
    if (!by.has(key)) by.set(key, { key, kind: c.kind, name: c.kind === 'campeao' ? c.campeao : c.read, cases: [] });
    by.get(key).cases.push(c);
  }
  return [...by.values()].sort((a, b) => b.cases.length - a.cases.length || String(a.name ?? '').localeCompare(String(b.name ?? '')));
}

/**
 * K / D / A of a player from what the reader read (the scoreboard's own numbers are not read): kills from the Dados
 * cell, deaths from the damage taken over the damage taken per death (minus one), assists from the kill participation over the
 * team's kills. Null where the numbers are missing.
 */
export function kdaOf(x, teamKills) {
  // the user's correction (a report with the right K / D / A, backend ReadingReports) wins over the derived numbers
  if (x?.kda) return { kills: x.kda.abates ?? null, deaths: x.kda.mortes ?? null, assists: x.kda.assistencias ?? null, fixed: true };
  const v = (view, col) => {
    const c = x?.[view]?.[col];
    return c?.valor != null ? Number(c.valor) : null;
  };
  const kills = v('dano_causado', 'Abates de Campeões');
  const taken = v('dano_sofrido', 'Total de dano sofrido') ?? v('geral', 'Total de dano sofrido');
  const perDeath = v('dano_sofrido', 'Dano sofrido por morte');
  // the game divides the damage taken by deaths + 1 (checked on the scoreboards: 22809 / 3802 = 6 for 5 deaths)
  const deaths = taken != null && perDeath != null && perDeath > 0 ? Math.max(0, Math.round(taken / perDeath) - 1) : null;
  const kp = x?.geral?.['Participação em confrontos de equipe']?.pct ?? x?.equipe?.['Participação em confrontos de equipe']?.pct;
  const assists = kp != null && kills != null && teamKills > 0 ? Math.max(0, Math.round((Number(kp) * teamKills) / 100 - kills)) : null;
  return { kills, deaths, assists };
}

// more deaths than this in one match is a misreading (the most seen in the collected matches is 16)
export const MAX_DEATHS = 25;

/**
 * The numbers of one match worth a look, from the screen's players ({k: {x, kda}}, MatchBoard's useBoard): a K / D / A
 * that cannot be (deaths missing or past MAX_DEATHS) and a Dados cell left empty (no value, or no percentage in a column
 * of percentages only) while at least five players' cells of the same column have it (Jhin's damage, 15/12/2026). What
 * the user corrected is left alone.
 */
export function numberCases(players) {
  const out = [];
  const keys = KEYS.filter((k) => players?.[k]);
  for (const k of keys) {
    const p = players[k];
    if (!p.kda?.fixed && (p.kda?.deaths == null || p.kda.deaths > MAX_DEATHS)) {
      out.push({ k, tipo: 'kda', reason: p.kda?.deaths == null ? 'falta' : 'impossivel', lido: p.kda });
    }
  }
  const views = new Set(keys.flatMap((k) => Object.keys(players[k].x ?? {})));
  for (const view of views) {
    if (['dicas', 'equipamento', 'estatisticas', 'kda'].includes(view)) continue;
    const cols = new Set(keys.flatMap((k) => Object.keys(players[k].x?.[view] ?? {})));
    for (const col of cols) {
      const cells = keys.filter((k) => players[k].x?.[view]).map((k) => [k, players[k].x[view][col]]);
      // a column of values: a cell without one; a column the game shows as percentages only: a cell without one
      const field = cells.filter(([, c]) => c?.valor != null).length >= 5 ? 'valor'
        : cells.filter(([, c]) => c?.pct != null).length >= 5 ? 'pct' : null;
      if (!field) continue;
      for (const [k, c] of cells) {
        if (c?.[field] == null && !c?.corrigido) out.push({ k, tipo: 'celula', visao: view, coluna: col, reason: 'vazia', lido: { valor: c?.valor ?? null, pct: c?.pct ?? null } });
      }
    }
  }
  return out;
}
