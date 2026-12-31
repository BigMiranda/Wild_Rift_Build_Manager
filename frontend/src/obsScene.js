/**
 * The one OBS page the app controls (`#/obs/cena`, docs/ao-vivo-obs.md), pure: what the user chose (`scene`) and where
 * everything goes (`layoutScene`). The page covers the whole canvas and leaves see-through areas for what OBS shows under
 * it (the game, the camera, whatever the user adds); every other area is worked out from the game's own proportion.
 *
 * A piece dragged by hand keeps its `rect`: fractions [x, y, w, h] of the canvas (the map's cover: of the game), so it
 * holds when the canvas changes. No rect = automatic.
 */
import { CHOICES } from './obsBurn.js';

export const CANVAS = [1920, 1080];
export const CORNERS = ['cima-esq', 'cima-dir', 'baixo-esq', 'baixo-dir'];
/** What the page shows: by itself (onAir), the match, the draft over everything, the analysis of the match that ended, out of a match (the ranks), or a pause over everything. */
export const SCREENS = ['auto', 'partida', 'draft', 'analise', 'fora', 'pausa'];
export const PAUSE_MAX = 180;
/** The longest name a transition draws. */
export const NAME_MAX = 24;
/** Beside the ranks: the 3 or 5 items the user uses most and the boots, or nothing. */
export const FAVORITES = ['tres', 'cinco', 'nao'];
/** The draft's drawing: a team on each side, or a championship's (picks and bans at the bottom, obsDraft.js). */
export const DRAFT_STYLES = ['lados', 'campeonato'];
export const MAP_SHOWS = ['decisao', 'objetivos', 'cobrir', 'frase'];
/** The game's width over its height, by what shows it. */
export const PROPORTIONS = { celular: 2.17, longo: 2.22, dezesseis: 16 / 9, tablet: 4 / 3 };

const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v));
const num = (v, d) => (Number.isFinite(Number(v)) && v !== '' && v != null ? Number(v) : d);
const rectOf = (r) => (Array.isArray(r) && r.length === 4 && r.every((v) => Number.isFinite(v)) && r[2] > 0 && r[3] > 0 ? r : null);

export const newArea = (nome, extra = {}) => ({ id: `a${Date.now().toString(36)}`, nome, on: true, proporcao: 16 / 9, tamanho: 20, canto: 'baixo-esq', rect: null, fonte: null, link: '', som: false, recorte: false, ...extra });

/**
 * The camera's own page, drawn by the app instead of by OBS under a see-through area: the address to show, or null. Only
 * https. VDO.Ninja's: the link that sends the picture becomes the one that sees it, clean of buttons, silent unless asked.
 */
export function cameraUrl(link, som = false) {
  let u;
  try { u = new URL(String(link ?? '').trim()); } catch { return null; }
  if (u.protocol !== 'https:') return null;
  if (!/(^|\.)vdo\.ninja$/.test(u.hostname)) return u.href;
  const p = u.searchParams;
  if (p.has('push') && !p.has('view')) p.set('view', p.get('push'));
  p.delete('push');
  if (!['view', 'v', 'room', 'scene'].some((k) => p.has(k))) return null;
  p.set('cleanoutput', '');
  p.set('cover', '');
  if (som) p.delete('noaudio'); else p.set('noaudio', '');
  return u.href;
}
/** The areas the app fills by itself (a camera with a link): it can put them where each screen wants. */
export const linked = (scene) => scene.livres.filter((a) => a.on && cameraUrl(a.link));

