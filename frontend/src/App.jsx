import { Suspense, lazy, useCallback, useEffect, useRef, useState } from 'react';
import { api } from './api.js';
import { loadSettings, saveSettings, setLanguage, t } from './i18n.js';
import { ROUTES, SUPERS, clearBack, makeHash, navigate, useRoute } from './router.js';
import BackBar from './components/BackBar.jsx';
import { BuildProvider, useBuild } from './buildContext.jsx';
import { DrawerProvider, useDrawer } from './components/Drawer.jsx';
import { ItemReaderContext } from './components/BuildDock.jsx';
import BuildHeader, { ItemReaderLive } from './components/BuildHeader.jsx';
import PlaceIcon from './components/PlaceIcon.jsx';
import TaskBell from './components/TaskBell.jsx';
import TrainingBadge from './components/TrainingBadge.jsx';
import Champions from './pages/Champions.jsx';
import Champion from './pages/Champion.jsx';
import Lab, { LabBar } from './pages/Lab.jsx';
import { CAIXA, PUBLIC } from './publicMode.js';
import { lastMatch } from './lastMatch.js';
import { unzoom } from './zoom.js';
import { decodeBuild } from './shareLink.js';
import { loadBrainDefaults } from './brainDefaults.js';
import { MOUSE } from './siteHammer.js';

// What is not part of choosing a build loads when it is opened.
// the bench and the planner's sections bring the charts: only once a build is worked on
const part = (load, name) => lazy(() => load().then((m) => ({ default: m[name] })));
const bench = () => import('./pages/Bench.jsx');
const planner = () => import('./pages/Planner.jsx');
const Purchases = part(bench, 'Purchases');
const Numbers = part(bench, 'Numbers');
const Kit = part(bench, 'Kit');
const Compare = part(bench, 'Compare');
const BuildLabSection = part(planner, 'BuildLabSection');
const BuildMessage = part(planner, 'BuildMessage');
const PrepEditors = part(planner, 'PrepEditors');
const SiteHammer = lazy(() => import('./components/SiteHammer.jsx'));
const Builds = lazy(() => import('./pages/Builds.jsx'));
const Guides = lazy(() => import('./pages/Guides.jsx'));
const Arena = lazy(() => import('./pages/Arena.jsx'));
const RealMatches = lazy(() => import('./pages/RealMatches.jsx'));
const RealMatch = lazy(() => import('./pages/RealMatch.jsx'));
const RealMatchReports = lazy(() => import('./pages/RealMatchReports.jsx'));
const LiveGame = lazy(() => import('./pages/LiveGame.jsx'));
const Match = lazy(() => import('./pages/Match.jsx'));
const Calculator = lazy(() => import('./pages/Calculator.jsx'));
const Discovery = lazy(() => import('./pages/Discovery.jsx'));
const Atlas = lazy(() => import('./pages/Atlas.jsx'));
const RealCases = lazy(() => import('./pages/RealCases.jsx'));
const StylesProfiles = lazy(() => import('./pages/StylesProfiles.jsx'));
const WinProbability = lazy(() => import('./pages/WinProbability.jsx'));
const Ranking = lazy(() => import('./pages/Ranking.jsx'));
const Effectiveness = lazy(() => import('./pages/Effectiveness.jsx'));
const Campaigns = lazy(() => import('./pages/Campaigns.jsx'));
const Tracks = lazy(() => import('./pages/Tracks.jsx'));
const Learned = lazy(() => import('./pages/Learned.jsx'));
const Admin = lazy(() => import('./pages/Admin.jsx'));
const KitsReview = lazy(() => import('./pages/KitsReview.jsx'));
const Patches = lazy(() => import('./pages/Patches.jsx'));
const Inbox = lazy(() => import('./pages/Inbox.jsx'));
const Community = lazy(() => import('./pages/Community.jsx'));
const About = lazy(() => import('./pages/About.jsx'));
const SiteAbout = lazy(() => import('./pages/SiteAbout.jsx'));

loadBrainDefaults();

/** Interface scale (Rodada 8, parte 6): normal | grande | live, remembered in the browser. */
const SCALES = ['normal', 'grande', 'live'];

