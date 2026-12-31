/**
 * The phone's screen as the app's server passes it on (docs/ao-vivo-estudio.md; backend live/PhoneStream): `packets` cuts the
 * stream (pure), `PhoneView` decodes the picture and plays the sound with what the browser already has (WebCodecs, Web
 * Audio), and `touchLine` sends the user's touches in order, one request at a time.
 */
export const SIZE = 0;
export const SETUP = 1;
export const KEY = 2;
export const DELTA = 3;
export const SOUND = 4;
export const WANTED = 5;
const HEAD = 13;

/** The app says something at least every 2 s: a connection quiet for longer (ms) is dead, even when nobody closed it. */
const SILENCE = 6000;

/** What `promise` gives, or a failure after `ms` (and `late` is called). */
export async function inTime(promise, ms, late) {
  let timer;
  const alarm = new Promise((ok, no) => { timer = setTimeout(() => { late?.()?.catch?.(() => {}); no(new Error('silêncio')); }, ms); });
  try { return await Promise.race([promise, alarm]); } finally { clearTimeout(timer); }
}

/** A cutter: give it each chunk as it arrives, it answers the whole packets in it: [{ kind, pts (µs), data }]. */
export function packets() {
  let rest = new Uint8Array(0);
  return (chunk) => {
    const all = new Uint8Array(rest.length + chunk.length);
    all.set(rest);
    all.set(chunk, rest.length);
    const view = new DataView(all.buffer);
    const out = [];
    let at = 0;
    while (all.length - at >= HEAD) {
      const size = view.getUint32(at + 9);
      if (all.length - at - HEAD < size) break;
      out.push({ kind: all[at], pts: Number(view.getBigInt64(at + 1)), data: all.subarray(at + HEAD, at + HEAD + size) });
      at += HEAD + size;
    }
    rest = all.slice(at);
    return out;
  };
}

/** The decoder's name for an H.264 stream, read from its setup (the profile and level after the SPS's mark). */
export function codecOf(setup) {
  for (let i = 0; i + 6 < setup.length; i++) {
    if (setup[i] === 0 && setup[i + 1] === 0 && setup[i + 2] === 1 && (setup[i + 3] & 31) === 7) {
      return `avc1.${[...setup.subarray(i + 4, i + 7)].map((b) => b.toString(16).padStart(2, '0')).join('')}`;
    }
  }
  return null;
}

const joined = (a, b) => { const out = new Uint8Array(a.length + b.length); out.set(a); out.set(b, a.length); return out; };

/** Sound ahead of the ear (s): enough for a late packet; past the second, some is let go to catch up. */
const AHEAD = 0.06;
const LATE = 0.25;
const RATE = 48000;

/** The phone's sound, 16 bits, two channels: each packet right after the one before. */
class Sound {
  constructor() {
    this.ctx = new AudioContext({ sampleRate: RATE, latencyHint: 'interactive' });
    this.gain = this.ctx.createGain();
    this.gain.connect(this.ctx.destination);
    this.next = 0;
  }

  play(data) {
    const n = data.length >> 2;
    if (!n || this.ctx.state !== 'running') return;
    const now = this.ctx.currentTime;
    if (this.next < now) this.next = now + AHEAD;
    if (this.next > now + LATE) return;
    const view = new DataView(data.buffer, data.byteOffset, data.length);
    const buffer = this.ctx.createBuffer(2, n, RATE);
    for (let c = 0; c < 2; c++) {
      const to = buffer.getChannelData(c);
      for (let i = 0; i < n; i++) to[i] = view.getInt16(4 * i + 2 * c, true) / 32768;
    }
    const s = this.ctx.createBufferSource();
    s.buffer = buffer;
    s.connect(this.gain);
    s.start(this.next);
    this.next += n / RATE;
  }

  close() { this.ctx.close().catch(() => {}); }
}

/** What is decoded, in one canvas. */
class Picture {
  constructor(canvas, onSize = () => {}) {
    this.canvas = canvas;
    this.onSize = onSize;
    this.pen = canvas.getContext('2d', { alpha: false, desynchronized: true });
    this.frames = 0;
  }

  reset() {
    if (this.decoder && this.decoder.state !== 'closed') this.decoder.close();
    this.decoder = null;
  }

  take({ kind, pts, data }) {
    if (kind === SIZE) {
      const v = new DataView(data.buffer, data.byteOffset, 8);
      this.reset();
      this.onSize(v.getInt32(0), v.getInt32(4));     // 0 x 0 = turned off
    } else if (kind === SETUP) {
      this.setup = data.slice();
      this.reset();
    } else if (this.setup) this.decode(kind === KEY, pts, data);
  }

  decode(key, pts, data) {
    if (!this.decoder) {
      if (!key) return;
      const d = new VideoDecoder({ output: (f) => this.draw(f), error: () => { if (this.decoder === d) this.decoder = null; } });
      d.configure({ codec: codecOf(this.setup) ?? 'avc1.640032', optimizeForLatency: true });
      this.decoder = d;
    }
    this.decoder.decode(new EncodedVideoChunk({ type: key ? 'key' : 'delta', timestamp: pts, data: key ? joined(this.setup, data) : data }));
  }

