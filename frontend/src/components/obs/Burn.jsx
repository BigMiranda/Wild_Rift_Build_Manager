import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { COVER, HOLD, kindFor, makeBurn, paintBurn, purchaseSound, soundOf, STRIKE, TAPS, tapSound, TOTAL, WIDE } from '../../obsBurn.js';

/** Made once for each kind and shape: the first one would otherwise start late. */
const burns = new Map();
const burnOf = (kind, w, h) => {
  const key = `${kind}|${w}x${h}`;
  if (!burns.has(key)) burns.set(key, makeBurn(kind, w, h));
  return burns.get(key);
};

let audio = null;
const sounds = new Map();
const MADE = { compra: purchaseSound };
const RATE = 48000;     // of every sound: the browser fits it to the card
let taps = 0;
function bufferOf(kind, turn = 0) {
  const key = `${kind}${turn}`;
  if (!sounds.has(key)) {
    const samples = kind === 'toque' ? tapSound(RATE, turn) : MADE[kind]?.(RATE) ?? soundOf(kind, RATE);
    const buffer = new AudioBuffer({ length: samples.length, sampleRate: RATE });
    buffer.copyToChannel(samples, 0);
    sounds.set(key, buffer);
  }
  return sounds.get(key);
}

/** Makes sounds ahead, one at a time (60 to 190 ms each), so that the first of each is not late. Gives what stops it. */
export function warmSounds(kinds) {
  const all = kinds.flatMap((k) => (k === 'toque' ? Array.from({ length: TAPS }, (_, i) => [k, i]) : [[k, 0]]));
  const timers = typeof AudioBuffer === 'undefined' ? [] : all.map(([k, i], n) => setTimeout(() => bufferOf(k, i), 400 + 350 * n));
  return () => timers.forEach(clearTimeout);
}

/** Plays a transition's sound, a purchase's ('compra') or the mouse's ('toque') (volume 0-100). A browser tab stays silent until its first click; OBS plays by itself. */
export function play(kind, volume) {
  const turn = kind === 'toque' ? taps++ % TAPS : 0;
  try {
    audio ??= new AudioContext();
    audio.resume();
    const source = audio.createBufferSource();
    source.buffer = bufferOf(kind, turn);
    const gain = audio.createGain();
    gain.gain.value = (volume / 100) ** 2;   // what the ear takes for half
    source.connect(gain).connect(audio.destination);
    source.start();
    return () => { try { source.stop(); } catch { /* already over */ } };
  } catch {
    return () => {};   // no sound card: the picture goes on
  }
}

/**
 * The screen to draw now while `shown` is the one asked for, and the transition over it: the screen only changes when the
 * fire covers everything. `test` (any new value) plays one with nothing changing. `sound` = this page makes the noise.
 */
export function useBurn(shown, { tipo, som, volume, nome }, { w, h, sound = false, test = null }) {
  const [screen, setScreen] = useState(shown);
  const [run, setRun] = useState(null);   // { id, kind }
  const wanted = useRef(shown);
  const tested = useRef(test);
  wanted.current = shown;
  const off = tipo === 'nao';
  useEffect(() => {
    if (off) { setScreen(shown); setRun(null); return; }
    const asked = tested.current !== test;
    if (run || (screen === shown && !asked)) return;
    tested.current = test;
    setRun({ id: Date.now(), kind: kindFor(tipo, shown), loud: asked });
  }, [shown, screen, run, off, tipo, test]);
  const height = Math.max(1, Math.round((WIDE * h) / w));
  useEffect(() => {
    if (off) return undefined;
    // a little work at a time, before the first change
    const kinds = [...new Set(['partida', 'draft', 'fora', 'pausa'].map((s) => kindFor(tipo, s)))];
    const timers = kinds.map((k, i) => setTimeout(() => burnOf(k, WIDE, height), 300 * (i + 1)));
    return () => timers.forEach(clearTimeout);
  }, [off, tipo, height]);
  return {
    screen: off ? shown : screen,
    over: run && !off && (
      <Burn key={run.id} kind={run.kind} name={nome.trim()} w={w} h={h} height={height} volume={som && (sound || run.loud) ? volume : 0}
        onCovered={() => setScreen(wanted.current)} onEnd={() => setRun(null)} />
    ),
  };
}

