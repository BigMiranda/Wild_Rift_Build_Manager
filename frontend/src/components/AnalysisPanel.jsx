import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { nextPart, PARTS } from '../matchAnalysis.js';
import { layoutScene } from '../obsScene.js';
import { pointerFeed } from './obs/Hammer.jsx';
import SceneView from './obs/SceneView.jsx';
import { useHeard } from './obs/StageSound.jsx';
import PlanVariations from './PlanVariations.jsx';
import Replays from './Replays.jsx';
import './obs/sceneEditor.css';

/** Seconds a part stays by itself while nobody touches the screen. */
const STAYS = 20;

/**
 * The analysis after a match in the app (docs/ao-vivo-analise.md): the same drawing as the stream's, where the user clicks
 * and the OBS page follows (part, pick and the mouse as a hammer). From here the match is collected, and the user goes on
 * to the next draft when they want: nothing opens over it.
 */
export default function AnalysisPanel({ sc, data, live, byId, items, profiles, onLeave }) {
  const { analise, jogo, provaveis, fichas } = data;
  const [at, setAt] = useState({ parte: 'build', alvo: null });
  const [clip, setClip] = useState(null);
  const [heard] = useHeard();
  const box = useRef(null);
  const [k, setK] = useState(0);
  const feed = useRef(null);
  feed.current ??= pointerFeed();
  const touched = useRef(Date.now());
  const line = useRef({ busy: false, move: null });
  const scene = useMemo(() => (sc.scene ? { ...sc.scene, transicao: { ...sc.scene.transicao, tipo: 'nao' }, ar: { ...sc.scene.ar, tela: 'analise' } } : null), [sc.scene]);
  const plan = useMemo(() => (scene ? layoutScene(scene) : null), [scene]);
  const next = jogo?.id !== analise.jogo.id && jogo?.id > analise.jogo.id;

  /** One move at a time to the OBS page: while one is on its way the next ones join into the last. */
  const tell = (move) => {
    const l = line.current;
    l.move = { ...(l.move ?? {}), ...move, clique: !!(l.move?.clique || move.clique) };
    if (l.busy) return;
    l.busy = true;
    const send = async () => {
      while (l.move) {
        const m = l.move;
        l.move = null;
        try { await api.post('/api/draft/palco', m); } catch { /* the page keeps what it had */ }
        await new Promise((r) => setTimeout(r, 40));
      }
      l.busy = false;
    };
    send();
  };
  const play = (c) => { touched.current = Date.now(); setClip(c); tell({ replay: c }); };
  const go = (change) => { setAt((s) => ({ ...s, ...change })); tell(change); window.dispatchEvent(new CustomEvent('palco', { detail: change })); };
  useEffect(() => { go({ parte: 'build', alvo: null }); play(null); }, [analise.jogo.id]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    const timer = setInterval(() => {
      if (document.hidden || clip || Date.now() - touched.current < STAYS * 1000) return;
      touched.current = Date.now();
      go({ parte: nextPart(at.parte, analise.real), alvo: null });
    }, 1000);
    return () => clearInterval(timer);
  });
  useLayoutEffect(() => {
    const el = box.current;
    if (!el || !plan) return undefined;
    const read = () => setK(el.clientWidth / plan.w);
    read();
    const ro = new ResizeObserver(read);
    ro.observe(el);
    return () => ro.disconnect();
  }, [plan?.w]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!scene) return null;
  const point = (e, clique = false) => {
    touched.current = Date.now();
    const r = box.current.getBoundingClientRect();
    const move = { x: (e.clientX - r.left) / r.width, y: (e.clientY - r.top) / r.height, clique };
    feed.current.tell(move);
    tell(move);
  };
  const keys = (e) => {
    const by = { ArrowRight: 1, ArrowLeft: -1 }[e.key];
    if (!by) return;
    touched.current = Date.now();
    go({ parte: PARTS[(PARTS.indexOf(at.parte) + by + PARTS.length) % PARTS.length], alvo: null });
  };
  return (
    <section className="panel an-app" aria-label={t('air.analise')} onKeyDown={keys}>
      <div className="an-app-head">
        <h3>{t('air.analise')} <small className="muted">{analise.jogo.name}</small></h3>
        <button type="button" className={next ? 'primary' : ''} onClick={() => onLeave(next ? jogo.id : null)}>{t(next ? 'an.toDraft' : 'an.leave')}</button>
      </div>
      {sc.scene.ar.tela !== 'auto' && sc.scene.ar.tela !== 'analise' && (
        <p className="an-app-air small">{t('an.notOnAir', { name: t(`air.${sc.scene.ar.tela}`) })} <button type="button" onClick={() => sc.air({ tela: 'auto', fila: false })}>{t('an.putOnAir')}</button></p>
      )}
      <div className="se-stage an-app-stage" ref={box} style={{ aspectRatio: `${plan.w} / ${plan.h}` }} onPointerMove={(e) => point(e)} onPointerDown={(e) => point(e, true)}>
        {k > 0 && (
          <div className="se-canvas" style={{ width: plan.w, height: plan.h, transform: `scale(${k})` }}>
            <SceneView scene={scene} game={jogo} likely={provaveis} byId={byId} reader={live.reader} facts={fichas} analysis={analise} tapped={heard.on ? heard.volume / 100 : 0}
              stage={{ clip, onClipEnd: () => play(null), part: at.parte, pick: at.alvo, feed: feed.current, onPart: (p) => go({ parte: p, alvo: null }), onPick: (p) => go({ alvo: p }) }} />
          </div>
        )}
      </div>
      <Replays analise={analise} now={clip} onPlay={play} />
      <Collect {...{ analise, live }} accounts={sc.elos} />
      <PlanVariations data={analise} byId={byId} items={items} profiles={profiles} />
    </section>
  );
}