  draw(f) {
    const { canvas } = this;
    if (canvas.width !== f.displayWidth || canvas.height !== f.displayHeight) { canvas.width = f.displayWidth; canvas.height = f.displayHeight; }
    this.pen.drawImage(f, 0, 0);
    f.close();
    this.frames++;
  }
}

/** The packets a picture can begin from: the size, the setup and what came since the last whole picture. */
export function beginning() {
  let size = null;
  let setup = null;
  let since = [];
  return {
    take(p) {
      if (p.kind === SIZE) { size = p; since = []; } else if (p.kind === SETUP) { setup = p; since = []; } else if (p.kind === KEY) since = [p]; else if (p.kind === DELTA && since.length) since.push(p);
    },
    all: () => [size, setup, ...since].filter(Boolean),
  };
}

/** Packets held for a while: `give(p, now)` keeps one, `due(now)` lets go of those `ms` old, in order; with 0 ms, of all of them. */
export function waitingRoom() {
  const queue = [];
  return {
    ms: 0,
    give(p, now) { queue.push([now, p]); },
    due(now) {
      let n = 0;
      while (n < queue.length && now - queue[n][0] >= this.ms) n++;
      return queue.splice(0, n).map((x) => x[1]);
    },
    get empty() { return !queue.length; },
    clear() { queue.length = 0; },
  };
}

/**
 * Draws the phone in a canvas until `close()`, asking again whenever the stream ends. `onSize(w, h)` when it turns;
 * `sound`: this page also plays it. `hold(ms)` draws it that much later (the stream's page, so that a cover always comes
 * before what it covers): the app's reader is then answered from a picture of its own, always the newest.
 */
export class PhoneView {
  constructor(canvas, { url, frameUrl, sound = false, onSize = () => {} }) {
    Object.assign(this, { url, frameUrl });
    this.picture = new Picture(canvas, onSize);
    this.eye = null;
    this.room = waitingRoom();
    this.first = beginning();
    this.sound = sound ? new Sound() : null;
    this.stop = new AbortController();
    this.run();
  }

  volume(v) {
    if (!this.sound) return;
    this.sound.gain.gain.value = v;
    if (v > 0) this.sound.ctx.resume().catch(() => {});
  }

  hold(ms) {
    if (ms === this.room.ms) return;
    this.room.ms = ms;
    if (ms > 0 && !this.eye) {
      this.eye = new Picture(document.createElement('canvas'));
      this.first.all().forEach((p) => this.eye.take(p));
      this.timer = setInterval(() => this.let(), 15);
    } else if (!ms) {
      this.let();
      this.free();
    }
  }

  free() {
    clearInterval(this.timer);
    this.eye?.reset();
    this.eye = null;
  }

  let() { this.room.due(performance.now()).forEach((p) => this.pass(p)); }

  close() {
    this.stop.abort();
    this.reset();
    this.free();
    this.sound?.close();
  }

  reset() {
    this.room.clear();
    this.picture.reset();
    this.eye?.reset();
  }

  async run() {
    while (!this.stop.signal.aborted) {
      try {
        const r = await fetch(this.url, { signal: this.stop.signal, cache: 'no-store' });
        if (!r.ok) throw new Error(r.status);
        const cut = packets();
        const from = r.body.getReader();
        for (;;) {
          const { done, value } = await inTime(from.read(), SILENCE, () => from.cancel());
          if (done) break;
          for (const p of cut(value)) this.take(p);
        }
      } catch { /* the app went down or the page closed */ }
      this.reset();
      await new Promise((ok) => { setTimeout(ok, 1000); });
    }
  }

  take(p) {
    if (p.kind === WANTED) { this.tell(); return; }
    if (p.kind !== SOUND) {
      this.first.take(p);
      this.eye?.take(p);
    }
    if (this.room.ms > 0) this.room.give(p, performance.now());
    else this.pass(p);
  }

  pass(p) {
    if (p.kind === SOUND) this.sound?.play(p.data);
    else this.picture.take(p);
  }

  /** The app's reader asked for what the phone shows now. */
  tell() {
    const seen = this.eye ?? this.picture;
    if (!seen.frames || !this.frameUrl) return;
    seen.canvas.toBlob((b) => b && fetch(this.frameUrl, { method: 'POST', headers: { 'Content-Type': 'image/jpeg' }, body: b }).catch(() => {}), 'image/jpeg', 0.95);
  }
}

/** Where a point of the page falls on a picture drawn whole in the middle of its box: { x, y }, 0-1 inside it. */
export function spotOn(box, [w, h], px, py) {
  const k = Math.min(box.width / w, box.height / h);
  return { x: (px - box.left - (box.width - w * k) / 2) / (w * k), y: (py - box.top - (box.height - h * k) / 2) / (h * k) };
}

/**
 * The user's touches on their way: `add(touch)` keeps their order; while one request is out the others wait, and a move
 * that another move of the same finger follows is dropped. `send(list)` = the request.
 */
export function touchLine(send) {
  let waiting = [];
  let busy = false;
  const go = async () => {
    if (busy) return;
    busy = true;
    while (waiting.length) {
      const now = waiting;
      waiting = [];
      try { await send(now); } catch { /* the phone went away: what comes next says it */ }
    }
    busy = false;
  };
  return (touch) => {
    const last = waiting.at(-1);
    if (touch.a === 2 && last?.a === 2 && last.d === touch.d) waiting[waiting.length - 1] = touch;
    else waiting.push(touch);
    go();
  };
}