function Burn({ kind, name, w, h, height, volume, onCovered, onEnd }) {
  const fire = useRef(null);
  const air = useRef(null);
  const told = useRef({});
  told.current = { onCovered, onEnd };
  useLayoutEffect(() => {
    const burn = burnOf(kind, WIDE, height);
    const g = fire.current.getContext('2d');
    const image = g.createImageData(WIDE, height);
    const s = air.current.getContext('2d');
    const hush = volume > 0 ? play(kind, volume) : () => {};
    const sparks = [];
    const from = performance.now();
    let covered = false;
    let last = 0;
    let frame = 0;
    let done = false;
    const cover = () => { if (!covered) { covered = true; told.current.onCovered(); } };
    const end = () => { if (!done) { done = true; cover(); told.current.onEnd(); } };
    const draw = () => {
      const t = (performance.now() - from) / 1000;
      if (t >= COVER) cover();
      if (t >= TOTAL) { end(); return; }
      paintBurn(burn, t, image.data);
      g.putImageData(image, 0, 0);
      fly(s, sparks, kind, t, Math.min(0.05, t - last));
      last = t;
      frame = requestAnimationFrame(draw);
    };
    draw();
    // a page that is not being drawn (a hidden scene) still ends where it should
    const late = setTimeout(end, TOTAL * 1000 + 400);
    return () => { done = true; cancelAnimationFrame(frame); clearTimeout(late); hush(); };
  }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const time = { '--entra': `${COVER * 0.7}s`, '--fica': `${COVER * 0.3 + HOLD + 0.15}s`, '--golpe': `${STRIKE - 0.32}s` };
  return (
    <div className={`ob-queima ${kind}${name ? ' com-nome' : ''}`} style={time} aria-hidden="true">
      <canvas ref={fire} width={WIDE} height={height} />
      <svg className="ob-marca" viewBox="0 0 200 170" style={{ height: Math.min(h, w) * 0.36 }}>
        <path className="bigorna" d="M52 92h112c0 16-14 26-34 28v12l18 14v12H72v-12l18-14v-12C62 118 34 110 22 92z" />
        {kind === 'martelo' && <g className="martelo"><rect x="96" y="26" width="92" height="9" rx="4" /><path d="M84 8h30v44H84l-6-8V16z" /></g>}
      </svg>
      {name && <span className="ob-nome" style={{ fontSize: Math.min(Math.min(h, w) * 0.17, (w * 0.86) / (name.length * 0.62)) }}>{name}</span>}
      <canvas ref={air} width={960} height={Math.round((960 * h) / w)} />
    </div>
  );
}

/** The sparks: they rise with the fire, burst from the blow, drip with the metal. */
function fly(g, sparks, kind, t, dt) {
  const { width: W, height: H } = g.canvas;
  const add = (x, y, vx, vy, life) => sparks.push({ x, y, vx, vy, life, age: 0, size: 1 + Math.random() * 1.8 });
  const any = (n) => (Math.random() - 0.5) * n;
  const burst = (n, x, y, force) => { for (let i = 0; i < n; i++) { const a = -Math.PI * Math.random(); const v = force * (0.3 + Math.random()); add(x, y, Math.cos(a) * v, Math.sin(a) * v, 0.5 + Math.random() * 0.6); } };
  if (kind === 'martelo') {
    if (t - dt <= 0.02 && !sparks.first) { sparks.first = true; burst(40, W / 2, H * 0.52, W * 0.5); }
    if (t >= STRIKE && !sparks.blow) { sparks.blow = true; burst(110, W / 2, H * 0.52, W * 0.75); }
  } else if (t < TOTAL - 0.4) {
    const p = t > COVER + HOLD ? (t - COVER - HOLD) / 0.9 : t / COVER;
    const y = kind === 'fogo' ? H * (1.05 - Math.min(1, p)) : H * Math.min(1, p);
    for (let i = 0; i < (kind === 'fogo' ? 4 : 2); i++) add(Math.random() * W, y + any(H * 0.3), any(W * 0.12), kind === 'fogo' ? -H * (0.25 + Math.random() * 0.6) : H * Math.random() * 0.5, 0.4 + Math.random() * 0.6);
  }
  g.clearRect(0, 0, W, H);
  g.globalCompositeOperation = 'lighter';
  g.lineCap = 'round';
  for (let i = sparks.length - 1; i >= 0; i--) {
    const p = sparks[i];
    p.age += dt;
    if (p.age >= p.life) { sparks.splice(i, 1); continue; }
    p.vy += (kind === 'fogo' ? -0.1 : 1.1) * H * dt;
    p.x += p.vx * dt;
    p.y += p.vy * dt;
    const f = 1 - p.age / p.life;
    g.strokeStyle = `rgba(255, ${Math.round(120 + 120 * f)}, ${Math.round(40 + 110 * f * f)}, ${f})`;
    g.lineWidth = p.size;
    g.beginPath();
    g.moveTo(p.x, p.y);
    g.lineTo(p.x - p.vx * 0.025, p.y - p.vy * 0.025);
    g.stroke();
  }
}
