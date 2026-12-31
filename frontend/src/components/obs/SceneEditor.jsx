import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { api } from '../../api.js';
import { t } from '../../i18n.js';
import { unzoom } from '../../zoom.js';
import { stageOf } from '../../liveGame.js';
import { cameraUrl, CORNERS, layoutScene, MAP_SHOWS, NAME_MAX, newArea, onAir, PROPORTIONS, readScene, screenOf, snapBox, toRect } from '../../obsScene.js';
import { newHistory, record, travel, useUndoKeys } from '../../undoKeys.js';
import { CHOICES } from '../../obsBurn.js';
import { fitScene, readPicture, sortSources, trimBlack } from '../../obsFit.js';
import { joinSound, plays, prepareRecording, programsOf, splitSound } from '../../obsStudio.js';
import { addPage, alignObs, connectObs, pictureOf, readObs, undoAlign } from '../../obsSocket.js';
import Fold from '../Fold.jsx';
import { usePhone } from '../PhonePanel.jsx';
import SceneView from './SceneView.jsx';
import { championsOf, FEW, lastCollection, usualChampion } from '../../myMatches.js';
import { play } from './Burn.jsx';
import LineParts from './LineParts.jsx';
import { numberLines } from './numberLines.js';
import './sceneEditor.css';

const link = (path) => `${window.location.origin}${window.location.pathname}${path}`;

/** The steps already done outlive the editor (the user goes to "Meu plano" and back), while the scene is still the same. */
let kept = null;
/** The connection to OBS, while the app is open. */
const line = { obs: null };

/**
 * The scene as the app keeps it: { scene, elos, mine (the user's own matches), change(fn or patch), air(patch), undo, redo }; each change is saved a moment
 * later. `air` changes what is on air: it is no step of the history, and undoing a drag never takes the pause off.
 */
export function useScene(on = true) {
  const [steps, setSteps] = useState(null);     // { past, now, future, at } of the scene
  const last = useRef(null);
  const changed = useRef(0);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const waiting = useRef(null);
  const [elos, setElos] = useState([]);
  const [mine, setMine] = useState([]);
  const out = steps?.now.ar.tela === 'fora';
  // the ranks and the matches change with a collection: read again each time they go on air
  useEffect(() => {
    if (!on) return;
    api.get('/api/draft/elos').then(setElos).catch(() => {});
    api.get('/api/draft/minhas').then(setMine).catch(() => {});
  }, [on, out]);
  useEffect(() => {
    if (!on) return undefined;
    let live = true;
    api.get('/api/draft/cena').then((s) => {
      if (!live) return;
      const now = readScene(s);
      show(kept && JSON.stringify(kept.now) === JSON.stringify(now) ? kept : newHistory(now));
    }).catch((e) => live && setError(e.message));
    return () => { live = false; };
  }, [on]); // eslint-disable-line react-hooks/exhaustive-deps
  const send = () => {
    clearTimeout(timer.current);
    const s = waiting.current;
    waiting.current = null;
    if (s) api.put('/api/draft/cena', s).then(() => setError(null)).catch((e) => setError(e.message));
  };
  useEffect(() => send, []); // eslint-disable-line react-hooks/exhaustive-deps
  const show = (h) => { last.current = h; kept = h; setSteps(h); };
  const go = (h, step = true) => {
    if (h === last.current) return;
    show(h);
    if (step) changed.current = Date.now();
    waiting.current = h.now;
    clearTimeout(timer.current);
    timer.current = setTimeout(send, 300);
  };
  const change = (patch) => {
    const s = last.current.now;
    go(record(last.current, readScene({ ...s, ...(typeof patch === 'function' ? patch(s) : patch) }), Date.now()));
  };
  const air = (patch) => {
    const h = last.current;
    go({ ...h, now: readScene({ ...h.now, ar: { ...h.now.ar, ...patch } }) }, false);
  };
  const step = (back) => {
    const h = travel(last.current, back);
    go({ ...h, now: { ...h.now, ar: last.current.now.ar } });
  };
  return {
    scene: steps?.now ?? null, elos, mine, change, air, error, at: changed.current,
    undo: steps?.past.length ? () => step(true) : null,
    redo: steps?.future.length ? () => step(false) : null,
  };
}

/**
 * "Cena do OBS": the one OBS page, controlled from here. The preview is the page itself; each piece is turned on and off,
 * dragged and resized over it, and what is not placed by hand arranges itself around the game.
 */
