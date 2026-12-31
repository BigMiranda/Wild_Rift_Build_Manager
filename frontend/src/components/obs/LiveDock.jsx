import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { api } from '../../api.js';
import { t } from '../../i18n.js';
import { mmssOf, stageOf } from '../../liveGame.js';
import { layoutScene, onAir } from '../../obsScene.js';
import { censorScenes } from '../../obsStudio.js';
import { addEvent, enemyOf } from '../../liveGame.js';
import ChatPanel from '../ChatPanel.jsx';
import { useStudio } from '../Studio.jsx';
import { ObjectiveIcon } from '../ObjectivesPicker.jsx';
import { objectiveSays, useObjectives } from './Objectives.jsx';
import SceneView from './SceneView.jsx';
import './liveDock.css';

/**
 * The column that never leaves the Ao vivo, whatever is open beside it (docs/ao-vivo-obs.md): what the OBS page is drawing
 * now, the button that closes camera and microphone at once, and the chat.
 */
export default function LiveDock({ sc, last, byId, live, onGame }) {
  const { obs } = useStudio(2000);
  const [open, setOpen] = useState(() => localStorage.getItem('dock.aberta') !== 'nao');
  const show = (v) => { setOpen(v); localStorage.setItem('dock.aberta', v ? 'sim' : 'nao'); };
  // the analysis panel beside it tells here too what is open, so this drawing is the OBS page's
  const [at, setAt] = useState({ parte: 'build', alvo: null });
  useEffect(() => {
    const hear = (e) => setAt((s) => ({ ...s, ...e.detail }));
    window.addEventListener('palco', hear);
    return () => window.removeEventListener('palco', hear);
  }, []);
  if (!sc.scene) return null;
  const { scene } = sc;
  const drawn = onAir(scene, last?.jogo && stageOf(last.jogo), live.reader);
  return (
    <aside className={`live-dock${open ? '' : ' shut'}`} aria-label={t('dock.title')}>
      <header>
        <span className={`dock-obs${obs?.aoVivo ? ' air' : obs?.ligado ? ' there' : ''}`} role="status">{t(obs?.aoVivo ? 'dock.live' : obs?.ligado ? 'dock.obs' : 'dock.noObs')}</span>
        {obs?.cena && <small className="muted" title={t('dock.scene')}>{obs.cena}</small>}
        <button type="button" aria-expanded={open} onClick={() => show(!open)}>{t(open ? 'dock.hide' : 'dock.show')}</button>
      </header>
      <Censor sc={sc} obs={obs} />
      {onGame && <Taken game={last?.jogo} reader={live.reader} onGame={onGame} />}
      {open && (
        <>
          <figure className="dock-view">
            <Small scene={scene}>
              <SceneView scene={scene} game={last?.jogo ?? null} likely={last?.provaveis} byId={byId} elos={sc.elos} mine={sc.mine} reader={live.reader} facts={last?.fichas} analysis={last?.analise} report={last?.relatorio} stage={{ part: at.parte, pick: at.alvo }} />
            </Small>
            <figcaption className="small muted">{t(scene.oculta ? 'dock.hidden' : 'dock.now')} {!scene.oculta && <b>{t(`air.${drawn}`)}</b>}</figcaption>
          </figure>
          <ChatPanel />
        </>
      )}
    </aside>
  );
}

/** The objectives' clocks, and the click that tells which team took one: from it the next one's time is counted. */
function Taken({ game, reader, onGame }) {
  const now = useObjectives(game && stageOf(game) === 'partida' ? game : null, reader);
  if (!now) return null;
  const tell = (o, side) => {
    onGame((g) => addEvent(g, { t: Math.round(now.second), kind: o.key === 'anciao' ? 'dragao' : o.key, side, ...(o.key === 'anciao' ? { detail: 'Ancião' } : {}) }));
  };
  return (
    <ul className="dock-taken" aria-label={t('obj.title')}>
      {now.list.map((o) => (
        <li key={o.key}>
          <ObjectiveIcon kind={{ anciao: 'elder', arauto: 'herald', barao: 'baron' }[o.key] ?? 'dragao'} size={18} />
          <span>{t(`obj.${o.key}`)} <small className="muted">{o.state === 'espera' ? mmssOf(Math.ceil(o.in)) : objectiveSays(o)}</small></span>
          {o.state === 'vivo' && <>
            <button type="button" title={t('obj.takenHelp')} onClick={() => tell(o, game.allySide)}>{t('obj.we')}</button>
            <button type="button" title={t('obj.takenHelp')} onClick={() => tell(o, enemyOf(game.allySide))}>{t('obj.they')}</button>
          </>}
        </li>
      ))}
    </ul>
  );
}