export default function App() {
  const [meta, setMeta] = useState(null);
  const [items, setItems] = useState([]);
  const [error, setError] = useState(null);
  const [settings, setSettings] = useState(loadSettings);

  // Module-level language used by t()/statLabel(); set before rendering children.
  setLanguage(settings);

  const changeSettings = (patch) => {
    const next = { ...settings, ...patch };
    saveSettings(next);
    setSettings(next);
  };

  useEffect(() => {
    document.documentElement.lang = settings.lang === 'en' ? 'en' : 'pt-BR';
  }, [settings.lang]);
  useEffect(() => {
    document.documentElement.dataset.scale = settings.scale ?? 'normal';
  }, [settings.scale]);

  // Reference data is reloaded after admin edits so the planner always calculates with the stored values.
  const reload = useCallback(async () => {
    try {
      const [m, it] = await Promise.all([api.get('/api/meta'), api.get('/api/items')]);
      setMeta(m);
      setItems(it);
      setError(null);
    } catch (e) {
      setError(e.message);
    }
  }, []);

  useEffect(() => {
    reload();
  }, [reload]);

  // Other screens may open a tab by its old name (the planner's "Abrir na Arena", the match's fights).
  useEffect(() => {
    const open = (e) => navigate(e.detail);
    window.addEventListener('ornn-open-tab', open);
    return () => window.removeEventListener('ornn-open-tab', open);
  }, []);

  // The matchup tab is gone (round 4): drop the setup it kept in the browser.
  useEffect(() => {
    try {
      Object.keys(localStorage).filter((k) => k.startsWith('ornn-planner-combat')).forEach((k) => localStorage.removeItem(k));
    } catch {
      /* storage unavailable */
    }
  }, []);

  const settingsBox = (
    <div className="settings">
      <label>
        {t('settings.lang')}
        <select value={settings.lang} onChange={(e) => changeSettings({ lang: e.target.value })}>
          <option value="pt">Português</option>
          <option value="en">English</option>
        </select>
      </label>
      <label>
        {t('settings.abbr')}
        <select value={settings.abbr} onChange={(e) => changeSettings({ abbr: e.target.value })}>
          <option value="pt">DdA · PdH · RM</option>
          <option value="en">AD · AP · MR</option>
        </select>
      </label>
      <label title={t('settings.scaleHelp')}>
        {t('settings.scale')}
        <select value={settings.scale ?? 'normal'} onChange={(e) => changeSettings({ scale: e.target.value })}>
          {SCALES.map((s) => <option key={s} value={s}>{t(`settings.scale.${s}`)}</option>)}
        </select>
      </label>
      <label title={t('settings.mouseHelp')}>
        {t('settings.mouse')}
        <select value={settings.mouse} onChange={(e) => changeSettings({ mouse: e.target.value })}>
          {MOUSE.map((m) => <option key={m} value={m}>{t(`settings.mouse.${m}`)}</option>)}
        </select>
      </label>
    </div>
  );

  if (!meta) {
    return (
      <>
        <header className="app-header"><span className="app-brand"><PlaceIcon name="marca" size={22} /><h1>{t(CAIXA ? 'app.site' : 'app.name')}</h1></span>{settingsBox}</header>
        <div className="main">
          {error ? <div className="notice error">{t('error.backend', { msg: error })}</div> : <p className="muted">{t('compare.calculating')}</p>}
          {error && <button onClick={reload}>{t('app.retry')}</button>}
        </div>
      </>
    );
  }
  return (
    <BuildProvider meta={meta} items={items}>
      <DrawerProvider>
        <Shell meta={meta} items={items} reload={reload} error={error} settingsBox={settingsBox} />
        {settings.mouse !== 'nao' && <Suspense fallback={null}><SiteHammer sound={settings.mouse === 'som'} /></Suspense>}
      </DrawerProvider>
    </BuildProvider>
  );
}

/** The screen of each route; routes with the same `pane` share one mounted instance. */
function paneOf(sup, sub) {
  if (!PUBLIC && sup === 'laboratorio' && sub === 'efeitos') return 'arena/luta';
  return `${sup}/${sub}`;
}

/** The screens a place shows on its second line (the champion's page and a match open from their lists). */
const shownSubs = (sup) => (sup === 'campeoes' || sup === 'arena' || sup === 'laboratorio' ? [] : ROUTES[sup]);

/** The current screen's tab, in sight when the line is longer than the phone. */
const intoSight = (el) => {
  const line = el?.parentElement;
  if (line && line.scrollWidth > line.clientWidth) line.scrollLeft = el.offsetLeft - (line.clientWidth - el.offsetWidth) / 2;
};

