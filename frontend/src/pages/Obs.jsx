import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { setLanguage, loadSettings, t } from '../i18n.js';
import { wayText } from '../guideWords.js';
import { isCond } from '../guideTree.js';
import { buysOf, factsOf, likelyNodes, loadoutNow, meIn, readPlan, shapeOf, treeSize, waysOf } from '../livePlan.js';
import { findSpell, pageSlots, runeIcon, setRuneCatalog, spellIcon } from '../runes.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import ItemIcon from '../components/ItemIcon.jsx';
import './obs.css';

/**
 * The page for OBS (`#/obs`, local only, docs/ao-vivo-obs.md): one address added once for each place, and each source is
 * drawn by its own size (livePlan.shapeOf). It only reads: the last match saved in Ao vivo, asked every second (the
 * answer is a version until something changes). If the app goes down the last picture stays.
 */
export default function Obs() {
  setLanguage(loadSettings());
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
        if (live && d.versao !== version.current) {
          version.current = d.versao;
          setData(d.jogo ? d : null);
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
  if (!items) return null;
  const game = data?.jogo;
  const plan = game?.plan;
  if (plan?.hidden) return null;
  const [w, h] = box;
  const shape = shapeOf(w, h);
  const me = game ? meIn(game, data.provaveis) : null;
  // only the square covers something (the map): it stays closed while there is nothing to say
  if (!me) return shape === 'quadro' ? <div className="ob ob-quadro ob-wait" style={{ '--u': `${Math.min(w, h) / 100}px` }}><p>{t('plan.obs.waiting')}</p></div> : null;
  const nodes = plan.nodes?.length ? plan.nodes : likelyNodes(me);
  const read = readPlan(nodes, factsOf(game, data.provaveis, byId), plan.choice);
  const props = { w, h, me, nodes, read, load: loadoutNow(me, read), name: (id) => byId.get(id)?.name ?? '' };
  if (shape === 'quadro') return <Square {...props} />;
  return shape === 'tela' ? <Whole {...props} /> : <Strip {...props} standing={shape === 'coluna'} />;
}

const label = (cond, name) => (cond ? wayText(cond, name) : t('plan.default'));

/** The five runes (the keystone bigger) and the two spells. */
function Setup({ load, size, names = false }) {
  const slots = pageSlots(load.page).filter((x) => x.rune);
  return (
    <span className="ob-setup">
      {slots.map(({ key, rune }) => {
        const px = Math.round(key === 'keystone' ? size : size * 0.72);
        return <span key={key} className={`ob-rune ${key}`}><img src={runeIcon(rune)} alt={rune.name} width={px} height={px} />{names && <b>{rune.name}</b>}</span>;
      })}
      {(load.spells ?? []).map(findSpell).filter(Boolean).map((s) => (
        <span key={s.name} className="ob-spell"><img src={spellIcon(s)} alt={s.name} width={Math.round(size * 0.8)} height={Math.round(size * 0.8)} />{names && <b>{s.name}</b>}</span>
      ))}
    </span>
  );
}

const tile = (state, id, size, key) => <span key={key ?? id} className={`ob-item ${state}`}><ItemIcon eager id={id} size={Math.round(size)} /></span>;
const stateOf = (read, x) => (x.bought ? 'bought' : read.next?.id === x.id ? 'next' : 'later');

/** Over the map: only the next purchase and the decision ahead. */
function Square({ w, h, me, read, name }) {
  const u = Math.min(w, h) / 100;
  const d = read.decision;
  const ways = d ? d.ways.slice(0, 4) : [];
  const icon = d ? (ways.length > 3 ? 20 : 26) : 46;
  return (
    <div className="ob ob-quadro" style={{ '--u': `${u}px` }}>
      {read.next ? (
        <div className={`ob-q-next${d ? '' : ' alone'}`}>
          {tile('next', read.next.itemId, icon * u)}
          <p><small>{t('plan.next')}</small><strong>{name(read.next.itemId)}</strong></p>
        </div>
      ) : (
        <div className="ob-q-next alone"><ChampionAvatar eager name={me.player.champion} size={Math.round(40 * u)} /><p><strong>{t('plan.done')}</strong></p></div>
      )}
      {d && (
        <ul className="ob-q-ways">
          {ways.map((x) => (
            <li key={x.id} className={x.id === d.way.id ? 'on' : ''}>
              <span>{label(x.cond, name)}</span>
              <span className="ob-q-buys">{buysOf(x, 2).map((id, k) => <ItemIcon eager key={`${id}${k}`} id={id} size={Math.round((ways.length > 3 ? 10 : 12.5) * u)} />)}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** The long strip (or the same standing up): who I am, runes, spells and the build of the active way. */
function Strip({ w, h, me, read, load, standing }) {
  const side = standing ? w : h;
  const long = standing ? h : w;
  // everything in one line, in portraits: the portrait, the runes and spells with their gaps (6), and the items
  const parts = 7.1 + read.items.length * 1.14;
  const size = Math.min(side * 0.72, long / parts);
  return (
    <div className={`ob ob-faixa${standing ? ' standing' : ''}`} style={{ '--u': `${size / 10}px` }}>
      <ChampionAvatar eager name={me.player.champion} size={Math.round(size)} />
      <Setup load={load} size={size * 0.86} />
      <span className="ob-line">{read.items.map((x) => tile(stateOf(read, x), x.itemId, size, x.id))}</span>
    </div>
  );
}

/** The whole plan: the trunk and every way of its forks, the one the match is on lit. */
function Whole({ w, h, me, nodes, read, load, name }) {
  const { cols, rows } = treeSize(nodes);
  const head = h * 0.2;
  const size = Math.min((w * 0.94) / (Math.max(3, cols) * 1.42 + 0.4), (h * 0.96 - head) / (rows * 1.62 + 0.5), h * 0.17);
  const on = new Set(read.seq.map((x) => x.step?.id ?? x.fork.id));
  const items = new Map(read.items.map((x) => [x.id, x]));
  const flow = (list, active) => {
    const parts = [];
    for (const n of list) {
      if (isCond(n)) {
        const taken = active && on.has(n.id) ? read.seq.find((x) => x.fork?.id === n.id)?.way.id : null;
        parts.push(
          <div key={n.id} className="ob-ways">
            {waysOf(n).map((x) => (
              <div key={x.id} className={`ob-way${taken === x.id ? ' on' : ''}`}>
                <span className="ob-way-name">{label(x.cond, name)}</span>
                {flow(x.steps, taken === x.id)}
              </div>
            ))}
          </div>,
        );
      } else if (n.itemId != null) {
        parts.push(tile(active && items.has(n.id) ? stateOf(read, items.get(n.id)) : 'off', n.itemId, size, n.id));
      }
    }
    return <div className="ob-flow">{parts}</div>;
  };
  return (
    <div className="ob ob-tela" style={{ '--u': `${size / 10}px`, '--h': `${h / 100}px` }}>
      <header>
        <ChampionAvatar eager name={me.player.champion} size={Math.round(h * 0.11)} />
        {me.opponent && <><span className="ob-x">×</span><ChampionAvatar eager name={me.opponent.player.champion} size={Math.round(h * 0.085)} /></>}
        <span className="ob-foe-items">{(me.opponent?.player.items ?? []).map((id) => <ItemIcon eager key={id} id={id} size={Math.round(h * 0.05)} />)}</span>
        <Setup load={load} size={h * 0.075} names={w / h > 1.6} />
      </header>
      <main>{flow(nodes, true)}</main>
    </div>
  );
}