/** The match's end screens, collected by the user's click while the analysis covers the stream. */
function Collect({ analise, live, accounts }) {
  const [asked, setAsked] = useState(false);
  const [agreed, setAgreed] = useState(false);
  const [account, setAccount] = useState(null);
  const [job, setJob] = useState(null);
  const [error, setError] = useState(null);
  const running = job?.state === 'rodando';
  const names = accounts.map((x) => x.conta).filter(Boolean);
  useEffect(() => {
    if (!running) return undefined;
    const timer = setInterval(() => api.get(`/api/partidas-importadas/coletor/${job.id}`).then(setJob).catch((e) => setError(e.message)), 1500);
    return () => clearInterval(timer);
  }, [running, job?.id]);
  useEffect(() => { if (job && !running) live.again(); }, [running]); // eslint-disable-line react-hooks/exhaustive-deps
  if (analise.real) return null;
  const go = async () => {
    setError(null);
    try {
      setJob(await api.post('/api/draft/analise/coletar', { entendoOsRiscos: true, conta: account ?? names[0] ?? null }));
      setAsked(false);
      live.again();
    } catch (e) { setError(e.message); }
  };
  return (
    <div className="an-app-collect">
      {running ? (
        <>
          <span role="status">{t('an.collectNow')} <span className="muted">{job.log?.at(-1)}</span></span>
          <button type="button" onClick={() => api.post(`/api/partidas-importadas/coletor/${job.id}/parar`, {}).catch((e) => setError(e.message))}>{t('rc.stop')}</button>
        </>
      ) : asked ? (
        <>
          <p className="small">{t('an.collectRisk')}</p>
          <label><input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} /> {t('an.collectAgree')}</label>
          {names.length > 0 && <select value={account ?? names[0]} aria-label={t('air.account')} onChange={(e) => setAccount(e.target.value)}>{names.map((n) => <option key={n}>{n}</option>)}</select>}
          <button type="button" className="primary" disabled={!agreed} onClick={go}>{t('an.collect')}</button>
          <button type="button" onClick={() => setAsked(false)}>{t('an.collectNo')}</button>
        </>
      ) : (
        <><button type="button" onClick={() => setAsked(true)}>{t('an.collect')}</button><span className="small muted">{t('an.collectWhy')}</span></>
      )}
      {(error || job?.error) && <span className="se-warn small">{error ?? job.error}</span>}
    </div>
  );
}