/** The place's mark and name: in the site the laboratory is only "more". */
const placeKey = (sup) => (CAIXA && sup === 'laboratorio' ? 'mais' : sup);

function Shell({ meta, items, reload, error, settingsBox }) {
  const route = useRoute();
  const b = useBuild();
  const drawer = useDrawer();
  // Any item name of the reports opens its reading in the drawer (it was the old fixed bar's reader).
  const readItem = useCallback((id) => {
    if (id != null) drawer.open({ title: b.itemsById.get(id)?.name ?? '', render: () => <ItemReaderLive id={id} /> });
  }, [drawer.open, b.itemsById]);
  const active = paneOf(route.sup, route.sub);
  // Every screen visited stays mounted (hidden): results, drafts and running jobs survive a change of tab.
  const [visited, setVisited] = useState(() => new Set([active]));
  useEffect(() => {
    setVisited((v) => (v.has(active) ? v : new Set([...v, active])));
  }, [active]);
  useRouteSync(route);
  useEffect(() => {
    const at = route.sup === 'campeoes' && route.id ? meta.units?.find((u) => u.code === route.id)?.name : null;
    document.title = `${at ?? t(`super.${placeKey(route.sup)}`)} · ${t(CAIXA ? 'app.site' : 'app.name')}`;
  }, [route.sup, route.id, meta]);
  // The sticky top's height and the window's, as style measures (unzoomed), for panels that stick below the top. A
  // callback ref: the top is mounted again when the app reloads its data, and the observer must follow the new one.
  const topWatch = useRef(null);
  const top = useCallback((el) => {
    topWatch.current?.();
    topWatch.current = null;
    if (!el) return;
    const root = document.documentElement.style;
    const measure = () => {
      root.setProperty('--top-h', `${unzoom(el.getBoundingClientRect().height)}px`);
      root.setProperty('--view-h', `${unzoom(window.innerHeight)}px`);
    };
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(el);
    window.addEventListener('resize', measure);
    topWatch.current = () => { ro.disconnect(); window.removeEventListener('resize', measure); };
  }, []);

  const loading = <div className="main"><p className="muted" role="status">{t('app.loading')}</p></div>;
  const pane = (key, render) => (visited.has(key) ? (
    <div key={key} className="pane" hidden={key !== active}><Suspense fallback={loading}>{render()}</Suspense></div>
  ) : null);
  const ready = !!b.draft;
  const main = (children, cls = '') => <div className={`main ${cls}`}><BuildMessage />{ready ? children : null}</div>;
  // an address's `ver` is for the screen it opens, not for the hidden ones
  const ver = (key) => (key === active ? route.params.ver : undefined);
  const subs = shownSubs(route.sup);
  const inLab = route.sup === 'laboratorio' && route.sub !== 'inicio';
  const about = () => (
    <>
      <div className="main settings-page" style={{ paddingBottom: 0 }}>
        <section className="panel"><h3>{t('settings.title')}</h3><p className="muted small">{t('settings.help')}</p>{settingsBox}</section>
        {PUBLIC && !CAIXA && <section className="panel"><h3>{t('pub.aboutTitle')}</h3><p className="small">{t('pub.about')}</p></section>}
      </div>
      {CAIXA ? <SiteAbout /> : <About base={meta?.base} />}
    </>
  );

  return (
    <ItemReaderContext.Provider value={readItem}>
      <div className="app-top" ref={top}>
        <header className="app-header">
          <a className="app-brand" href={makeHash(`/${SUPERS[0]}`)}><PlaceIcon name="marca" size={22} /><h1>{t(CAIXA ? 'app.site' : 'app.name')}</h1></a>
          <nav className="places" aria-label={t('nav.places')}>
            {SUPERS.map((key) => (
              <a key={key} href={makeHash(subPath(key, lastSub(key)))} aria-current={route.sup === key ? 'page' : undefined} onClick={clearBack}>
                <PlaceIcon name={placeKey(key)} size={20} /><span>{t(`super.${placeKey(key)}`)}</span>
              </a>
            ))}
          </nav>
          <span className="app-tools">
            <TrainingBadge />
            <TaskBell />
            <SettingsMenu>{settingsBox}</SettingsMenu>
          </span>
        </header>
        <nav className="sub-tabs" aria-label={t(`super.${placeKey(route.sup)}`)}>
          {subs.map((sub) => (
            <a key={sub} href={makeHash(subPath(route.sup, sub))} aria-current={route.sub === sub ? 'page' : undefined}
              ref={route.sub === sub ? intoSight : undefined}>{t(`sub.${route.sup}.${sub}`)}</a>
          ))}
          {inLab && <LabBar sub={route.sub} />}
          <BackBar hash={makeHash(route.path, route.params)} />
        </nav>
        {route.sup === 'build' && route.sub !== 'minhas' && <BuildHeader />}
      </div>
      {error && <div className="main"><div className="notice error">{t('error.backend', { msg: error })}</div></div>}

      {pane('campeoes/lista', () => <Champions />)}
      {pane('campeoes/campeao', () => <ChampionPane route={route} readItem={readItem} />)}

      {pane('build/compras', () => main(<Purchases ver={ver('build/compras')} />))}
      {pane('build/numeros', () => main(<Numbers ver={ver('build/numeros')} />))}
      {pane('build/kit', () => main(<Kit ver={ver('build/kit')} />))}
      {pane('build/comparar', () => main(<Compare ver={ver('build/comparar')} params={route.params} />))}
      {pane('build/guias', () => main(<Guides />))}
      {pane('build/minhas', () => main(<Builds />))}

      {pane('arena/luta', () => (
        <>
          {route.sub === 'efeitos' && ready && <div className="main lab-build"><BuildLabSection /></div>}
          <Arena forcedTab={route.sub === 'efeitos' ? 'lab' : 'scenario'} />
        </>
      ))}

      {pane('partidas/lista', () => <RealMatches />)}
      {pane('partidas/partida', () => <RealMatch id={route.sup === 'partidas' ? route.id : undefined} />)}
      {pane('partidas/relatorios', () => <RealMatchReports ver={ver('partidas/relatorios')} />)}
      {pane('partidas/draft', () => <LiveGame />)}

      {pane('laboratorio/inicio', () => <Lab />)}
      {pane('laboratorio/draft', () => <LiveGame />)}
      {pane('laboratorio/partida', () => <Match />)}
      {pane('laboratorio/calculadora', () => <Calculator />)}
      {pane('laboratorio/descoberta', () => <Discovery />)}
      {pane('laboratorio/atlas', () => <Atlas />)}
      {pane('laboratorio/efeitos', () => main(<BuildLabSection />))}
      {pane('laboratorio/casos-reais', () => main(<RealCases />))}
      {pane('laboratorio/estilos', () => main(<StylesProfiles />))}
      {pane('laboratorio/vitoria', () => main(<WinProbability />))}
      {pane('laboratorio/ranking', () => <Ranking items={items} />)}
      {pane('laboratorio/efetividade', () => <Effectiveness items={items} />)}
      {pane('laboratorio/campanhas', () => <Campaigns items={items} />)}
      {pane('laboratorio/trilhos', () => <Tracks items={items} />)}
      {pane('laboratorio/aprendizado', () => <Learned />)}
      {pane('laboratorio/catalogo', () => <Admin meta={meta} items={items} onChanged={reload} />)}
      {pane('laboratorio/fichas', () => <KitsReview />)}
      {pane('laboratorio/patches', () => <Patches onReadItem={readItem} />)}
      {pane('laboratorio/recebidos', () => <Inbox items={items} />)}
      {pane('laboratorio/comunidade', () => main(<Community />))}
      {pane('laboratorio/sobre', about)}
      {b.prepEditor && <Suspense fallback={null}><PrepEditors /></Suspense>}
    </ItemReaderContext.Provider>
  );
}