export default function SceneEditor({ sc, game, likely, byId, reader, facts, report, children }) {
  const { scene, change, error, undo, redo, at } = sc;
  const [sel, setSel] = useState(null);
  const [test, setTest] = useState(null);   // a new value plays a transition in the preview
  const [bought, setBought] = useState(null);   // a purchase to try in the preview
  const box = useRef(null);
  useUndoKeys(box, { undo, redo, at });
  if (!scene) return <section className="panel se"><h4>{t('scene.title')}</h4><p className="small muted">{error ?? t('scene.loading')}</p></section>;
  const plan = layoutScene(scene);
  const nameOf = (id) => (id === 'jogo' ? t('scene.p.jogo') : scene.livres.find((a) => a.id === id)?.nome ?? t(`scene.p.${id}`));
  /** One piece's own fields, wherever it lives. */
  const piece = (id, patch) => change((s) => (s.livres.some((a) => a.id === id)
    ? { livres: s.livres.map((a) => (a.id === id ? { ...a, ...patch } : a)) } : { [id]: { ...s[id], ...patch } }));
  const place = (id, box) => piece(id, { rect: toRect(box, id === 'mapa' ? plan.game : { x: 0, y: 0, w: plan.w, h: plan.h }) });
  const pieces = ['letreiro', 'mapa', 'build', 'chat', ...(scene.modelo === 'coluna' || scene.decisao.rect ? ['decisao'] : [])];
  const manual = [scene.jogo, ...pieces.map((k) => scene[k]), ...scene.livres].some((p) => p.rect);
  const allAuto = () => change((s) => ({
    jogo: { ...s.jogo, rect: null }, letreiro: { ...s.letreiro, rect: null }, build: { ...s.build, rect: null },
    mapa: { ...s.mapa, rect: null }, decisao: { ...s.decisao, rect: null }, chat: { ...s.chat, rect: null }, livres: s.livres.map((a) => ({ ...a, rect: null })),
  }));
  const isAuto = (id) => !(id === 'jogo' ? scene.jogo : scene[id] ?? scene.livres.find((a) => a.id === id))?.rect;
  const reset = (id) => !isAuto(id) && <button type="button" className="link" onClick={() => piece(id, { rect: null })}>{t('scene.auto')}</button>;

  /** A see-through area drawn out of its source's proportion: OBS fits the whole picture in it, with a strip left over. */
  const loose = (b, p) => b && Math.abs(b.w / b.h / p - 1) > 0.03 && <span className="small muted" title={t('scene.gapHelp')}>{t('scene.gap')}</span>;
  return (
    <section className="panel se" aria-label={t('scene.title')} ref={box}>
      <div className="se-head">
        <h4>{t('scene.title')}</h4>
        <span className="se-undo">
          <button type="button" disabled={!undo} title={`${t('live.undo')} (Ctrl+Z)`} aria-label={t('live.undo')} onClick={() => undo()}>↶</button>
          <button type="button" disabled={!redo} title={`${t('g.redo')} (Ctrl+Y)`} aria-label={t('g.redo')} onClick={() => redo()}>↷</button>
        </span>
      </div>
      <Stage {...{ scene, plan, elos: sc.elos, mine: sc.mine, game, likely, byId, reader, facts, report, test, bought, sel, setSel, place, nameOf }} />
      <p className="small muted se-hint">{t('scene.hint')} {manual && <button type="button" className="link" onClick={allAuto}>{t('scene.allAuto')}</button>}</p>

      <div className="se-row" role="group" aria-label={t('burn.title')}>
        <label>{t('burn.title')}{' '}
          <select value={scene.transicao.tipo} onChange={(e) => piece('transicao', { tipo: e.target.value })}>{CHOICES.map((k) => <option key={k} value={k}>{t(`burn.${k}`)}</option>)}</select>
        </label>
        {scene.transicao.tipo !== 'nao' && (
          <>
            <input className="se-text" value={scene.transicao.nome} maxLength={NAME_MAX} placeholder={t('burn.name')} aria-label={t('burn.nameLabel')} title={t('burn.nameLabel')} onChange={(e) => piece('transicao', { nome: e.target.value })} />
            <button type="button" onClick={() => setTest(Date.now())}>{t('burn.see')}</button>
            <label title={t('burn.soundHelp')}><input type="checkbox" checked={scene.transicao.som} onChange={(e) => piece('transicao', { som: e.target.checked })} /> {t('burn.sound')}</label>
            {scene.transicao.som && <label className="se-range">{t('burn.volume', { n: scene.transicao.volume })}<input type="range" min="5" max="100" step="5" value={scene.transicao.volume} onChange={(e) => piece('transicao', { volume: Number(e.target.value) })} /></label>}
          </>
        )}
      </div>
      <div className="se-row" role="group" aria-label={t('buy.title')}>
        <label title={t('buy.help')}><input type="checkbox" checked={scene.compra.on} onChange={(e) => piece('compra', { on: e.target.checked })} /> {t('buy.title')}</label>
        {scene.compra.on && <button type="button" disabled={onAir(scene, game && stageOf(game), reader) !== 'partida'} onClick={() => setBought({ n: Date.now(), oque: 'comprou', itens: [sampleItem(byId)], em: Date.now() })}>{t('burn.see')}</button>}
        {scene.compra.on && <label title={t('burn.soundHelp')}><input type="checkbox" checked={scene.compra.som} onChange={(e) => piece('compra', { som: e.target.checked })} /> {t('burn.sound')}</label>}
      </div>
      <div className="se-row" role="group" aria-label={t('tap.title')}>
        <label title={t('tap.help')}><input type="checkbox" checked={scene.mouse.som} onChange={(e) => piece('mouse', { som: e.target.checked })} /> {t('tap.title')}</label>
        <label title={t('tap.trailHelp')}><input type="checkbox" checked={scene.mouse.rastro} onChange={(e) => piece('mouse', { rastro: e.target.checked })} /> {t('tap.trail')}</label>
        {scene.mouse.som && <button type="button" onClick={() => play('toque', scene.mouse.volume)}>{t('tap.hear')}</button>}
        {scene.mouse.som && <label className="se-range">{t('burn.volume', { n: scene.mouse.volume })}<input type="range" min="5" max="100" step="5" value={scene.mouse.volume} onChange={(e) => piece('mouse', { volume: Number(e.target.value) })} /></label>}
      </div>
      <div className="se-row" role="group" aria-label={t('scene.model')}>
        {['cheio', 'coluna'].map((k) => <button key={k} type="button" className={scene.modelo === k ? 'on' : ''} aria-pressed={scene.modelo === k} onClick={() => change({ modelo: k })}>{t(`scene.m.${k}`)}</button>)}
      </div>
      {scene.modelo === 'coluna' && (
        <div className="se-row">
          <label className="se-range">{t('scene.size', { n: scene.tamanho })}<input type="range" min="60" max="88" value={scene.tamanho} onChange={(e) => change({ tamanho: Number(e.target.value) })} /></label>
          <button type="button" onClick={() => change({ lado: scene.lado === 'esquerda' ? 'direita' : 'esquerda' })}>{t(`scene.side.${scene.lado}`)} ⇄</button>
        </div>
      )}

      <ul className="se-pieces">
        <li className={sel === 'jogo' ? 'sel' : ''}>
          <span className="se-name"><i className="se-hole" /> {t('scene.p.jogo')}</span>
          <Proportion value={scene.jogo.proporcao} onChange={(proporcao) => piece('jogo', { proporcao, rect: null })} />
          {loose(plan.game, scene.jogo.proporcao)}
          {reset('jogo')}
          <PhoneInScene jogo={scene.jogo} onChange={(patch) => piece('jogo', patch)} />
        </li>
        {pieces.map((id) => (
          <li key={id} className={sel === id ? 'sel' : ''}>
            <label className="se-name"><input type="checkbox" checked={scene[id].on} onChange={(e) => piece(id, { on: e.target.checked })} /> {t(`scene.p.${id}`)}</label>
            {id === 'mapa' && scene.mapa.on && (
              <select value={scene.mapa.mostra} aria-label={t('scene.mapShows')} onChange={(e) => piece('mapa', { mostra: e.target.value })}>
                {MAP_SHOWS.map((k) => <option key={k} value={k}>{t(`scene.map.${k}`)}</option>)}
              </select>
            )}
            {id === 'mapa' && scene.mapa.on && scene.mapa.mostra === 'frase' && <input value={scene.mapa.frase} maxLength={60} aria-label={t('scene.map.frase')} onChange={(e) => piece('mapa', { frase: e.target.value })} />}
            {reset(id)}
          </li>
        ))}
        {scene.livres.map((a) => (
          <li key={a.id} className={sel === a.id ? 'sel' : ''}>
            <span className="se-name">
              <input type="checkbox" checked={a.on} aria-label={a.nome} onChange={(e) => piece(a.id, { on: e.target.checked })} /><i className="se-hole" />
              <input className="se-area" value={a.nome} maxLength={30} aria-label={t('scene.areaName')} onChange={(e) => piece(a.id, { nome: e.target.value })} />
            </span>
            {a.on && <Proportion value={a.proporcao} onChange={(proporcao) => piece(a.id, { proporcao, rect: null })} area />}
            {a.on && !a.rect && scene.modelo === 'cheio' && (
              <>
                <select value={a.canto} aria-label={t('scene.corner')} onChange={(e) => piece(a.id, { canto: e.target.value })}>{CORNERS.map((k) => <option key={k} value={k}>{t(`scene.c.${k}`)}</option>)}</select>
                <input type="range" min="8" max="45" value={a.tamanho} aria-label={t('scene.areaSize')} title={t('scene.areaSize')} onChange={(e) => piece(a.id, { tamanho: Number(e.target.value) })} />
              </>
            )}
            {a.on && a.rect && loose(plan.areas.find((x) => x.id === a.id), a.proporcao)}
            {reset(a.id)}
            {a.on && <CameraLink area={a} onChange={(patch) => piece(a.id, patch)} />}
            <button type="button" className="lp-mini" title={t('scene.removeArea')} aria-label={t('scene.removeArea')} onClick={() => change((s) => ({ livres: s.livres.filter((x) => x.id !== a.id) }))}>✕</button>
          </li>
        ))}
      </ul>
      <button type="button" onClick={() => change((s) => ({ livres: [...s.livres, newArea(t('scene.newArea', { n: s.livres.length + 1 }))] }))}>+ {t('scene.addArea')}</button>

      {scene.letreiro.on && <TickerFields letreiro={scene.letreiro} mine={sc.mine} byId={byId} onChange={(patch) => piece('letreiro', patch)} />}
      <Setup {...{ scene, plan, change, piece, nameOf }} />
      {children}
    </section>
  );
}

