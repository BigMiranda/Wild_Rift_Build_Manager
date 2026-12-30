/**
 * "Montar pela minha cena" (docs/ao-vivo-obs.md), pure: from what OBS shows now (its sources' boxes, or only a picture of
 * the scene) to a scene of ours that fits around it: the game and the other sources become see-through areas, and the
 * ticker, the build and the next decision go to the empty places. Nothing in OBS moves.
 */
import { toRect } from './obsScene.js';

/** Sources that are scenery or text of the user's own, never the game. */
const SCENERY = /^(image_source|slideshow|color_source|text_|vlc_source)/;
const CAMERA = /c[âa]m(era|\b)|webcam|facecam/i;

const clip = (b, W, H) => {
  const x = Math.max(0, b.x);
  const y = Math.max(0, b.y);
  return { ...b, x, y, w: Math.min(W, b.x + b.w) - x, h: Math.min(H, b.y + b.h) - y };
};
const crosses = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;

/** Where a source is drawn, in px of the canvas: by its bounds when it has them (centred, whole), else its own size. */
export function boxOf(t) {
  const bounds = t.boundsType && t.boundsType !== 'OBS_BOUNDS_NONE';
  const W = bounds ? t.boundsWidth : t.width;
  const H = bounds ? t.boundsHeight : t.height;
  // the alignment's bits: 1 left, 2 right, 4 top, 8 bottom, none = centre
  const from = (a, low, high, size) => (a & low ? 0 : a & high ? size : size / 2);
  const x = t.positionX - from(t.alignment ?? 5, 1, 2, W);
  const y = t.positionY - from(t.alignment ?? 5, 4, 8, H);
  if (!bounds || !(t.width > 0 && t.height > 0)) return { x, y, w: W, h: H };
  const w = Math.min(W, t.width);
  const h = Math.min(H, t.height);
  const inside = (a, low, high, free) => (a & low ? 0 : a & high ? free : free / 2);
  return { x: x + inside(t.boundsAlignment ?? 0, 1, 2, W - w), y: y + inside(t.boundsAlignment ?? 0, 4, 8, H - h), w, h };
}

/**
 * What OBS shows, told apart: { game, areas, back } of [{ name, x, y, w, h, camera }]. The game = the one chosen before
 * (`known`), else the biggest that is neither scenery nor a camera. What the game or another source fully hides, and
 * what covers the whole canvas under the rest, is no place to respect.
 */
export function sortSources(state, known = null) {
  const [W, H] = state.canvas;
  const seen = state.sources.filter((s) => s.on !== false && !s.ours && s.transform?.width > 0 && s.transform?.height > 0)
    .map((s, i) => ({ name: s.name, kind: s.kind ?? '', order: i, camera: CAMERA.test(s.name) || /dshow_input|av_capture/.test(s.kind ?? ''), ...clip(boxOf(s.transform), W, H) }))
    .filter((b) => b.w > 8 && b.h > 8);
  const size = (b) => b.w * b.h;
  const biggest = (list) => list.reduce((a, b) => (a && size(a) >= size(b) ? a : b), null);
  const live = seen.filter((b) => !SCENERY.test(b.kind));
  // a capture card is also a "camera" for OBS: when there is nothing else, the biggest one is the game
  const game = seen.find((b) => b.name === known) ?? biggest(live.filter((b) => !b.camera)) ?? biggest(live);
  if (!game) return { game: null, areas: [], back: [] };
  const within = (a, b) => a.x >= b.x - 2 && a.y >= b.y - 2 && a.x + a.w <= b.x + b.w + 2 && a.y + a.h <= b.y + b.h + 2;
  const rest = seen.filter((b) => b !== game);
  const back = rest.filter((b) => (size(b) > 0.9 * W * H && b.order < game.order) || (within(b, game) && b.order < game.order));
  return { game, areas: rest.filter((b) => !back.includes(b)), back };
}

