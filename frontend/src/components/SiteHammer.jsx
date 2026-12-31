import { useEffect, useRef } from 'react';
import { hammerCursor, QUIET } from '../siteHammer.js';
import { play, warmSounds } from './obs/Burn.jsx';
import { burst, flySparks, pourTrail } from './obs/sparks.js';

/** How loud a tap is (0-100): the same as the stream's own, by default. */
const VOLUME = 30;
/** px the hand may slip between the press and the release and still be one tap; past it, it is a drag. */
const SLIP = 6;
/** ms the hammer stays up at least, so that a quick click is seen. */
const RAISED = 80;
/** ms until a press whose release never came (a native list took it) lets the hammer down. */
const FORGET = 1500;

/** The mouse as a hammer over the page: raised while the button is held, a tap with sparks when it comes down, a little lava behind it. */
export default function SiteHammer({ sound }) {
  const loud = useRef(sound);
  useEffect(() => (sound ? warmSounds(['toque']) : undefined), [sound]);
  useEffect(() => {
    if (sound && !loud.current) play('toque', VOLUME);     // turned on just now: this is how it sounds
    loud.current = sound;
  }, [sound]);

  useEffect(() => {
    const root = document.documentElement;
    root.style.setProperty('--cursor', hammerCursor());
    root.style.setProperty('--cursor-mao', hammerCursor({ hot: true, or: 'pointer' }));
    root.classList.add('mouse-martelo');
    const still = matchMedia('(prefers-reduced-motion: reduce)');
    // outside the body, which the interface's size zooms; not drawn at all while nothing flies
    const air = document.createElement('canvas');
    air.className = 'martelo-ar';
    air.setAttribute('aria-hidden', 'true');
    air.hidden = true;
    root.append(air);
    const g = air.getContext('2d');
    const sparks = [];
    const lava = [];
    let at = null;
    let last = 0;
    let frame = 0;
    let held = null;      // the press: { x, y, since, timer }
    let raised = null;    // what shows the hammer up: { el, was, timer }

    const draw = (now) => {
      const dt = Math.min(0.05, last ? (now - last) / 1000 : 0.016);
      last = now;
      const flying = flySparks(g, sparks, dt, 0.7);
      const flowing = pourTrail(g, lava, at.x, at.y, dt, 0.8);
      frame = flying || flowing ? requestAnimationFrame(draw) : 0;
      if (!frame) { last = 0; lava.length = 0; air.hidden = true; }
    };
    const wake = () => {
      if (frame || still.matches || document.hidden) return;
      if (air.width !== window.innerWidth || air.height !== window.innerHeight) { air.width = window.innerWidth; air.height = window.innerHeight; }
      air.hidden = false;
      frame = requestAnimationFrame(draw);
    };
    const quiet = (e) => e.pointerType !== 'mouse' || !!e.target.closest?.(QUIET);
    const rest = () => {
      if (!raised) return;
      clearTimeout(raised.timer);
      raised.el.style.cursor = raised.was;
      raised = null;
    };
    const lower = () => {
      if (!held) return;
      clearTimeout(held.timer);
      if (raised) raised.timer = setTimeout(rest, Math.max(0, RAISED - (performance.now() - held.since)));
      held = null;
    };
    const strike = (x, y) => {
      if (loud.current) play('toque', VOLUME);
      if (still.matches) return;
      at = { x, y };
      burst(sparks, 16, x, y, 190, false);
      wake();
    };

    const move = (e) => {
      if (quiet(e)) { lava.length = 0; return; }
      at = { x: e.clientX, y: e.clientY };
      wake();
    };
    const down = (e) => {
      if (e.button !== 0 || quiet(e)) return;
      lower();
      rest();
      const el = e.target;
      if (el.closest('select')) { strike(e.clientX, e.clientY); return; }     // its list takes the release
      const kind = getComputedStyle(el).cursor;
      held = { x: e.clientX, y: e.clientY, since: performance.now(), timer: setTimeout(lower, FORGET) };
      // over text to write or something to drag the pointer keeps saying so; and only what is under it changes: on the
      // whole page it would make the browser work out every style again
      if (kind.startsWith('url(') && el.style) {
        raised = { el, was: el.style.cursor };
        el.style.cursor = hammerCursor({ hot: kind.endsWith('pointer'), up: true });
      }
    };
    const up = (e) => {
      if (!held) return;
      const near = Math.hypot(e.clientX - held.x, e.clientY - held.y) <= SLIP;
      lower();
      if (near && e.button === 0) strike(e.clientX, e.clientY);
    };
    // the window's own: a click also takes the focus off what had it, and that is told here too
    const away = (e) => { if (e.target === window) lower(); };
    const on = { pointermove: move, pointerdown: down, pointerup: up, pointercancel: lower, blur: away };
    for (const [k, f] of Object.entries(on)) window.addEventListener(k, f, { capture: true, passive: true });
    return () => {
      for (const [k, f] of Object.entries(on)) window.removeEventListener(k, f, { capture: true });
      lower();
      rest();
      cancelAnimationFrame(frame);
      air.remove();
      root.classList.remove('mouse-martelo');
      root.style.removeProperty('--cursor');
      root.style.removeProperty('--cursor-mao');
    };
  }, []);
  return null;
}