/** The page in small, with a box over each piece: a click picks it, a drag moves it, any side or corner resizes it (Shift keeps the proportion). */
function Stage({ scene, plan, elos, mine, game, likely, byId, reader, facts, report, test, bought, sel, setSel, place, nameOf }) {
  const ref = useRef(null);
  const [k, setK] = useState(0);
  const [drag, setDrag] = useState(null);   // { id, box }
  useLayoutEffect(() => {
    const el = ref.current;
    const read = () => setK(el.clientWidth / plan.w);
    read();
    const ro = new ResizeObserver(read);
    ro.observe(el);
    return () => ro.disconnect();
  }, [plan.w]);
  // the biggest first: a small piece is always over a big one, so that the picked game never covers the camera
  const seen = screenOf(scene, plan, onAir(scene, game && stageOf(game), reader));   // only what this screen shows can be dragged
  const boxes = [...(seen.game ? [{ id: 'jogo', ...plan.game }] : []), ...seen.areas.filter((a) => !a.fixed), ...seen.blocks].sort((a, b) => b.w * b.h - a.w * a.h);
  const at = (b) => (drag?.id === b.id ? drag.box : b);
  const hole = (id) => id === 'jogo' || plan.areas.some((a) => a.id === id);
  /** What Shift keeps: the source's proportion in a see-through area, else the piece's own. */
  const ratio = (b) => (b.id === 'jogo' ? scene.jogo.proporcao : scene.livres.find((a) => a.id === b.id)?.proporcao) ?? b.w / b.h;
  const start = (e, b, moving) => {
    if (e.button !== 0) return;
    e.preventDefault();
    e.stopPropagation();
    setSel(b.id);
    const from = { x: e.clientX, y: e.clientY };
    const lines = boxes.filter((x) => x.id !== b.id);
    let last = null;
    const move = (m) => {
      const dx = unzoom(m.clientX - from.x) / k;
      const dy = unzoom(m.clientY - from.y) / k;
      if (!last && Math.hypot(dx, dy) * k < 4) return;
      // a bar that gave way to the camera moves whole, and gives way again where it lands
      const c = moving === 'tudo' ? b.whole ?? b : b;
      const raw = { x: c.x, y: c.y, w: c.w, h: c.h };
      if (moving === 'tudo') { raw.x += dx; raw.y += dy; }
      else {
        if (moving.includes('e')) raw.w += dx;
        if (moving.includes('s')) raw.h += dy;
        if (moving.includes('w')) { raw.x += dx; raw.w -= dx; }
        if (moving.includes('n')) { raw.y += dy; raw.h -= dy; }
      }
      last = snapBox(raw, moving, lines, { W: plan.w, H: plan.h });
      if (m.shiftKey && moving.length === 2) {
        const p = ratio(b);
        const north = moving.includes('n');
        const left = moving.includes('w');
        const w = Math.min(last.w, (north ? c.y + c.h : plan.h - c.y) * p);
        last = { x: left ? c.x + c.w - w : c.x, y: north ? c.y + c.h - w / p : c.y, w, h: w / p };
      }
      setDrag({ id: b.id, box: last });
    };
    const up = () => {
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', up);
      setDrag(null);
      if (last) place(b.id, last);
    };
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
  };
  const keys = (e, b) => {
    const by = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key];
    if (!by) return;
    e.preventDefault();
    const n = e.shiftKey ? 20 : 2;
    const c = b.whole ?? b;
    place(b.id, snapBox({ x: c.x + by[0] * n, y: c.y + by[1] * n, w: c.w, h: c.h }, 'tudo', [], { W: plan.w, H: plan.h, near: 0 }));
  };
  return (
    <div className="se-stage" ref={ref} style={{ aspectRatio: `${plan.w} / ${plan.h}` }}>
      {k > 0 && (
        <>
          <div className={`se-canvas${scene.oculta ? ' off' : ''}`} style={{ width: plan.w, height: plan.h, transform: `scale(${k})` }}>
            <SceneView scene={scene} game={game} likely={likely} byId={byId} elos={elos} mine={mine} reader={reader} facts={facts} report={report} test={test} bought={bought} />
          </div>
          {boxes.map((b) => {
            const p = at(b);
            return (
              <div key={b.id} role="button" tabIndex={0} aria-label={nameOf(b.id)} className={`se-box${hole(b.id) ? ' hole' : ''}${sel === b.id ? ' sel' : ''}${drag?.id === b.id ? ' drag' : ''}`}
                style={{ left: p.x * k, top: p.y * k, width: p.w * k, height: p.h * k }}
                onPointerDown={(e) => start(e, b, 'tudo')} onFocus={() => setSel(b.id)} onKeyDown={(e) => keys(e, b)}>
                {(hole(b.id) || sel === b.id) && <span>{nameOf(b.id)}</span>}
                {['n', 's', 'e', 'w', 'nw', 'ne', 'sw'].map((d) => <u key={d} className={d} onPointerDown={(e) => start(e, b, d)} aria-hidden="true" />)}
                <i onPointerDown={(e) => start(e, b, 'se')} aria-hidden="true" />
              </div>
            );
          })}
        </>
      )}
    </div>
  );
}

