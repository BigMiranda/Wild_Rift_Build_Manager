/**
 * The transitions of the one OBS page, pure (docs/ao-vivo-obs.md): fire that climbs and burns the picture, a hammer's
 * blow, and molten metal running down. Each covers the whole canvas, the screen changes under it, and it burns away.
 * The picture is painted small and drawn big (fire has no sharp edge); the sound is made here too, sample by sample, so
 * nothing on the stream belongs to anyone else. Same kind = same transition, always.
 */
export const KINDS = ['fogo', 'martelo', 'metal'];
/** What the user chooses: each screen its own, always the same one, or none. */
export const CHOICES = ['variar', ...KINDS, 'nao'];
const BY_SCREEN = { partida: 'fogo', draft: 'martelo', fora: 'metal', pausa: 'fogo' };
export const kindFor = (choice, screen) => (choice === 'variar' ? BY_SCREEN[screen] ?? 'fogo' : choice);

/** Seconds: covering, everything covered (the screen changes at its start), burning away. */
export const COVER = 0.8;
export const HOLD = 0.5;
export const REVEAL = 0.9;
export const TOTAL = COVER + HOLD + REVEAL;
/** The hammer's heavy blow. */
export const STRIKE = COVER + 0.18;
/** The painted picture's width; its height follows the canvas. */
export const WIDE = 384;

const clamp = (v, lo = 0, hi = 1) => (v < lo ? lo : v > hi ? hi : v);
const smooth = (v) => v * v * (3 - 2 * v);

/** A small generator with a seed (mulberry32). */
function dice(seed) {
  let a = seed;
  return () => {
    a = (a + 0x6d2b79f5) | 0;
    let x = Math.imul(a ^ (a >>> 15), 1 | a);
    x = (x + Math.imul(x ^ (x >>> 7), 61 | x)) ^ x;
    return ((x ^ (x >>> 14)) >>> 0) / 4294967296;
  };
}

/** Soft noise of `cols` x `rows` cells over the picture, a few layers, each twice as fine; it repeats top to bottom. */
function noise(w, h, cols, rows, layers, seed) {
  const out = new Float32Array(w * h);
  let sum = 0;
  for (let l = 0, amp = 1; l < layers; l++, amp *= 0.5) {
    const [c, r] = [cols << l, rows << l];
    const next = dice(seed + l * 101);
    const grid = Float32Array.from({ length: (c + 1) * r }, next);
    for (let y = 0; y < h; y++) {
      const gy = (y / h) * r;
      const y0 = Math.floor(gy);
      const fy = smooth(gy - y0);
      const [a, b] = [(y0 % r) * (c + 1), ((y0 + 1) % r) * (c + 1)];
      for (let x = 0; x < w; x++) {
        const gx = (x / w) * c;
        const x0 = Math.floor(gx);
        const fx = smooth(gx - x0);
        const top = grid[a + x0] + (grid[a + x0 + 1] - grid[a + x0]) * fx;
        const low = grid[b + x0] + (grid[b + x0 + 1] - grid[b + x0]) * fx;
        out[y * w + x] += (top + (low - top) * fy) * amp;
      }
    }
    sum += amp;
  }
  for (let i = 0; i < out.length; i++) out[i] /= sum;
  return out;
}

/**
 * What a kind needs, made once: { w, h, kind, order (0-1: when the fire reaches each pixel), lick (what makes its edge
 * dance), coal (the texture of what is burnt) }.
 */
export function makeBurn(kind, w, h) {
  const rough = kind === 'metal' ? noise(w, h, 14, 1, 2, 7) : noise(w, h, kind === 'fogo' ? 9 : 7, 4, 4, 11);
  const order = new Float32Array(w * h);
  let lo = Infinity;
  let hi = -Infinity;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const i = y * w + x;
    let from;
    if (kind === 'fogo') from = 1 - y / h;
    else if (kind === 'metal') from = y / h;
    else {
      const [dx, dy] = [x / w - 0.5, ((y / h - 0.5) * h) / w];
      // the blow opens in rays
      from = Math.hypot(dx, dy) * 1.7 + 0.05 * Math.sin(Math.atan2(dy, dx) * 9 + rough[i] * 6);
    }
    const v = from + (rough[i] - 0.5) * (kind === 'metal' ? 0.75 : 0.55);
    order[i] = v;
    if (v < lo) lo = v;
    if (v > hi) hi = v;
  }
  for (let i = 0; i < order.length; i++) order[i] = (order[i] - lo) / (hi - lo);
  return { w, h, kind, order, lick: noise(w, h, 24, 10, 2, 23), coal: noise(w, h, 12, 7, 4, 31) };
}