/** The scene as saved, whole: what is missing or broken takes the default. */
export function readScene(saved) {
  const s = saved ?? {};
  const piece = (k, d) => ({ ...d, ...(s[k] ?? {}), on: s[k]?.on ?? d.on, rect: rectOf(s[k]?.rect) });
  // until 29/12 "by itself" was a mark on the match's screen, and only for the draft
  const screen = (k) => (!SCREENS.includes(k) || (k === 'partida' && s.draft?.auto) ? 'auto' : k);
  const tela = Array.isArray(s.tela) && s.tela.every((v) => v >= 200 && v <= 8000) ? s.tela.map(Math.round) : CANVAS;
  return {
    tela,
    oculta: !!s.oculta,
    modelo: s.modelo === 'coluna' ? 'coluna' : 'cheio',
    lado: s.lado === 'direita' ? 'direita' : 'esquerda',   // where the game sits when there is a column
    tamanho: clamp(num(s.tamanho, 78), 60, 90),
    // `app`: the phone's screen drawn by the page itself (PhoneScreen), with its sound (0-100), instead of by a source under it
    jogo: { fonte: s.jogo?.fonte ?? null, app: !!s.jogo?.app, volume: clamp(Math.round(num(s.jogo?.volume, 100)), 0, 100), proporcao: clamp(num(s.jogo?.proporcao, PROPORTIONS.celular), 0.4, 4), rect: rectOf(s.jogo?.rect) },
    letreiro: {
      ...piece('letreiro', { on: true, partida: true, ritmo: 70 }),
      frases: (s.letreiro?.frases ?? []).map(String),
      // sentences from the user's own matches (myMatches.js): which matches, whose champion (null = the usual one), and the ones turned off
      numeros: {
        on: !!s.letreiro?.numeros?.on, quais: s.letreiro?.numeros?.quais === 'coleta' ? 'coleta' : 'todas', campeao: s.letreiro?.numeros?.campeao ?? null,
        fora: (Array.isArray(s.letreiro?.numeros?.fora) ? s.letreiro.numeros.fora : []).map(String),
      },
    },
    build: piece('build', { on: true }),
    mapa: piece('mapa', { on: true, mostra: 'decisao', frase: '' }),
    decisao: piece('decisao', { on: true }),
    chat: piece('chat', { on: false }),
    // what is on air now (never undone by Ctrl+Z) and each screen's own options
    ar: {
      tela: screen(s.ar?.tela),
      antes: s.ar?.antes === 'pausa' ? 'auto' : screen(s.ar?.antes),   // where the pause goes back to
      ate: Number.isFinite(s.ar?.ate) ? s.ar.ate : null,   // when the pause ends (ms)
      fila: !!s.ar?.fila,
      censura: !!s.ar?.censura,   // the camera is covered now
    },
    // OBS's scenes with and without the user's voice and camera; null = found by their names (obsStudio.censorScenes)
    censura: { cena: s.censura?.cena ?? null, normal: s.censura?.normal ?? null },
    // `carregamento`: the loading screen is covered by the draft, with each champion's runes and the user's plan
    draft: { camera: !!s.draft?.camera, estilo: DRAFT_STYLES.includes(s.draft?.estilo) ? s.draft.estilo : 'lados', carregamento: s.draft?.carregamento ?? true },
    analise: { camera: s.analise?.camera ?? true },
    compra: { on: s.compra?.on ?? true, som: s.compra?.som ?? true },
    fora: { conta: s.fora?.conta ?? null, favoritos: FAVORITES.includes(s.fora?.favoritos) ? s.fora.favoritos : 'tres', campeao: s.fora?.campeao ?? null },
    // from one screen to the next: which fire, how loud (0-100), and the name drawn in the middle of it
    transicao: { tipo: CHOICES.includes(s.transicao?.tipo) ? s.transicao.tipo : 'variar', som: s.transicao?.som ?? true, volume: clamp(Math.round(num(s.transicao?.volume, 50)), 0, 100), nome: String(s.transicao?.nome ?? '').slice(0, NAME_MAX) },
    // the hammer mouse's tap at each click, quieter than the transitions, and the lava it leaves
    mouse: { som: s.mouse?.som ?? true, rastro: s.mouse?.rastro ?? true, volume: clamp(Math.round(num(s.mouse?.volume, 30)), 0, 100) },
    pausa: { minutos: clamp(Math.round(num(s.pausa?.minutos, 10)), 1, PAUSE_MAX), frase: String(s.pausa?.frase ?? ''), camera: !!s.pausa?.camera, dados: s.pausa?.dados ?? true, campeao: s.pausa?.campeao ?? null },
    livres: (Array.isArray(s.livres) ? s.livres : [newArea('Câmera', { id: 'camera', on: false, canto: 'baixo-esq' })])
      .map((a) => ({ ...newArea('', a), proporcao: clamp(num(a.proporcao, 16 / 9), 0.2, 6), tamanho: clamp(num(a.tamanho, 20), 5, 60), rect: rectOf(a.rect) })),
  };
}