/** An item to try the purchase with: a finished one with passives. */
const sampleItem = (byId) => [...byId.values()].find((i) => i.section === 'aprimorado' && i.passives?.length && i.stats?.length > 1)?.id;

/** The game drawn by the page itself, from the phone's screen in the app: no window for OBS to capture. */
function PhoneInScene({ jogo, onChange }) {
  const { state } = usePhone();
  const turn = (app) => onChange({ app, ...(app && state?.largura > state?.altura ? { proporcao: state.largura / state.altura, rect: null } : {}) });
  return (
    <span className="se-camera">
      <label title={t('fone.sceneHelp')}><input type="checkbox" checked={jogo.app} onChange={(e) => turn(e.target.checked)} /> {t('fone.scene')}</label>
      {jogo.app && <label className="se-range">{t('fone.sceneVolume', { n: jogo.volume })}<input type="range" min="0" max="100" step="5" value={jogo.volume} onChange={(e) => onChange({ volume: Number(e.target.value) })} /></label>}
      {jogo.app && state && !state.ligado && <span className="se-warn small">{t('fone.sceneOff')}</span>}
    </span>
  );
}

/** The area's own picture, drawn by the app: a camera's link (VDO.Ninja's). With none, OBS shows its source there. */
function CameraLink({ area, onChange }) {
  const [text, setText] = useState(area.link);
  useEffect(() => setText(area.link), [area.link]);
  const good = !text.trim() || cameraUrl(text);
  return (
    <span className="se-camera">
      <input type="password" autoComplete="off" spellCheck={false} value={text} placeholder={t('cam.link')} aria-label={t('cam.link')} title={t('cam.help')} onChange={(e) => setText(e.target.value)}
        onBlur={() => text !== area.link && good && onChange({ link: text.trim() })} onKeyDown={(e) => { if (e.key === 'Enter') e.currentTarget.blur(); }} />
      {!good && <span className="se-warn small">{t('cam.bad')}</span>}
      {area.link && <label title={t('cam.soundHelp')}><input type="checkbox" checked={area.som} onChange={(e) => onChange({ som: e.target.checked })} /> {t('cam.sound')}</label>}
      {area.link && <label title={t('cam.cutHelp')}><input type="checkbox" checked={area.recorte} onChange={(e) => onChange({ recorte: e.target.checked })} /> {t('cam.cut')}</label>}
      {area.link && <small className="muted">{t('cam.private')}</small>}
    </span>
  );
}