/** The champion's page keeps the champion while another place is open. */
function ChampionPane({ route, readItem }) {
  const code = useRef(route.id);
  if (route.sup === 'campeoes' && route.id) code.current = route.id;
  return code.current ? <Champion code={code.current} onReadItem={readItem} /> : null;
}

/** Language, abbreviations and size, one touch away on any screen. */
function SettingsMenu({ children }) {
  const [open, setOpen] = useState(false);
  const box = useRef(null);
  useEffect(() => {
    if (!open) return undefined;
    const out = (e) => { if (e.key === 'Escape' || (e.type === 'pointerdown' && !box.current?.contains(e.target))) setOpen(false); };
    window.addEventListener('pointerdown', out);
    window.addEventListener('keydown', out);
    return () => { window.removeEventListener('pointerdown', out); window.removeEventListener('keydown', out); };
  }, [open]);
  return (
    <span className="set-menu" ref={box}>
      <button type="button" className="icon" aria-expanded={open} aria-label={t('nav.settings')} title={t('nav.settings')} onClick={() => setOpen(!open)}>Aa</button>
      {open && <div className="set-pop">{children}</div>}
    </span>
  );
}

/** A screen's address: a match and a champion go back to the one last opened. */
function subPath(sup, sub) {
  if (sup === 'partidas' && sub === 'partida' && lastMatch()) return `/partidas/${lastMatch()}`;
  if (sup === 'campeoes') return '/campeoes/lista';
  return `/${sup}/${sub}`;
}

