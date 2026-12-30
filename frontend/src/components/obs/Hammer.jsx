import { useEffect, useRef } from 'react';
import { asset } from '../../api.js';
import { play } from './Burn.jsx';
import { burst, flySparks, pourTrail } from './sparks.js';

/** Where the pointer is, told to whoever draws it: { tell(move), on(fn) }; a move is { x, y (0-1), clique }. */
export function pointerFeed() {
  const all = new Set();
  return { tell: (m) => all.forEach((f) => f(m)), on: (f) => { all.add(f); return () => all.delete(f); } };
}

/** The user's moves on the analysis, as the app sends them (the OBS page's side): calls `onMove` with each. */
export function useStageMoves(on, onMove) {
  const told = useRef(onMove);
  told.current = onMove;
  useEffect(() => {
    if (!on) return undefined;
    const source = new EventSource(asset('/api/draft/palco'));    // it connects again by itself when the app comes back
    source.onmessage = (e) => { try { told.current(JSON.parse(e.data)); } catch { /* not a move */ } };
    return () => source.close();
  }, [on]);
}

const IDLE = 6000;

/** The mouse as a small hammer over a w x h box: it falls at each click and throws sparks. `smooth` = the moves come now and then; `volume` = its tap on the anvil (0 = silent);
 * `trail` = it leaves a little lava where it goes. */
export default function Hammer({ feed, w, h, smooth = false, volume = 0, trail = true }) {
  const loud = useRef(volume);
  loud.current = volume;
  const tool = useRef(null);
  const air = useRef(null);
  useEffect(() => {
    const g = air.current.getContext('2d');
    const sparks = [];
    const lava = [];
    const at = { x: null, y: null };
    let to = null;
    let last = 0;
    let frame = 0;
    let hide = 0;
    const draw = (now) => {
      const dt = Math.min(0.05, last ? (now - last) / 1000 : 0.016);
      last = now;
      const k = smooth && at.x != null ? 1 - Math.exp(-dt * 22) : 1;
      at.x = (at.x ?? to.x) + (to.x - (at.x ?? to.x)) * k;
      at.y = (at.y ?? to.y) + (to.y - (at.y ?? to.y)) * k;
      if (tool.current) tool.current.style.transform = `translate(${at.x * w}px, ${at.y * h}px)`;
      const flying = flySparks(g, sparks, dt, w / 1920 + 0.4);
      const flowing = trail && pourTrail(g, lava, at.x * w, at.y * h, dt, w / 1920 + 0.4);
      const moving = Math.hypot(to.x - at.x, to.y - at.y) > 0.0005;
      frame = flying || flowing || moving ? requestAnimationFrame(draw) : 0;
      if (!frame) last = 0;
    };
    const off = feed.on((m) => {
      if (m.x == null) return;
      to = { x: m.x, y: m.y };
      const el = tool.current;
      el.style.opacity = 1;
      clearTimeout(hide);
      hide = setTimeout(() => { el.style.opacity = 0; }, IDLE);
      if (m.clique) {
        if (!smooth) { at.x = m.x; at.y = m.y; }
        el.firstChild.animate([{ transform: 'rotate(0deg)' }, { transform: 'rotate(-42deg)', offset: 0.6, easing: 'cubic-bezier(.6,0,.9,.5)' }, { transform: 'rotate(0deg)' }], { duration: 220 });
        if (loud.current > 0) play('toque', loud.current);
        burst(sparks, 34, m.x * w, m.y * h, w * 0.26, false);
      }
      if (!frame) frame = requestAnimationFrame(draw);
    });
    return () => { off(); cancelAnimationFrame(frame); clearTimeout(hide); };
  }, [feed, w, h, smooth, trail]);
  const size = Math.max(34, w * 0.03);
  return (
    <div className="ob-ponteiro" aria-hidden="true">
      <canvas ref={air} width={Math.round(w)} height={Math.round(h)} />
      {/* the head's face is the point: that is where the click lands */}
      <div ref={tool} style={{ opacity: 0 }}>
        <svg viewBox="0 0 60 60" width={size} height={size} style={{ marginTop: -size * 0.3, transformOrigin: '90% 90%' }}>
          <path className="cabo" d="M20 26l5-5 32 31a4 4 0 0 1-6 6z" /><path className="cabeca" d="M2 20L20 2l14 12-9 4-8 9-3 8z" />
        </svg>
      </div>
    </div>
  );
}