const px = (r, box) => ({ x: Math.round(box.x + r[0] * box.w), y: Math.round(box.y + r[1] * box.h), w: Math.round(r[2] * box.w), h: Math.round(r[3] * box.h) });
/** A box of the canvas as what a piece's `rect` keeps. */
export const toRect = (b, box) => [(b.x - box.x) / box.w, (b.y - box.y) / box.h, b.w / box.w, b.h / box.h].map((v) => Math.round(v * 1e4) / 1e4);

/** The game's place: as wide as it fits while the bars asked for have room, in the canvas or beside the column. */
function gameBox(s, W, H) {
  if (s.jogo.rect) return px(s.jogo.rect, { x: 0, y: 0, w: W, h: H });
  const top = s.letreiro.on ? H * 0.05 : 0;
  const low = s.build.on ? H * 0.09 : 0;
  const w = Math.min(s.modelo === 'coluna' ? (W * s.tamanho) / 100 : W, (H - top - low) * s.jogo.proporcao);
  const h = w / s.jogo.proporcao;
  const rest = H - h;
  // the ticker takes what it needs to be read; the rest is the build's
  const y = s.letreiro.on ? (s.build.on ? clamp(rest * 0.44, top, H * 0.078) : s.modelo === 'coluna' ? H * 0.078 : rest) : s.build.on ? 0 : rest / 2;
  const x = s.modelo === 'coluna' ? (s.lado === 'esquerda' ? 0 : W - w) : (W - w) / 2;
  return { x: Math.round(x), y: Math.round(y), w: Math.round(w), h: Math.round(h) };
}

const crosses = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;

/**
 * What is left of a box after giving way to the see-through areas it would cover: the biggest piece beside, above or
 * under each one. A bar (one line) gives up width before it gets too thin to read. Nothing left = the box as it was.
 */
export function giveWay(box, areas) {
  const thin = box.w / box.h >= 4 ? box.h * 0.6 : 1;
  let b = box;
  for (const a of areas) {
    if (!crosses(b, a)) continue;
    const right = b.x + b.w;
    const under = b.y + b.h;
    const left = [
      { ...b, w: a.x - b.x },
      { ...b, x: a.x + a.w, w: right - a.x - a.w },
      { ...b, h: a.y - b.y },
      { ...b, y: a.y + a.h, h: under - a.y - a.h },
    ].filter((r) => r.w >= 40 && r.h >= thin);
    if (!left.length) return box;
    b = left.reduce((x, y) => (y.w * y.h > x.w * x.h ? y : x));
  }
  return b;
}

/**
 * Where everything goes, in px of the canvas: { w, h, game, areas (the see-through ones besides the game), blocks (what
 * the app draws) }. Each area and block is { id, x, y, w, h, over (it sits over the game), auto (not placed by hand) };
 * a block that gave way to an area (the camera) also has `whole`, its box before that.
 */
