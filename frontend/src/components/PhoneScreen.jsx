import { useEffect, useRef, useState } from 'react';
import { api, asset } from '../api.js';
import { PhoneView, spotOn, touchLine } from '../phoneStream.js';
import './phoneScreen.css';

/**
 * The phone's screen (docs/ao-vivo-estudio.md). `hand`: the user's own clicks and fingers on it go to the phone; the OBS page
 * only shows it, and nothing while the phone's screen is off. `volume` 0-1 (null = no sound comes to this page at all). `late` =
 * how much later than the phone it is drawn (ms).
 */
export default function PhoneScreen({ hand = false, volume = null, late = 0, onSize, label, style, className = '' }) {
  const canvas = useRef(null);
  const view = useRef(null);
  const [seen, setSeen] = useState(false);
  const sound = volume != null;
  const told = useRef(onSize);
  told.current = onSize;
  useEffect(() => {
    if (!('VideoDecoder' in window)) return undefined;
    const v = new PhoneView(canvas.current, { url: asset(`/api/aovivo/tela/imagem?som=${sound}`), frameUrl: asset('/api/aovivo/tela/quadro'), sound, onSize: (w, h) => { setSeen(w > 0); told.current?.(w, h); } });
    view.current = v;
    return () => { view.current = null; v.close(); };
  }, [sound]);
  useEffect(() => { if (sound) view.current?.volume(volume); }, [sound, volume]);
  useEffect(() => { view.current?.hold(late); }, [late, sound]);
  useHand(canvas, hand);
  return <canvas ref={canvas} className={`fone-tela ${className}`} style={seen || hand ? style : { ...style, visibility: 'hidden' }} aria-label={label} role="img" width="16" height="9" />;
}

/** Passes on what the user really does on the picture, and nothing a script makes up. */
function useHand(canvas, on) {
  const [line] = useState(() => touchLine((list) => api.post('/api/aovivo/tela/toque', list)));
  useEffect(() => {
    const el = canvas.current;
    if (!on || !el) return undefined;
    const fingers = new Map();
    const at = (e) => spotOn(el.getBoundingClientRect(), [el.width, el.height], e.clientX, e.clientY);
    const clamp = ({ x, y }) => ({ x: Math.max(0, Math.min(0.9999, x)), y: Math.max(0, Math.min(0.9999, y)) });
    const down = (e) => {
      const p = at(e);
      if (!e.isTrusted || e.button !== 0 || p.x < 0 || p.x >= 1 || p.y < 0 || p.y >= 1) return;   // the bars beside the picture are not the phone
      e.preventDefault();
      let d = 0;
      while ([...fingers.values()].includes(d)) d++;
      fingers.set(e.pointerId, d);
      el.setPointerCapture(e.pointerId);
      line({ a: 0, d, ...p });
    };
    const move = (e) => { if (e.isTrusted && fingers.has(e.pointerId)) line({ a: 2, d: fingers.get(e.pointerId), ...clamp(at(e)) }); };
    const up = (e) => {
      if (!fingers.has(e.pointerId)) return;
      line({ a: 1, d: fingers.get(e.pointerId), ...clamp(at(e)) });
      fingers.delete(e.pointerId);
    };
    const back = (e) => { e.preventDefault(); if (e.isTrusted) api.post('/api/aovivo/tela/botao', { qual: 'voltar' }).catch(() => {}); };
    const all = [['pointerdown', down], ['pointermove', move], ['pointerup', up], ['pointercancel', up], ['contextmenu', back]];
    all.forEach(([k, f]) => el.addEventListener(k, f));
    return () => all.forEach(([k, f]) => el.removeEventListener(k, f));
  }, [canvas, on, line]);
}