/** Every biggest empty box among some obstacles (none fits inside another), at least `w` x `h`. */
export function emptyBoxes(obstacles, W, H, { w: minW = 40, h: minH = 40 } = {}) {
  const cuts = (all, end) => [...new Set([0, end, ...all.map(Math.round)].filter((v) => v >= 0 && v <= end))].sort((a, b) => a - b);
  const xs = cuts(obstacles.flatMap((b) => [b.x, b.x + b.w]), W);
  const ys = cuts(obstacles.flatMap((b) => [b.y, b.y + b.h]), H);
  const out = [];
  for (let i = 0; i < xs.length; i++) for (let j = xs.length - 1; j > i; j--) {
    if (xs[j] - xs[i] < minW) break;
    for (let k = 0; k < ys.length; k++) for (let l = ys.length - 1; l > k; l--) {
      if (ys[l] - ys[k] < minH) break;
      const b = { x: xs[i], y: ys[k], w: xs[j] - xs[i], h: ys[l] - ys[k] };
      if (obstacles.some((o) => crosses(b, { x: o.x + 1, y: o.y + 1, w: o.w - 2, h: o.h - 2 }))) continue;
      if (!out.some((o) => o.x <= b.x && o.y <= b.y && o.x + o.w >= b.x + b.w && o.y + o.h >= b.y + b.h)) out.push(b);
      break;
    }
  }
  return out.filter((b) => !out.some((o) => o !== b && o.x <= b.x && o.y <= b.y && o.x + o.w >= b.x + b.w && o.y + o.h >= b.y + b.h));
}

/**
 * Where our pieces go in what is empty: { letreiro, build, decisao }, null = no room for it. Two bars: the build takes
 * the bigger. One bar with room for two lines is shared. Only a column: the decision on top and the build under it.
 * `wants` = which bars the user has on: one that is off leaves its place to the other.
 */
export function placePieces(obstacles, W, H, wants = { letreiro: true, build: true }) {
  const out = { letreiro: null, build: null, decisao: null };
  const taken = [...obstacles];
  const take = (id, box) => { out[id] = box; taken.push(box); };
  const area = (b) => b.w * b.h;
  const empty = (min) => emptyBoxes(taken, W, H, min).sort((a, b) => area(b) - area(a));
  const bars = () => empty({ w: W * 0.35, h: H * 0.04 }).filter((b) => b.w / b.h >= 4);
  const first = bars()[0];
  if (first) {
    const second = bars().find((b) => !crosses(b, first));
    if (!wants.letreiro || !wants.build) {
      if (wants.letreiro || wants.build) take(wants.build ? 'build' : 'letreiro', first);
    } else if (second) {
      take('build', first);
      take('letreiro', second);
    } else if (first.h >= H * 0.1) {
      const line = Math.round(first.h * 0.42);
      const low = first.y > H / 2;   // the ticker on the canvas's edge, the build by the game
      take('letreiro', { ...first, y: low ? first.y + first.h - line : first.y, h: line });
      take('build', { ...first, y: low ? first.y : first.y + line, h: first.h - line });
    } else take('build', first);
  }
  const place = empty({ w: W * 0.12, h: H * 0.2 })[0];
  if (place) {
    if (out.build || !wants.build) take('decisao', place);
    else if (place.h < H * 0.5) take('build', place);
    else {
      const top = Math.round(Math.min(place.h * 0.5, place.w * 1.1));
      take('decisao', { ...place, h: top });
      take('build', { ...place, y: place.y + top, h: place.h - top });
    }
  }
  return out;
}

/**
 * The patch of our scene for what was found (`found` = { canvas, game, areas }): one step of the undo. The areas the user
 * already had keep their name and id when they are the same source (or the camera). `without` = the pieces with no room.
 */
export function fitScene(scene, found) {
  const [W, H] = found.canvas;
  const all = { x: 0, y: 0, w: W, h: H };
  const wants = { letreiro: scene.letreiro.on, build: scene.build.on };
  const put = placePieces([found.game, ...found.areas], W, H, wants);
  const old = [...scene.livres];
  const livres = found.areas.map((a, i) => {
    const at = old.findIndex((o) => (o.fonte && o.fonte === a.name) || (a.camera && o.id === 'camera'));
    const was = at < 0 ? { id: `o${i}${a.name.length}`, nome: a.name, tamanho: 20, canto: 'baixo-esq' } : old.splice(at, 1)[0];
    return { ...was, on: true, fonte: a.guess ? was.fonte ?? null : a.name, proporcao: a.w / a.h, rect: toRect(a, all) };
  });
  const piece = (id) => ({ ...scene[id], on: !!put[id], rect: put[id] ? toRect(put[id], all) : null });
  return {
    patch: {
      tela: [W, H],
      jogo: { ...scene.jogo, fonte: found.game.name ?? scene.jogo.fonte, proporcao: found.game.w / found.game.h, rect: toRect(found.game, all) },
      letreiro: piece('letreiro'), build: piece('build'), decisao: { ...piece('decisao'), on: scene.decisao.on },
      // the map's cover is a part of the game: where it was put stays right
      livres: [...livres, ...old.map((o) => ({ ...o, on: false }))],
    },
    without: ['letreiro', 'build'].filter((k) => wants[k] && !put[k]),
  };
}