/** The scene drawn whole in the width there is. */
function Small({ scene, children }) {
  const box = useRef(null);
  const [k, setK] = useState(0);
  const { w, h } = layoutScene(scene);
  useLayoutEffect(() => {
    const el = box.current;
    const read = () => setK(el.clientWidth / w);
    read();
    const ro = new ResizeObserver(read);
    ro.observe(el);
    return () => ro.disconnect();
  }, [w]);
  return (
    <div className="dock-stage" ref={box} style={{ aspectRatio: `${w} / ${h}` }}>
      {k > 0 && <div className={`se-canvas${scene.oculta ? ' off' : ''}`} style={{ width: w, height: h, transform: `scale(${k})` }}>{children}</div>}
    </div>
  );
}

/**
 * Camera and microphone closed in one click: the app covers the camera in its scene, and OBS goes to the scene without the
 * microphone, which only OBS has. A change of scene made in OBS itself shows here too.
 */
function Censor({ sc, obs }) {
  const { scene, air, change } = sc;
  const [error, setError] = useState(null);
  const cenas = obs?.cenas ?? [];
  const found = censorScenes(cenas, obs?.cena);
  const cena = cenas.includes(scene.censura.cena) ? scene.censura.cena : found.cena;
  const normal = cenas.includes(scene.censura.normal) ? scene.censura.normal : found.normal;
  const on = scene.ar.censura;
  const muted = !!cena && obs?.cena === cena;
  const seen = useRef(null);
  useEffect(() => {
    const before = seen.current;
    seen.current = obs?.cena ?? null;
    if (!before || !obs?.cena || before === obs.cena || !cena) return;
    if (obs.cena === cena && !on) air({ censura: true });
    if (before === cena && obs.cena !== cena && on) air({ censura: false });
  }, [obs?.cena]); // eslint-disable-line react-hooks/exhaustive-deps
  const go = () => {
    const next = !on;
    setError(null);
    air({ censura: next });
    const to = next ? cena : normal;
    if (obs?.controla && to && to !== obs.cena) api.post('/api/aovivo/obs/cena', { nome: to }).catch((e) => setError(e.message));
  };
  const say = error ?? (on ? t(muted ? 'censor.both' : 'censor.cameraOnly') : muted ? t('censor.stillMuted') : null);
  return (
    <div className={`dock-censor${on ? ' on' : ''}`}>
      <button type="button" className={on ? 'active' : ''} aria-pressed={on} title={t('censor.help')} onClick={go}>{t(on ? 'censor.off' : 'censor.on')}</button>
      {say && <span role="status" className={`small ${on && muted && !error ? 'muted' : 'se-warn'}`}>{say}</span>}
      {cenas.length > 1 && (
        <details className="small">
          <summary>{t('censor.scenes')}</summary>
          <label>{t('censor.normal')} <select value={normal ?? ''} onChange={(e) => change((s) => ({ censura: { ...s.censura, normal: e.target.value } }))}>{cenas.map((n) => <option key={n}>{n}</option>)}</select></label>
          <label>{t('censor.closed')} <select value={cena ?? ''} onChange={(e) => change((s) => ({ censura: { ...s.censura, cena: e.target.value || null } }))}><option value="">{t('censor.none')}</option>{cenas.map((n) => <option key={n}>{n}</option>)}</select></label>
        </details>
      )}
    </div>
  );
}
