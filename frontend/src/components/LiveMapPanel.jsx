import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { BLUE, mmssOf, teamKey } from '../liveGame.js';
import { downFor, mapOf, objectiveClocks, setMap } from '../liveMap.js';
import { RiftGround } from '../pages/Arena.jsx';

const SIDE_COLOR = { azul: '#4a90d9', vermelho: '#d9534f' };
const HP_STEPS = [1, 0.75, 0.5, 0.25];
const FLASH_CD = 150;
const ULT_CD = 90;

/**
 * Rodada 23, part 1: Draft e partida's map. The ten champions on the Rift: a tap on a portrait and then on the map places
 * it, or drag its token; its health in four taps, "no Flash" / "no ultimate" with the second they were used; the next
 * dragon, the Herald and Baron on the clock. Everything is kept in the live game (the player's `map`).
 */
export default function LiveMapPanel({ game, onChange, now, ally }) {
  const [world, setWorld] = useState(null);
  const [rules, setRules] = useState(null);
  const [pick, setPick] = useState(null); // {side, index}
  const [drag, setDrag] = useState(null);
  const svg = useRef(null);
  useEffect(() => {
    api.get('/api/arena/rift-map').then(setWorld).catch(() => setWorld(null));
    api.get('/api/arena/rift-rules').then(setRules).catch(() => setRules(null));
  }, []);
  if (!world) return null;
  const size = world.size;
  const toWorld = (e) => {
    const s = svg.current;
    const pt = s.createSVGPoint();
    pt.x = e.clientX;
    pt.y = e.clientY;
    const p = pt.matrixTransform(s.getScreenCTM().inverse());
    return [Math.round(Math.max(0, Math.min(size, p.x))), Math.round(Math.max(0, Math.min(size, -p.y)))];
  };
  const place = (side, index, xy) => onChange(setMap(game, side, index, { x: xy[0], y: xy[1] }));
  const sides = [ally ?? BLUE, ally === BLUE ? 'vermelho' : BLUE];
  const tokens = [];
  sides.forEach((side) => (game[teamKey(side)]?.players ?? []).forEach((p, i) => {
    if (p.champion) tokens.push({ side, index: i, p, m: mapOf(p) });
  }));
  const sel = pick ? tokens.find((k) => k.side === pick.side && k.index === pick.index) : null;
  const clocks = objectiveClocks(game, rules, now);
  return (
    <section className="panel live-map">
      <h4>{t('lm.title')} <small className="muted">{t('lm.help')}</small></h4>
      <div className="lm-clocks">
        {clocks.map((c) => (
          <span key={c.key} className={`lm-clock ${c.state}`}>
            {t(`lm.obj.${c.key}`)}: {c.state === 'fora' ? t('lm.gone') : c.state === 'vivo' ? t('lm.alive') : mmssOf(c.in)}
          </span>
        ))}
      </div>
      <div className="lm-layout">
        <div className="lm-roster">
          {tokens.map((k) => (
            <button key={`${k.side}${k.index}`} type="button" className={`lm-chip${sel === k ? ' active' : ''}`}
              style={{ borderColor: SIDE_COLOR[k.side] }} onClick={() => setPick({ side: k.side, index: k.index })}>
              {k.p.champion} {k.m.x == null ? '·' : '📍'} {k.m.hp < 1 ? `${Math.round(k.m.hp * 100)}%` : ''}
              {downFor(k.m.flashAt, now, FLASH_CD) > 0 && ' ⚡✕'}{downFor(k.m.ultAt, now, ULT_CD) > 0 && ' R✕'}
            </button>
          ))}
        </div>
        <svg ref={svg} viewBox={`0 ${-size} ${size} ${size}`} className="lm-svg" role="img" aria-label={t('lm.title')}
          onClick={(e) => { if (sel && !drag) place(sel.side, sel.index, toWorld(e)); }}
          onPointerMove={(e) => { if (drag) place(drag.side, drag.index, toWorld(e)); }}
          onPointerUp={() => setDrag(null)}>
          <g transform="scale(1,-1)">
            <RiftGround world={world} />
            {tokens.filter((k) => k.m.x != null).map((k) => (
              <g key={`${k.side}${k.index}`} onPointerDown={(e) => { e.stopPropagation(); setPick({ side: k.side, index: k.index }); setDrag({ side: k.side, index: k.index }); }}>
                <circle cx={k.m.x} cy={k.m.y} r={sel === k ? 190 : 150} fill={SIDE_COLOR[k.side]} stroke={sel === k ? '#fff' : '#0b1621'} strokeWidth={sel === k ? 30 : 14}
                  opacity={0.35 + 0.65 * k.m.hp} />
                <g transform={`translate(${k.m.x},${k.m.y}) scale(1,-1)`}>
                  <text textAnchor="middle" y={60} fontSize={170} fill="#fff" fontWeight="700">{k.p.champion.slice(0, 2)}</text>
                </g>
              </g>
            ))}
          </g>
        </svg>
      </div>
      {sel && (
        <div className="row lm-tools">
          <b>{sel.p.champion}</b>
          {HP_STEPS.map((h) => (
            <button key={h} type="button" className={Math.abs(sel.m.hp - h) < 1e-9 ? 'active' : ''}
              onClick={() => onChange(setMap(game, sel.side, sel.index, { hp: h }))}>{Math.round(h * 100)}%</button>
          ))}
          <button type="button" className={downFor(sel.m.flashAt, now, FLASH_CD) > 0 ? 'active' : ''}
            onClick={() => onChange(setMap(game, sel.side, sel.index, { flashAt: downFor(sel.m.flashAt, now, FLASH_CD) > 0 ? null : Math.round(now) }))}>
            {t('lm.noFlash')}{sel.m.flashAt != null ? ` (${mmssOf(sel.m.flashAt)})` : ''}
          </button>
          <button type="button" className={downFor(sel.m.ultAt, now, ULT_CD) > 0 ? 'active' : ''}
            onClick={() => onChange(setMap(game, sel.side, sel.index, { ultAt: downFor(sel.m.ultAt, now, ULT_CD) > 0 ? null : Math.round(now) }))}>
            {t('lm.noUlt')}{sel.m.ultAt != null ? ` (${mmssOf(sel.m.ultAt)})` : ''}
          </button>
          <button type="button" onClick={() => onChange(setMap(game, sel.side, sel.index, { x: null, y: null }))}>{t('lm.remove')}</button>
        </div>
      )}
    </section>
  );
}
