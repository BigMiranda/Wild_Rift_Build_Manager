import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { statLabel, statValue } from '../../format.js';
import { t } from '../../i18n.js';
import { BLOWS } from '../../obsBurn.js';
import ItemIcon from '../ItemIcon.jsx';
import { play } from './Burn.jsx';
import { burst, flySparks } from './sparks.js';

/** Seconds a purchase stays, and something undone or sold. Short: a fight may be going on. */
const STAYS = { comprou: 3, desfez: 1.5, vendeu: 1.5 };
/** Seconds after which it is no news any more (the page was closed, or the app away). */
const OLD = 5;

/**
 * What the user just did in the shop (the phone's reader): an item bought is hammered on the anvil with what it gives; one
 * undone or sold is only said. `event` = { n, oque, itens, em }; each `n` plays once, in `box`.
 */
export default function Purchase({ event, box, byId, volume = 0 }) {
  const [now, setNow] = useState(null);
  const seen = useRef(event?.n);
  useEffect(() => {
    if (!event || event.n === seen.current) return;
    seen.current = event.n;
    if ((Date.now() - event.em) / 1000 < OLD && event.itens?.some((id) => byId.has(id))) setNow(event);
  }, [event, byId]);
  useEffect(() => {
    if (!now) return undefined;
    const timer = setTimeout(() => setNow(null), STAYS[now.oque] * 1000);
    return () => clearTimeout(timer);
  }, [now]);
  if (!now) return null;
  const items = now.itens.map((id) => byId.get(id)).filter(Boolean).sort((a, b) => b.cost - a.cost);
  return now.oque === 'comprou'
    ? <Forged key={now.n} items={items} box={box} volume={volume} />
    : <Undone key={now.n} item={items[0]} kind={now.oque} box={box} />;
}

function Forged({ items, box, volume }) {
  const [item] = items;
  const air = useRef(null);
  const u = Math.min(box.w / 100, box.h / 100);
  const stats = item.stats.filter((s) => s.ratio == null && !s.passive && s.value != null).slice(0, 4);
  const said = (item.passives ?? []).map((p) => p.name).filter(Boolean).slice(0, 2);
  useLayoutEffect(() => {
    const g = air.current.getContext('2d');
    const { width, height } = g.canvas;
    const sparks = [];
    const from = performance.now();
    const blows = [...BLOWS];
    let last = from;
    let frame = 0;
    const draw = (now) => {
      const at = (now - from) / 1000;
      while (blows.length && at >= blows[0]) {
        blows.shift();
        burst(sparks, blows.length ? 26 : 60, width / 2, height * 0.4, width * 1.1);
      }
      flySparks(g, sparks, Math.min(0.05, (now - last) / 1000), width / 420);
      last = now;
      if (blows.length || sparks.length) frame = requestAnimationFrame(draw);
    };
    frame = requestAnimationFrame(draw);
    const hush = volume > 0 ? play('compra', volume) : () => {};
    return () => { cancelAnimationFrame(frame); hush(); };
  }, []); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <div className="ob ob-compra" role="status" style={{ inset: 'auto', left: box.x, top: box.y, width: box.w, height: box.h, '--u': `${u}px`, '--fica': `${STAYS.comprou}s` }}>
      <div className="ob-compra-peca">
        <span className="ob-compra-item"><ItemIcon eager id={item.id} size={Math.round(30 * u)} /></span>
        <svg viewBox="0 0 200 188" aria-hidden="true">
          <path className="bigorna" d="M52 92h112c0 16-14 26-34 28v12l18 14v12H72v-12l18-14v-12C62 118 34 110 22 92z" />
          <g className="martelo"><rect x="96" y="26" width="92" height="9" rx="4" /><path d="M84 8h30v44H84l-6-8V16z" /></g>
        </svg>
      </div>
      <strong>{item.name}{items.length > 1 && <small> +{items.length - 1}</small>}</strong>
      <ul>{stats.map((s, i) => <li key={s.type} style={{ '--i': i }}><b>+{statValue(s.type, s.value)}</b> {statLabel(s.type)}</li>)}</ul>
      {said.length > 0 && <p>{said.join(' · ')}</p>}
      <canvas ref={air} width={Math.round(box.w * 1.5)} height={Math.round(box.h * 1.5)} />
    </div>
  );
}

function Undone({ item, kind, box }) {
  const u = Math.min(box.w, box.h) / 100;
  return (
    <div className="ob ob-desfez" role="status" style={{ inset: 'auto', left: box.x, top: box.y + box.h - 17 * u, width: box.w, height: 17 * u, '--u': `${u}px` }}>
      <ItemIcon eager id={item.id} size={Math.round(12 * u)} /><span>{t(`buy.${kind}`)}</span><b>{item.name}</b>
    </div>
  );
}