export function layoutScene(scene) {
  const s = scene;
  const [W, H] = s.tela;
  const all = { x: 0, y: 0, w: W, h: H };
  const game = gameBox(s, W, H);
  const areas = [];
  const blocks = [];
  const under = game.y + game.h;
  const sides = [{ x: 0, w: game.x }, { x: game.x + game.w, w: W - game.x - game.w }];
  const side = sides.reduce((a, b) => (b.w > a.w ? b : a));
  const column = side.w >= W * 0.12 ? side : null;
  const put = (list, id, piece, box, extra = {}) => {
    const by = piece.rect ? px(piece.rect, extra.in ?? all) : box;
    if (by && by.w > 0 && by.h > 0) list.push({ id, x: Math.round(by.x), y: Math.round(by.y), w: Math.round(by.w), h: Math.min(Math.round(by.h), H - Math.round(by.y)), over: !!extra.over, auto: !piece.rect, ...(extra.more ?? {}) });
  };
  const top = game.y >= H * 0.03 ? { x: 0, y: 0, w: W, h: game.y } : null;
  if (s.letreiro.on) put(blocks, 'letreiro', s.letreiro, top ?? { x: 0, y: 0, w: W, h: H * 0.05 }, { over: !top });
  const low = H - under >= H * 0.05 ? { x: column ? game.x : 0, y: under, w: column ? game.w : W, h: H - under } : null;
  if (s.build.on) put(blocks, 'build', s.build, low ?? { x: 0, y: H * 0.91, w: W, h: H * 0.09 }, { over: !low });
  if (s.mapa.on) put(blocks, 'mapa', s.mapa, { x: game.x, y: game.y, w: game.w * 0.19, h: game.h * 0.4 }, { over: true, in: game });

  if (s.chat.on) put(blocks, 'chat', s.chat, { x: game.x + game.w - W * 0.21, y: game.y + game.h * 0.36, w: W * 0.21, h: game.h * 0.3 }, { over: true });

  // the column: the see-through areas on top, one under the other, and the next decision in what is left
  const gap = Math.round(W * 0.008);
  const from = top && s.letreiro.on ? game.y : 0;
  let y = from + gap;
  const stack = {};
  for (const a of s.livres.filter((x) => x.on)) {
    if (a.rect) {
      put(areas, a.id, a, null);
    } else if (column && s.modelo === 'coluna') {
      const w = Math.min(column.w - 2 * gap, (H - y - gap) * a.proporcao);
      put(areas, a.id, a, { x: column.x + (column.w - w) / 2, y, w, h: w / a.proporcao });
      y += w / a.proporcao + gap;
    } else {
      const w = (W * a.tamanho) / 100;
      const h = w / a.proporcao;
      const used = stack[a.canto] ?? 0;
      const [v, hz] = a.canto.split('-');
      put(areas, a.id, a, { x: hz === 'esq' ? 0 : W - w, y: v === 'cima' ? used : H - h - used, w, h }, { over: true });
      stack[a.canto] = used + h + gap;
    }
  }
  if (s.decisao.on && (s.decisao.rect || (column && s.modelo === 'coluna' && H - y > H * 0.15))) {
    put(blocks, 'decisao', s.decisao, column && { x: column.x, y, w: column.w, h: H - y });
  }
  // nothing is drawn over the camera and the like; the map's cover stays, for it hides that place on purpose
  const clear = blocks.map((b) => {
    if (b.id === 'mapa') return b;
    const { x, y: oy, w, h } = b;
    const free = giveWay({ x, y: oy, w, h }, areas);
    return free.x === x && free.y === oy && free.w === w && free.h === h ? b : { ...b, ...free, whole: { x, y: oy, w, h } };
  });
  return { w: W, h: H, game, areas, blocks: clear };
}

/**
 * The screen on air: the one chosen, or by itself: the phone's stage while its reader is on (docs/ao-vivo-celular.md),
 * else the stage of the followed match. A match that ended is looked back at until the user leaves it, even with the next
 * draft going on (it shows under it). The loading screen is the draft's (the runes), or the match's when the user wants.
 */
export function onAir(scene, stage, reader = null) {
  if (scene.ar.tela !== 'auto') return scene.ar.tela;
  if (reader?.analise != null) return 'analise';
  const now = reader?.ligado && reader.etapa ? reader.etapa : stage;
  if (now === 'carregamento') return scene.draft.carregamento ? 'draft' : 'partida';
  return now === 'draft' || now === 'fora' ? now : 'partida';
}

/** The see-through areas of a screen that covers everything: the ones the app fills go to the top right, one under the other. */
function cornered(scene, plan) {
  const own = linked(scene);
  let y = 0;
  return plan.areas.map((a) => {
    const c = own.find((x) => x.id === a.id);
    if (!c) return a;
    const w = Math.round(plan.w * 0.24);
    const h = Math.round(Math.min(w / c.proporcao, plan.h * 0.34));
    const box = { ...a, x: plan.w - Math.round(h * c.proporcao), y, w: Math.round(h * c.proporcao), h, fixed: true };
    y += h;
    return box;
  });
}

/**
 * The analysis' places: { main, side (the match in short, under the camera at the right; null = said on top of main), strip
 * (the next draft; null = none yet) }.
 */
export function analysisBoxes(all, areas, split) {
  const strip = split ? Math.round(all.h * 0.27) : 0;
  const room = { ...all, h: all.h - strip };
  const right = areas.filter((a) => a.x + a.w >= room.x + room.w - 2 && a.y < room.y + room.h && a.y <= room.h * 0.1 && a.w <= room.w * 0.45);
  const x = Math.min(...right.map((a) => a.x));
  const under = Math.max(...right.map((a) => a.y + a.h));
  const rest = areas.filter((a) => !right.includes(a));
  const column = right.length > 0 && room.y + room.h - under >= all.h * 0.12;
  return {
    main: giveWay(right.length ? { ...room, w: x - room.x } : room, rest),
    side: column ? { x, y: under, w: room.x + room.w - x, h: room.y + room.h - under } : null,
    strip: split ? giveWay({ x: all.x, y: all.y + all.h - strip, w: all.w, h: strip }, areas) : null,
  };
}