/** Width over height, by what shows it, or by the source's own numbers. */
function Proportion({ value, onChange, area = false }) {
  const list = area ? { dezesseis: 16 / 9, quatro: 4 / 3, um: 1, pe: 9 / 16 } : PROPORTIONS;
  const known = Object.keys(list).find((k) => Math.abs(list[k] - value) < 0.006);
  const [own, setOwn] = useState(null);   // { w, h } while typed
  const give = (next) => {
    setOwn(next);
    const p = Number(next.w) / Number(next.h);
    if (Number(next.w) > 0 && Number(next.h) > 0 && p >= 0.2 && p <= 6) onChange(p);
  };
  return (
    <span className="se-prop">
      <select value={own ? 'outra' : known ?? 'outra'} aria-label={t('scene.prop')} onChange={(e) => { if (e.target.value === 'outra') setOwn({ w: '', h: '' }); else { setOwn(null); onChange(list[e.target.value]); } }}>
        {Object.keys(list).map((k) => <option key={k} value={k}>{t(`scene.r.${k}`)}</option>)}
        <option value="outra">{known || own ? t('scene.r.outra') : t('scene.r.medida', { v: value.toFixed(2) })}</option>
      </select>
      {own && (
        <span className="se-wh">
          <input type="number" min="1" value={own.w} placeholder="2400" aria-label={t('scene.width')} onChange={(e) => give({ ...own, w: e.target.value })} /> ×{' '}
          <input type="number" min="1" value={own.h} placeholder="1080" aria-label={t('scene.height')} onChange={(e) => give({ ...own, h: e.target.value })} />
        </span>
      )}
    </span>
  );
}