/** The fire's colors from its hottest edge (0) to what is burnt (1). */
const HEAT = [[0, 255, 246, 214], [0.18, 255, 206, 92], [0.42, 240, 122, 34], [0.7, 158, 42, 16], [1, 26, 20, 18]];
const RAMP = new Uint8Array(256 * 3);
for (let i = 0; i < 256; i++) {
  const v = i / 255;
  const k = HEAT.findIndex((s) => s[0] >= v) || 1;
  const [a, b] = [HEAT[k - 1], HEAT[k]];
  const f = (v - a[0]) / (b[0] - a[0]);
  for (let c = 0; c < 3; c++) RAMP[i * 3 + c] = a[c + 1] + (b[c + 1] - a[c + 1]) * f;
}
/** How deep the burning edge is, and how much it dances. */
const BANDS = { fogo: 0.42, martelo: 0.26, metal: 0.2 };
const DANCES = { fogo: 0.2, martelo: 0.12, metal: 0.05 };
/** The light the fire throws just ahead of itself. */
const GLOW = 0.07;

/** Paints the moment `t` (s) into `data` (RGBA, w x h). Nothing before 0 and after TOTAL; all opaque through the hold. */
export function paintBurn(burn, t, data) {
  const { w, h, kind, order, lick, coal } = burn;
  const [BAND, DANCE] = [BANDS[kind], DANCES[kind]];
  if (t <= 0 || t >= TOTAL) { data.fill(0); return; }
  const leaving = t > COVER + HOLD;
  const covered = t >= COVER && !leaving;
  const part = leaving ? (t - COVER - HOLD) / REVEAL : Math.min(1, t / COVER);
  // the front runs from outside the picture to outside it: both ends are whole
  const front = -GLOW - DANCE / 2 + part * (1 + BAND + GLOW + DANCE);
  const shift = Math.floor(t * h * (kind === 'metal' ? -0.5 : 1.3));
  const beat = 0.65 + 0.35 * Math.sin(t * 9);
  // molten metal is bright when it falls and is iron by the time it leaves
  const hot = kind === 'metal' ? clamp(1.15 - t / (COVER + HOLD)) : 0;
  for (let y = 0, i = 0; y < h; y++) {
    const ly = ((((y + shift) % h) + h) % h) * w;
    for (let x = 0; x < w; x++, i++) {
      const at = i * 4;
      const s = covered ? 1 : front - order[i] + (lick[ly + x] - 0.5) * DANCE;
      if (!covered && !leaving && s < 0) {
        const g = s > -GLOW ? 1 + s / GLOW : 0;
        data[at] = 255; data[at + 1] = 150; data[at + 2] = 50; data[at + 3] = 150 * g * g;
        continue;
      }
      if (leaving && s >= BAND) { data[at + 3] = 0; continue; }
      // burnt: charcoal with embers in its cracks, or the metal cooling
      const vein = clamp(1 - Math.abs(coal[i] - 0.5) * 16) * beat;
      let r = 26 + 170 * vein + 10 * coal[i];
      let g = 20 + 62 * vein + 6 * coal[i];
      let b = 18 + 12 * vein + 5 * coal[i];
      if (hot > 0) {
        // it cools as iron does: yellow, orange, red, and dark at last
        const m = clamp(hot * (0.6 + 0.8 * coal[i]));
        const k = Math.floor((1 - 0.82 * m) * 255) * 3;
        const f = clamp(m * 4);
        r += (RAMP[k] - r) * f; g += (RAMP[k + 1] - g) * f; b += (RAMP[k + 2] - b) * f;
      }
      let alpha = 255;
      if (!covered && s < BAND && (!leaving || s > 0)) {
        const v = leaving ? 1 - s / BAND : s / BAND;
        const k = Math.floor(clamp(v) * 255) * 3;
        const mix = smooth(clamp(v * 1.6 - 0.6));   // how much of what is burnt shows through
        r = RAMP[k] + (r - RAMP[k]) * mix; g = RAMP[k + 1] + (g - RAMP[k + 1]) * mix; b = RAMP[k + 2] + (b - RAMP[k + 2]) * mix;
        // the edge fades as orange light, never as pale smoke, and with no steps
        const edge = leaving ? v / 0.16 : s / 0.03;
        if (edge < 1) {
          r = 255; g = 150 + (g - 150) * edge; b = 50 + (b - 50) * edge;
          alpha = leaving ? 255 * edge : 150 + 105 * edge;
        }
      }
      data[at] = r; data[at + 1] = g; data[at + 2] = b; data[at + 3] = alpha;
    }
  }
}

// ---------------------------------------------------------------- the sound

/** An anvil's notes: not in tune with each other, the high ones gone first. [Hz, loudness, seconds to fade] */
const ANVIL = [[612, 0.5, 0.75], [1386, 1, 0.6], [2214, 0.75, 0.42], [3305, 0.55, 0.28], [4587, 0.4, 0.17], [6120, 0.25, 0.09]];