/** A picture's black strips (a game drawn smaller than its own source): the box without them, or the same box when it is mostly dark. */
export function trimBlack(px, box) {
  const lit = (x, y) => { const at = 4 * (y * px.width + x); return px.data[at] > 12 || px.data[at + 1] > 12 || px.data[at + 2] > 12; };
  const row = (y) => { for (let x = 0; x < px.width; x++) if (lit(x, y)) return true; return false; };
  const col = (x) => { for (let y = 0; y < px.height; y++) if (lit(x, y)) return true; return false; };
  let [l, t, r, b] = [0, 0, px.width, px.height];
  while (t < b && !row(t)) t++;
  while (b > t && !row(b - 1)) b--;
  while (l < r && !col(l)) l++;
  while (r > l && !col(r - 1)) r--;
  if (r - l < px.width * 0.5 || b - t < px.height * 0.5) return box;
  const [kx, ky] = [box.w / px.width, box.h / px.height];
  return { ...box, x: box.x + l * kx, y: box.y + t * ky, w: (r - l) * kx, h: (b - t) * ky };
}

// ---------------------------------------------------------------- a picture

/**
 * What a picture of the scene shows: `px` = { width, height, data (RGBA) }, any size. OBS paints what has no source pure
 * black: black that reaches the picture's edge is empty (the dark places inside the game are not). The game is the
 * biggest full box; what is left over it are guesses with no source's name, the biggest of them taken for the camera. null = nothing to tell apart.
 */
export function readPicture(px, canvas, name = (i) => `Área ${i}`) {
  const C = 96;
  const R = Math.max(1, Math.round((C * px.height) / px.width));
  const black = [];
  for (let r = 0; r < R; r++) for (let c = 0; c < C; c++) {
    let dark = true;
    for (let y = Math.floor((r * px.height) / R); dark && y < Math.floor(((r + 1) * px.height) / R); y++) {
      for (let x = Math.floor((c * px.width) / C); dark && x < Math.floor(((c + 1) * px.width) / C); x++) {
        const at = 4 * (y * px.width + x);
        dark = px.data[at] < 10 && px.data[at + 1] < 10 && px.data[at + 2] < 10;
      }
    }
    black.push(dark);
  }
  const free = new Array(C * R).fill(false);
  const stack = [];
  const reach = (c, r) => { if (c >= 0 && r >= 0 && c < C && r < R && black[r * C + c] && !free[r * C + c]) { free[r * C + c] = true; stack.push([c, r]); } };
  for (let c = 0; c < C; c++) { reach(c, 0); reach(c, R - 1); }
  for (let r = 0; r < R; r++) { reach(0, r); reach(C - 1, r); }
  while (stack.length) { const [c, r] = stack.pop(); reach(c + 1, r); reach(c - 1, r); reach(c, r + 1); reach(c, r - 1); }
  const full = free.map((f) => !f);
  const [W, H] = canvas;
  const toPx = (b) => ({ x: Math.round((b.c * W) / C), y: Math.round((b.r * H) / R), w: Math.round((b.w * W) / C), h: Math.round((b.h * H) / R) });
  const boxes = [];
  while (boxes.length < 6) {
    const b = biggestBox(full, C, R);
    if (!b || b.w * b.h < (boxes.length ? 0.015 : 0.1) * C * R || b.w < 3 || b.h < 3) break;
    boxes.push(b);
    for (let r = b.r; r < b.r + b.h; r++) for (let c = b.c; c < b.c + b.w; c++) full[r * C + c] = false;
  }
  if (!boxes.length) return null;
  const [game, ...areas] = boxes.map(toPx);
  return { canvas, game, areas: areas.map((a, i) => ({ ...a, name: name(i + 1), guess: true, camera: i === 0 })) };
}

/** The biggest box of only full cells (by the histogram of each row). */
function biggestBox(full, C, R) {
  const up = new Array(C).fill(0);
  let best = null;
  for (let r = 0; r < R; r++) {
    for (let c = 0; c < C; c++) up[c] = full[r * C + c] ? up[c] + 1 : 0;
    for (let c = 0; c < C; c++) {
      let h = up[c];
      for (let k = c; k < C && h > 0; k++) {
        h = Math.min(h, up[k]);
        if (h && (!best || (k - c + 1) * h > best.w * best.h)) best = { c, r: r - h + 1, w: k - c + 1, h };
      }
    }
  }
  return best;
}