/**
 * How much later than the phone its picture goes on air (ms), while the app draws it and the reader is on: out of a match a
 * draft may open at any moment, and its cover (read, told and burned in) has to be there before it is. In the match, nothing.
 */
export const LATE = 2200;
export const lateOf = (reader) => (reader?.ligado && reader.etapa !== 'partida' ? LATE : 0);

/** What each screen keeps of the layout: { areas, blocks, game (its area stays open), cover (the box of what covers everything) }. */
export function screenOf(scene, plan, shown) {
  const all = { x: 0, y: 0, w: plan.w, h: plan.h };
  if (shown === 'analise') return { areas: scene.analise.camera ? cornered(scene, plan) : [], blocks: [], game: false, cover: all };
  if (shown === 'draft' || shown === 'pausa') {
    // the championship's draft goes around the camera by itself, a piece at a time (obsDraft.stageBoxes)
    if (shown === 'draft' && scene.draft.estilo === 'campeonato') return { areas: scene.draft.camera ? cornered(scene, plan) : [], blocks: [], game: false, cover: all };
    return scene[shown].camera ? { areas: plan.areas, blocks: [], game: false, cover: giveWay(all, plan.areas) } : { areas: [], blocks: [], game: false, cover: all };
  }
  // out of a match there is no map to cover nor decision to say: the ticker, and the ranks in the build's place
  const blocks = shown === 'fora' ? plan.blocks.filter((b) => b.id === 'letreiro' || b.id === 'build') : plan.blocks;
  return { areas: plan.areas, blocks, game: true, cover: null };
}

/** The whole seconds left until a moment (0 = over, or no moment), and how they are written. */
export const secondsLeft = (until, now) => Math.max(0, Math.ceil(((until ?? 0) - now) / 1000));
export const countdown = (s) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;

/** What the build's block shows by its shape: 'barra' (one line), 'largo' (two lines), 'pe' (standing) or 'plano' (room for every way). */
export const barShape = (w, h) => (w / h >= 6.5 ? 'barra' : w / h >= 2.2 ? 'largo' : w / h <= 0.6 ? 'pe' : 'plano');

/**
 * A box being dragged, snapped to the lines nearby (the canvas and the other boxes): `moving` = which edges follow the
 * pointer: 'tudo' or any of 'n', 's', 'e', 'w'. Never leaves the canvas or gets smaller than `min`.
 */
export function snapBox(box, moving, lines, { W, H, near = 12, min = 40 }) {
  const xs = [0, W, W / 2, ...lines.flatMap((b) => [b.x, b.x + b.w])];
  const ys = [0, H, H / 2, ...lines.flatMap((b) => [b.y, b.y + b.h])];
  const pull = (v, all) => all.reduce((best, l) => (Math.abs(l - v) < Math.abs(best - v) || best === v ? (Math.abs(l - v) <= near ? l : best) : best), v);
  let { x, y, w, h } = box;
  if (moving === 'tudo') {
    const snap = (at, size, all) => {
      const a = pull(at, all);
      const b = pull(at + size, all);
      return a !== at && (b === at + size || Math.abs(a - at) <= Math.abs(b - at - size)) ? a : b - size;
    };
    x = clamp(snap(x, w, xs), 0, Math.max(0, W - w));
    y = clamp(snap(y, h, ys), 0, Math.max(0, H - h));
    return { x, y, w, h };
  }
  if (moving.includes('e')) w = clamp(pull(x + w, xs), x + min, W) - x;
  if (moving.includes('s')) h = clamp(pull(y + h, ys), y + min, H) - y;
  if (moving.includes('w')) { const r = x + w; x = clamp(pull(x, xs), 0, r - min); w = r - x; }
  if (moving.includes('n')) { const b = y + h; y = clamp(pull(y, ys), 0, b - min); h = b - y; }
  return { x, y, w, h };
}