function TickerFields({ letreiro, mine, byId, onChange }) {
  const { numeros } = letreiro;
  const set = (patch) => onChange({ numeros: { ...numeros, ...patch } });
  const lines = numeros.on ? numberLines(mine, numeros, byId) : [];
  return (
    <div className="se-ticker">
      <label>{t('scene.lines')}
        <textarea rows={3} maxLength={2000} value={letreiro.frases.join('\n')} placeholder={t('scene.linesPh')} onChange={(e) => onChange({ frases: e.target.value.split('\n') })} />
      </label>
      <div className="se-row">
        <label><input type="checkbox" checked={letreiro.partida} onChange={(e) => onChange({ partida: e.target.checked })} /> {t('scene.withMatch')}</label>
        <label className="se-range">{t('scene.pace')}<input type="range" min="20" max="220" step="10" value={letreiro.ritmo} onChange={(e) => onChange({ ritmo: Number(e.target.value) })} /></label>
      </div>
      {mine.length > 0 && (
        <div className="se-row">
          <label><input type="checkbox" checked={numeros.on} onChange={(e) => set({ on: e.target.checked })} /> {t('my.on')}</label>
          {numeros.on && (
            <>
              <select value={numeros.quais} aria-label={t('my.which')} onChange={(e) => set({ quais: e.target.value })}>
                <option value="todas">{t('my.todas', { n: mine.length })}</option>
                <option value="coleta">{t('my.coleta', { n: lastCollection(mine).length })}</option>
              </select>
              <ChampionChoice mine={mine} value={numeros.campeao} everyone onChange={(campeao) => set({ campeao })} />
            </>
          )}
        </div>
      )}
      {numeros.on && (lines.length ? (
        <ul className="se-lines">
          {lines.map((x) => (
            <li key={x.k}><label><input type="checkbox" checked={!x.off} onChange={() => set({ fora: x.off ? numeros.fora.filter((k) => k !== x.k) : [...numeros.fora, x.k] })} /> <span title={x.text}><LineParts parts={x.parts} size={24} /></span></label></li>
          ))}
        </ul>
      ) : <p className="small muted">{t('my.few', { n: FEW })}</p>)}
    </div>
  );
}

/** Whose matches: the champion played most of late (it follows the user), one of theirs, or all. */
export function ChampionChoice({ mine, value, everyone = false, onChange }) {
  const list = championsOf(mine).filter(([name, n]) => n >= FEW || name === value);
  return (
    <select value={value ?? ''} aria-label={t('my.champion')} onChange={(e) => onChange(e.target.value || null)}>
      <option value="">{t('my.usual', { name: usualChampion(mine) })}</option>
      {list.map(([name, n]) => <option key={name} value={name}>{`${name} (${n})`}</option>)}
      {everyone && <option value="todos">{t('my.everyone')}</option>}
    </select>
  );
}

/** The pixels of a picture (a file or a data address), at most `width` wide. */
async function pixelsOf(source, width = 960) {
  const img = new Image();
  const url = typeof source === 'string' ? source : URL.createObjectURL(source);
  try {
    img.src = url;
    await img.decode();
    const w = Math.min(width, img.naturalWidth);
    const h = Math.round((img.naturalHeight * w) / img.naturalWidth);
    const c = Object.assign(document.createElement('canvas'), { width: w, height: h });
    const g = c.getContext('2d', { willReadFrequently: true });
    g.drawImage(img, 0, 0, w, h);
    return g.getImageData(0, 0, w, h);
  } finally {
    if (typeof source !== 'string') URL.revokeObjectURL(url);
  }
}

