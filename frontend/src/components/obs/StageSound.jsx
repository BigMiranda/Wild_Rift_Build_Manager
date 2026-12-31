import { useEffect, useRef, useState } from 'react';
import { stageOf } from '../../liveGame.js';
import { onAir } from '../../obsScene.js';
import { buyRings, heardHere, keepHeard, lookTurn, newTurn } from '../../stageSound.js';
import { KINDS } from '../../obsBurn.js';
import { play, warmSounds } from './Burn.jsx';

/** Every place of the app that plays or chooses it, told at once. */
const told = new Set();
/** This browser's choice: [{ on, volume }, set(patch)]. */
export function useHeard() {
  const [heard, setHeard] = useState(heardHere);
  useEffect(() => { told.add(setHeard); return () => told.delete(setHeard); }, []);
  return [heard, (patch) => { const next = { ...heardHere(), ...patch }; keepHeard(next); told.forEach((f) => f(next)); }];
}

/** Only one tab of the app makes the noise: the last one looked at. */
function useOnlyOne(on) {
  const mine = useRef(false);
  useEffect(() => {
    if (!on) return undefined;
    if (!navigator.locks) { mine.current = true; return () => { mine.current = false; }; }
    let live = true;
    let letGo = null;
    const take = (steal) => navigator.locks.request('forja-sons-da-live', steal ? { steal: true } : {}, () => (live ? new Promise((done) => { mine.current = true; letGo = done; }) : null))
      .catch(() => { mine.current = false; if (live) take(false); });      // another tab took it: this one waits for it to close
    take(document.visibilityState === 'visible');
    const seen = () => { if (document.visibilityState === 'visible' && !mine.current) take(true); };
    document.addEventListener('visibilitychange', seen);
    window.addEventListener('focus', seen);
    return () => {
      live = false;
      mine.current = false;
      letGo?.();
      document.removeEventListener('visibilitychange', seen);
      window.removeEventListener('focus', seen);
    };
  }, [on]);
  return mine;
}

/**
 * The stream's sounds in the app itself, as they happen: the page in OBS makes the same ones for the stream, a little later.
 * Transitions and purchases here; the hammer of the analysis sounds where it is drawn. `scene` is the app's own (a click is heard at once).
 */
export default function StageSound({ scene, game, reader }) {
  const [heard] = useHeard();
  const mine = useOnlyOne(heard.on);
  useEffect(() => (heard.on ? warmSounds(['compra', ...KINDS]) : undefined), [heard.on]);
  const now = useRef({});
  now.current = { scene, heard };
  const ring = (kind, volume) => {
    // before the first click a browser holds every sound back, and would let them all out together
    if (mine.current && navigator.userActivation?.hasBeenActive !== false) play(kind, (volume * now.current.heard.volume) / 100);
  };
  const shown = scene && !scene.oculta ? onAir(scene, game && stageOf(game), reader) : null;
  const turn = useRef(null);
  const [, again] = useState(0);
  useEffect(() => {
    if (shown == null || !turn.current) { turn.current = shown == null ? null : newTurn(shown); return undefined; }    // hidden, the page comes back with no fire
    const { transicao } = now.current.scene;
    const r = lookTurn(turn.current, shown, Date.now(), transicao.tipo);
    turn.current = r.turn;
    if (r.kind && transicao.som && heard.on) ring(r.kind, transicao.volume);
    if (r.wait == null) return undefined;
    const timer = setTimeout(() => again((x) => x + 1), r.wait + 10);
    return () => clearTimeout(timer);
  }); // looked at on every drawing: it costs a comparison
  const bought = useRef(reader?.compra?.n);
  const event = reader?.compra;
  useEffect(() => {
    const last = bought.current;
    bought.current = event?.n;
    if (heard.on && shown === 'partida' && scene.compra.on && scene.compra.som && buyRings(event, last, Date.now())) ring('compra', scene.transicao.volume);
  }, [event?.n]); // eslint-disable-line react-hooks/exhaustive-deps
  return null;
}