const LAST_SUB = 'ornn-planner-last-sub';
/** The sub tab last open in a super tab (a super tab opens where it was left). */
function lastSub(sup) {
  try {
    const m = JSON.parse(localStorage.getItem(LAST_SUB) ?? '{}');
    return ROUTES[sup].includes(m[sup]) ? m[sup] : ROUTES[sup][0];
  } catch {
    return ROUTES[sup][0];
  }
}

/**
 * The URL and the open build follow each other: `?build=12&min=15` opens that build at that minute (asking first when
 * the draft has unsaved changes), and opening a build or picking a minute writes them back (replacing the entry).
 */
function useRouteSync(route) {
  const { draft, builds, folders, openBuild, openDraft, selectedMinute, setSelectedMinute, setMessage } = useBuild();
  const applied = useRef(false);
  // a build carried in the link (`?b=`, Rodada 11) opens as an unsaved draft, then leaves the address
  const linkCode = route.params.b;
  useEffect(() => {
    if (!linkCode || !draft) return;
    (async () => {
      try {
        const b = await decodeBuild(linkCode);
        const folderId = (folders.find((f) => !f.readOnly) ?? folders[0])?.id;
        if (openDraft({ ...b, folderId })) setMessage(t('pub.linkOpened', { name: b.name ?? '' }));
      } catch (e) {
        setMessage(e.message);
      }
      const { b: _, ...rest } = route.params;
      navigate(route.path, rest, { replace: true });
    })();
  }, [linkCode, !!draft]);
  // only the bench and the Arena follow the open build: the other places have no build in their address
  const follows = route.sup === 'build' || route.sup === 'arena';
  const wantBuild = follows && route.params.build != null && route.params.build !== '' ? Number(route.params.build) : null;
  const wantMin = follows && route.params.min != null && route.params.min !== '' ? Number(route.params.min) : null;

  useEffect(() => {
    try {
      const m = JSON.parse(localStorage.getItem(LAST_SUB) ?? '{}');
      m[route.sup] = route.sub;
      localStorage.setItem(LAST_SUB, JSON.stringify(m));
    } catch {
      /* session only */
    }
  }, [route.sup, route.sub]);

  // URL → state
  useEffect(() => {
    if (!draft || builds.length === 0) return;
    (async () => {
      if (wantBuild != null && wantBuild !== draft.id && builds.some((x) => x.id === wantBuild)) {
        // declined (unsaved draft kept): the URL goes back to the open build
        if (!(await openBuild(wantBuild, { minute: wantMin }))) {
          navigate(route.path, { ...route.params, build: draft.id ?? undefined }, { replace: true });
        }
      } else if (wantMin != null && Number.isFinite(wantMin) && Math.abs((selectedMinute ?? -1) - wantMin) > 0.005) {
        setSelectedMinute(wantMin);
      }
      applied.current = true;
    })();
    // the URL's params only: the state's side is the effect below
  }, [wantBuild, wantMin, !!draft, builds.length]);

  // state → URL
  useEffect(() => {
    if (!applied.current || !draft || !follows) return;
    const params = { ...route.params, build: draft.id ?? undefined, min: selectedMinute != null ? Math.round(selectedMinute * 100) / 100 : undefined };
    if (String(params.build ?? '') !== String(route.params.build ?? '') || String(params.min ?? '') !== String(route.params.min ?? '')) {
      navigate(route.path, params, { replace: true });
    }
  }, [draft?.id, selectedMinute, route.path]);
}