/** The whole sound of a kind, one channel, never past 1: a roar that swells with the fire, crackles, and the blows. */
export function soundOf(kind, rate = 44100) {
  const n = Math.floor((TOTAL + 0.6) * rate);
  const out = new Float32Array(n);
  const next = dice(kind.length * 977);
  let low = 0;
  let mid = 0;
  let spark = 0;
  for (let i = 0; i < n; i++) {
    const t = i / rate;
    const white = next() * 2 - 1;
    // two swells: it covers, it leaves
    const swell = Math.exp(-(((t - 0.62) / 0.3) ** 2)) + 0.75 * Math.exp(-(((t - COVER - HOLD - 0.35) / 0.34) ** 2));
    const open = kind === 'metal' ? 0.02 : 0.05 + 0.12 * swell;
    low += (white - low) * open;
    mid += (low - mid) * 0.3;
    const hiss = kind === 'metal' ? (white - low) * 0.1 * Math.exp(-(((t - COVER - HOLD - 0.3) / 0.32) ** 2)) : 0;
    if (next() < (30 * (0.3 + swell)) / rate) spark = 0.5 + next() * 0.5;
    spark *= Math.exp(-420 / rate);
    const crackle = white * spark * (kind === 'metal' ? 0.12 : 0.3);
    out[i] = mid * swell * (kind === 'metal' ? 3.4 : kind === 'martelo' ? 1.1 : 2) + hiss + crackle * clamp((TOTAL - t) * 3);
  }
  const blows = { martelo: [[0.02, 0.5], [STRIKE, 1]], fogo: [], metal: [] }[kind];
  strike(out, blows, rate, next);
  return level(out, rate);
}

/** The seconds of a purchase's animation where the hammer falls. */
export const BLOWS = [0.34, 0.78];
/** A purchase's sound: only the hammer on the anvil, twice, short. */
export function purchaseSound(rate = 44100) {
  const out = new Float32Array(Math.floor(1.7 * rate));
  strike(out, [[BLOWS[0], 0.6], [BLOWS[1], 1]], rate, dice(4242));
  return level(out, rate);
}

/** The small hammer's notes: lower and warmer than the anvil's, nothing sharp in them. [Hz, loudness, seconds to fade, seconds to come up] */
const TAP = [[196, 0.5, 0.06, 0.006], [587, 1, 0.15, 0.011], [883, 0.45, 0.13, 0.012], [1318, 0.32, 0.11, 0.013], [2090, 0.13, 0.08, 0.014], [3140, 0.04, 0.05, 0.014]];
/** No two taps in a row are the same: each is a little higher or lower. */
const TURNS = [1, 0.944, 1.06, 0.972];
export const TAPS = TURNS.length;

/** A click of the hammer mouse: one soft tap that comes up instead of cracking, and rings a little. `turn` = which of the TAPS. */
export function tapSound(rate = 44100, turn = 0) {
  const out = new Float32Array(Math.floor(0.6 * rate));
  const next = dice(77 + turn);
  const pitch = TURNS[turn % TAPS];
  let air = 0;
  for (let i = 0; i < out.length; i++) {
    const t = i / rate;
    let v = 0;
    for (const [hz, a, fade, rise] of TAP) {
      const up = t < rise ? smooth(t / rise) : 1;
      // each note is two, almost the same: they drift apart and the ring breathes
      const w = 2 * Math.PI * hz * pitch * t;
      v += a * up * Math.exp(-t / fade) * (Math.sin(w) + 0.6 * Math.sin(w * 1.0035));
    }
    air += (next() * 2 - 1 - air) * 0.12;     // the leather of the glove, not a crack
    out[i] = v + air * 0.5 * smooth(Math.min(1, t / 0.008)) * Math.exp(-t / 0.022);
  }
  return level(out, rate, 0.55);
}

/** The hammer on the anvil at each [second, loudness]. */
function strike(out, blows, rate, next) {
  for (const [at, loud] of blows) {
    for (let i = Math.floor(at * rate); i < out.length; i++) {
      const t = i / rate - at;
      let v = t < 0.006 ? (next() * 2 - 1) * (1 - t / 0.006) : 0;
      for (const [hz, a, fade] of ANVIL) v += 0.3 * a * Math.sin(2 * Math.PI * hz * t) * Math.exp(-t / (fade * 0.45));
      out[i] += v * loud;
    }
  }
}

/** Never past `top`, and no click at the end. */
function level(out, rate, top = 0.9) {
  const n = out.length;
  let peak = 0;
  const tail = 0.12 * rate;
  for (let i = 0; i < n; i++) { out[i] *= Math.min(1, (n - 1 - i) / tail); peak = Math.max(peak, Math.abs(out[i])); }
  for (let i = 0; i < n; i++) out[i] *= top / peak;
  return out;
}
