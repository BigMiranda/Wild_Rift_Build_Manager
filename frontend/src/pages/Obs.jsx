import { Component, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { setLanguage, loadSettings, t } from '../i18n.js';
import { shapeOf } from '../livePlan.js';
import { readScene } from '../obsScene.js';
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
 * something changes). If the app goes down the last picture stays.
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

function Page() {
  setLanguage(loadSettings());
  const whole = window.location.hash.startsWith('#/obs/cena');
  const [items, setItems] = useState(null);
  const [data, setData] = useState(null);
  const [box, setBox] = useState(() => [window.innerWidth, window.innerHeight]);
  const [, tick] = useState(0);
  const version = useRef(null);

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
    const ask = async () => {
      try {
        const d = await api.get(`/api/draft/obs${version.current ? `?desde=${encodeURIComponent(version.current)}` : ''}`);
        if (live) renew(d.app);
        if (live && d.versao !== version.current) {
          version.current = d.versao;
          setData(d);
        }
      } catch { /* the app is down: the last picture stays */ }
      if (live) {
        tick((x) => x + 1);   // the clock: a way may open by the minute
        timer = setTimeout(ask, 1000);
      }
    };
    ask();
    return () => { live = false; clearTimeout(timer); };
  }, []);

  const byId = useMemo(() => new Map((items ?? []).map((i) => [i.id, i])), [items]);
  const scene = useMemo(() => readScene(data?.cena), [data?.cena]);
  if (!items) return null;
  const [w, h] = box;
  if (whole) {
    if (!data || scene.oculta) return null;
    // the scene keeps its proportion whatever the source's size is: nothing ever stretches
    const k = Math.min(w / scene.tela[0], h / scene.tela[1]);
    return (
      <div style={{ position: 'fixed', left: (w - scene.tela[0] * k) / 2, top: (h - scene.tela[1] * k) / 2, transform: `scale(${k})`, transformOrigin: '0 0' }}>
        <SceneView scene={scene} game={data.jogo} likely={data.provaveis} byId={byId} elos={data.elos} mine={data.minhas} reader={data.leitor} facts={data.fichas} sound />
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