/** What is done once in OBS: the page's source, and the sources that go under the see-through areas (by hand or by OBS itself). */
function Setup({ scene, plan, change, piece, nameOf }) {
  const [copied, setCopied] = useState(false);
  const [password, setPassword] = useState('');
  const [state, setState] = useState(null);     // what OBS has: { scene, canvas, sources }
  const [moved, setMoved] = useState(null);
  const [msg, setMsg] = useState(null);
  const [busy, setBusy] = useState(false);
  const [programs, setPrograms] = useState(null);   // the windows open now, once asked
  const [chosen, setChosen] = useState([]);
  const [sound, setSound] = useState(() => { try { return JSON.parse(localStorage.getItem('obs.som')); } catch { return null; } });   // what the split changed, to undo
  const keepSound = (kept) => { setSound(kept); if (kept) localStorage.setItem('obs.som', JSON.stringify(kept)); else localStorage.removeItem('obs.som'); };
  // the connection stays while the app is open: the password is typed once, and is kept nowhere
  const obs = useRef(line.obs?.open ? line.obs : null);
  useEffect(() => { if (obs.current) run(async () => setState(await readObs(obs.current))); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const address = link('#/obs/cena');
  const areas = [{ id: 'jogo', ...plan.game }, ...plan.areas];
  const sourceOf = (id) => (id === 'jogo' ? scene.jogo.fonte : scene.livres.find((a) => a.id === id)?.fonte) ?? '';
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(address);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch { /* no clipboard: the address is on the screen */ }
  };
  const run = async (fn) => {
    setBusy(true);
    setMsg(null);
    try {
      await fn();
    } catch (e) {
      setMsg(t(e.message === 'senha' ? 'scene.o.password' : e.message === 'fora' ? 'scene.o.away' : 'scene.o.error', { msg: e.message }));
      if (e.message === 'fora') setState(null);
    } finally {
      setBusy(false);
    }
  };
  const connect = () => run(async () => {
    obs.current?.close();
    obs.current = await connectObs(password);
    line.obs = obs.current;
    setPassword('');
    const got = await readObs(obs.current);
    setState(got);
    change({ tela: got.canvas });
  });
  /** A source chosen for an area also tells its real proportion. */
  const choose = (id, name) => {
    const s = state.sources.find((x) => x.name === name);
    const p = s && s.w > 0 && s.h > 0 ? { proporcao: s.w / s.h, rect: null } : {};
    piece(id, { fonte: name || null, ...p });
  };
  const align = () => run(async () => {
    const now = await readObs(obs.current);
    setState(now);
    const done = await alignObs(obs.current, now, areas.map((a) => ({ name: sourceOf(a.id), box: a })).filter((p) => p.name));
    setMoved(done);
    setMsg(done.length ? t('scene.o.done', { names: done.map((m) => m.name).join(', ') }) : t('scene.o.none'));
  });
  /** Our pieces around what was found, in one step of the undo. */
  const fit = (found) => {
    const { patch, without } = fitScene(scene, found);
    change(patch);
    setMsg([
      t('scene.fit.done', { game: found.game.name ?? t('scene.p.jogo'), others: found.areas.length ? found.areas.map((a) => a.name).join(', ') : t('scene.fit.nothing') }),
      without.length && t('scene.fit.without', { names: without.map((k) => t(`scene.p.${k}`)).join(', ') }),
    ].filter(Boolean).join(' '));
  };
  const fitObs = () => run(async () => {
    const now = await readObs(obs.current);
    setState(now);
    const found = sortSources(now, scene.jogo.fonte);
    if (!found.game) { setMsg(t('scene.fit.empty')); return; }
    // the game may be drawn smaller than its own source, with black strips
    const game = await pictureOf(obs.current, found.game.name).then((p) => pixelsOf(p)).then((px) => trimBlack(px, found.game)).catch(() => found.game);
    fit({ canvas: now.canvas, game, areas: found.areas });
  });
  const fitPicture = (file) => run(async () => {
    const px = await pixelsOf(file);
    const [W, H] = scene.tela;
    if (Math.abs(px.width / px.height / (W / H) - 1) > 0.02) { setMsg(t('scene.fit.shape', { w: W, h: H })); return; }
    const found = readPicture(px, [W, H], (n) => t('scene.newArea', { n }));
    if (found) fit(found); else setMsg(t('scene.fit.empty'));
  });
  const put = () => run(async () => {
    const name = await addPage(obs.current, state, address);
    setState(await readObs(obs.current));
    setMsg(t('scene.fit.added', { name, scene: state.scene }));
  });
  const canRecord = () => run(async () => {
    const { pasta, formato } = await prepareRecording(obs.current, state.scene, address.replace('#/obs/cena', ''));
    if (pasta) await api.post('/api/aovivo/gravacoes', { pasta });
    setState(await readObs(obs.current));
    setMsg([t('studio.ready', { folder: pasta ?? '—' }), !plays(formato) && t('studio.format', { f: formato })].filter(Boolean).join(' '));
  });
  const listPrograms = () => run(async () => setPrograms(await programsOf(obs.current, state.scene)));
  const split = () => run(async () => {
    const kept = await splitSound(obs.current, state.scene, chosen);
    keepSound(kept);
    setMsg(t(kept.page || kept.created.length ? 'studio.split' : 'studio.silent'));
  });
  const join = () => run(async () => { await joinSound(obs.current, sound); keepSound(null); setMsg(t('studio.joined')); });
  const undo = () => run(async () => { await undoAlign(obs.current, moved); setMoved(null); setMsg(t('scene.o.undone')); });
  return (
    <Fold title={t('scene.once')}>
      <ol className="se-steps small">
        <li>{t('scene.s.source', { w: scene.tela[0], h: scene.tela[1] })}
          <div className="se-row"><code>{address}</code><button type="button" onClick={copy}>{t(copied ? 'plan.obs.copied' : 'plan.obs.copy')}</button><a href="#/obs/cena" target="_blank" rel="noreferrer">{t('plan.obs.open')}</a></div>
        </li>
        <li>{t('scene.s.order')}</li>
        <li>{t('scene.s.place')}
          <table className="se-table">
            <thead><tr><th>{t('scene.area')}</th><th>X</th><th>Y</th><th>{t('scene.width')}</th><th>{t('scene.height')}</th>{state && <th>{t('scene.o.source')}</th>}</tr></thead>
            <tbody>
              {areas.map((a) => (
                <tr key={a.id}><td>{nameOf(a.id)}</td><td>{a.x}</td><td>{a.y}</td><td>{a.w}</td><td>{a.h}</td>
                  {state && <td><select value={sourceOf(a.id)} aria-label={t('scene.o.sourceOf', { name: nameOf(a.id) })} onChange={(e) => choose(a.id, e.target.value)}><option value="">—</option>{state.sources.map((s) => <option key={s.id} value={s.name}>{s.name}</option>)}</select></td>}
                </tr>
              ))}
            </tbody>
          </table>
        </li>
      </ol>
      <h5>{t('scene.o.title')}</h5>
      <p className="small muted">{t('scene.o.help')}</p>
      <form className="se-row" onSubmit={(e) => { e.preventDefault(); if (state) run(async () => setState(await readObs(obs.current))); else connect(); }}>
        {!state && <input type="text" autoComplete="username" value="OBS" readOnly hidden />}
        {!state && <input type="password" autoComplete="current-password" value={password} placeholder={t('scene.o.passwordPh')} aria-label={t('scene.o.passwordPh')} onChange={(e) => setPassword(e.target.value)} />}
        <button type="submit" disabled={busy}>{t(state ? 'scene.o.again' : 'scene.o.connect')}</button>
        {state && <button type="button" className="primary" disabled={busy} title={t('scene.fit.help')} onClick={fitObs}>{t('scene.fit.go')}</button>}
        {state && !state.sources.some((s) => s.ours) && <button type="button" disabled={busy} title={t('scene.fit.addHelp')} onClick={put}>{t('scene.fit.add')}</button>}
        {state && <button type="button" disabled={busy || !areas.some((a) => sourceOf(a.id))} onClick={align}>{t('scene.o.align')}</button>}
        {moved?.length > 0 && <button type="button" disabled={busy} onClick={undo}>{t('scene.o.undo')}</button>}
      </form>
      {state && (
        <div className="se-sound small">
          <h5>{t('studio.title')}</h5>
          <div className="se-row"><button type="button" disabled={busy} onClick={canRecord}>{t('studio.record')}</button><span className="muted">{t('studio.recordHelp')}</span></div>
          <p className="muted">{t('studio.soundHelp')}</p>
          {!scene.jogo.app && !programs && <p className="se-warn">{t('studio.noGame')}</p>}
          <div className="se-row">
            {sound ? <button type="button" disabled={busy} onClick={join}>{t('studio.join')}</button> : <button type="button" className="primary" disabled={busy} onClick={split}>{t('studio.splitGo')}</button>}
            {!sound && <button type="button" disabled={busy} onClick={listPrograms}>{t('studio.programs')}</button>}
          </div>
          {!sound && programs?.map((p) => (
            <label key={p.value}><input type="checkbox" checked={chosen.includes(p.value)} onChange={(e) => setChosen((c) => (e.target.checked ? [...c, p.value] : c.filter((x) => x !== p.value)))} /> {p.name}</label>
          ))}
        </div>
      )}
      <label className="se-row small">{t('scene.fit.picture')}
        <input type="file" accept="image/*" disabled={busy} onChange={(e) => { const f = e.target.files[0]; e.target.value = ''; if (f) fitPicture(f); }} />
      </label>
      {state && <p className="small muted">{t('scene.o.on', { name: state.scene })}</p>}
      {msg && <p className="small" role="status">{msg}</p>}
    </Fold>
  );
}
