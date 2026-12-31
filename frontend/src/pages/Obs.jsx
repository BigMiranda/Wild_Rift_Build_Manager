import { Component, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { setLanguage, loadSettings, t } from '../i18n.js';
import { shapeOf } from '../livePlan.js';
import { onAir, readScene } from '../obsScene.js';
import { stageOf } from '../liveGame.js';
import { nextPart } from '../matchAnalysis.js';
import { warmSounds } from '../components/obs/Burn.jsx';
import { KINDS } from '../obsBurn.js';
import { pointerFeed, useStageMoves } from '../components/obs/Hammer.jsx';
import { setRuneCatalog } from '../runes.js';
import { Square, Strip, Whole } from '../components/obs/pieces.jsx';
import SceneView, { matchOf } from '../components/obs/SceneView.jsx';
import './obs.css';

/**
 * OBS keeps this page open for days: when the app has a newer one (`app` = its main script), it loads itself again. Once
 * for each version, so that a kept old copy never makes it load for ever.
 */
function renew(app) {
  if (!import.meta.env.PROD || !app) return;
  const name = app.split('/').pop();
  if ([...document.scripts].some((s) => s.src.endsWith(name)) || sessionStorage.getItem('obs.app') === name) return;
  sessionStorage.setItem('obs.app', name);
  window.location.reload();
}

/**
 * The pages for OBS (local only, docs/ao-vivo-obs.md). `#/obs/cena` is one source over everything, controlled by the app
 * (obsScene.js). `#/obs` is one address added once for each place, drawn by the source's own size (livePlan.shapeOf).
 * Both only read: the last match saved in Ao vivo and the scene, asked every second (the answer is a version until
 * something changes; more often while the phone is read: a purchase is drawn as it happens, a draft is covered as it opens). If the app goes down the last picture stays.
 */
export default function Obs() {
  return <Standing><Page /></Standing>;
}

/** Nobody looks at this page to load it again: one that fails to draw something tries again by itself, a little later. */
class Standing extends Component {
  state = { failed: false };

  static getDerivedStateFromError() { return { failed: true }; }

  componentDidCatch() { this.timer = setTimeout(() => this.setState({ failed: false }), 2000); }

  componentWillUnmount() { clearTimeout(this.timer); }

  render() { return this.state.failed ? null : this.props.children; }
}

/** Seconds without a word from the app before the analysis goes on by itself. */
const ALONE = 45;

/** What the user has open in the analysis and where their mouse is, as the app tells it; with the app closed, the parts pass by themselves. */
function useFollowed(on, real) {
  const feed = useRef(null);
  feed.current ??= pointerFeed();
  const [at, setAt] = useState({ parte: 'build', alvo: null });
  const heard = useRef(0);
  const [clip, setClip] = useState(null);
  useStageMoves(on, (m) => {
    heard.current = Date.now();
    if ('replay' in m) setClip(m.replay);
    if ('parte' in m || 'alvo' in m) setAt((s) => ({ parte: m.parte ?? s.parte, alvo: 'alvo' in m ? m.alvo : 'parte' in m ? null : s.alvo }));
    feed.current.tell(m);
  });
  useEffect(() => {
    if (!on) return undefined;
    heard.current = Date.now();
    const timer = setInterval(() => {
      if (clip || Date.now() - heard.current < ALONE * 1000) return;
      heard.current = Date.now() - (ALONE - 20) * 1000;
      setAt((s) => ({ parte: nextPart(s.parte, real), alvo: null }));
    }, 1000);
    return () => clearInterval(timer);
  }, [on, real, clip]);
  useEffect(() => { if (!on) setClip(null); }, [on]);
  return { part: at.parte, pick: at.alvo, feed: feed.current, smooth: true, clip, onClipEnd: () => setClip(null) };
}

function Page() {
  setLanguage(loadSettings());
  const whole = window.location.hash.startsWith('#/obs/cena');
  const [items, setItems] = useState(null);
  const [data, setData] = useState(null);
  const [box, setBox] = useState(() => [window.innerWidth, window.innerHeight]);
  const [, tick] = useState(0);
  const version = useRef(null);

  useEffect(() => (whole ? warmSounds(['toque', 'compra', ...KINDS]) : undefined), [whole]);
  useEffect(() => {
    document.documentElement.classList.add('obs');
    const size = () => setBox([window.innerWidth, window.innerHeight]);
    window.addEventListener('resize', size);
    return () => { window.removeEventListener('resize', size); document.documentElement.classList.remove('obs'); };
  }, []);
  useEffect(() => {
    let live = true;
    let timer = null;
    const load = async () => {
      try {
        const [it, runes] = await Promise.all([api.get('/api/items'), api.get('/api/runes')]);
        if (!live) return;
        setRuneCatalog(runes);
        setItems(it);
      } catch {
        if (live) timer = setTimeout(load, 3000);   // OBS opened before the app
      }
    };
    load();
    return () => { live = false; clearTimeout(timer); };
  }, []);
  useEffect(() => {
    let live = true;
    let timer = null;
    let quick = false;
    let drawn = 0;
    const ask = async () => {
      try {
        const d = await api.get(`/api/draft/obs${version.current ? `?desde=${encodeURIComponent(version.current)}` : ''}`);
        if (live) renew(d.app);
        quick = !!d.leitor?.ligado;
        if (live && d.versao !== version.current) {
          version.current = d.versao;
          setData(d);
        }
      } catch { /* the app is down: the last picture stays */ }
      if (live) {
        if (Date.now() - drawn >= 1000) { drawn = Date.now(); tick((x) => x + 1); }   // the clock: a way may open by the minute
        timer = setTimeout(ask, quick ? 350 : 1000);
      }
    };
    ask();
    return () => { live = false; clearTimeout(timer); };
  }, []);

  const byId = useMemo(() => new Map((items ?? []).map((i) => [i.id, i])), [items]);
  const scene = useMemo(() => readScene(data?.cena), [data?.cena]);
  const stage = useFollowed(whole && !!data?.analise && onAir(scene, data.jogo && stageOf(data.jogo), data.leitor) === 'analise', data?.analise?.real);
  if (!items) return null;
  const [w, h] = box;
  if (whole) {
    if (!data || scene.oculta) return null;
    // the scene keeps its proportion whatever the source's size is: nothing ever stretches
    const k = Math.min(w / scene.tela[0], h / scene.tela[1]);
    return (
      <div style={{ position: 'fixed', left: (w - scene.tela[0] * k) / 2, top: (h - scene.tela[1] * k) / 2, transform: `scale(${k})`, transformOrigin: '0 0' }}>
        <SceneView scene={scene} game={data.jogo} likely={data.provaveis} byId={byId} elos={data.elos} mine={data.minhas} reader={data.leitor} facts={data.fichas} analysis={data.analise} report={data.relatorio} stage={stage} sound />
      </div>
    );
  }
  if (data?.jogo?.plan?.hidden) return null;
  const shape = shapeOf(w, h);
  const m = matchOf(data?.jogo, data?.provaveis, byId);
  // only the square covers something (the map): it stays closed while there is nothing to say
  if (!m) return shape === 'quadro' ? <div className="ob ob-quadro ob-wait" style={{ '--u': `${Math.min(w, h) / 100}px` }}><p>{t('plan.obs.waiting')}</p></div> : null;
  const props = { w, h, ...m };
  if (shape === 'quadro') return <Square {...props} />;
  return shape === 'tela' ? <Whole {...props} /> : <Strip {...props} standing={shape === 'coluna'} />;
}
