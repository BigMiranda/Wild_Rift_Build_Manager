import { n0 } from '../../format.js';
import { t } from '../../i18n.js';
import { wayText } from '../../guideWords.js';
import { isCond } from '../../guideTree.js';
import { buysOf, treeSize, waysOf } from '../../livePlan.js';
import { findSpell, pageSlots, runeIcon, spellIcon } from '../../runes.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';
import { ObjectiveRow } from './Objectives.jsx';
import '../../pages/obs.css';

/** What the OBS pages draw, each piece by its own box (w x h, px): the separate sources and the one scene share them. */

export const label = (cond, name) => (cond ? wayText(cond, name) : t('plan.default'));

/** The five runes (the keystone bigger) and the two spells. */
export function Setup({ load, size, names = false }) {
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

/** The runes and spells of a player as they were told or read (the loading screen), popping in over the portrait; nothing before that. */
export function Loadout({ player, size }) {
  const page = player?.runes?.keystone ? player.runes : null;
  if (!page) return null;
  return <span key={page.keystone} className="ob-carga"><Setup load={{ page, spells: player.spells }} size={size} /></span>;
}

/** What an item gathered, over its foot as the game draws it; a + after it = at least that. */
export const Gathered = ({ stack, size }) => (stack ? <b key={stack.valor} className="ob-acumulo" style={{ fontSize: size * 0.4 }}>{n0(stack.valor)}{stack.certo ? '' : '+'}</b> : null);
export const tile = (state, id, size, key, stack) => <span key={key ?? id} className={`ob-item ${state}${stack ? ' acumula' : ''}`}><ItemIcon eager id={id} size={Math.round(size)} /><Gathered stack={stack} size={size} /></span>;
/** The build's line, after the items that gather something and are not in the plan. */
const lineOf = (read, stacks) => [...[...(stacks?.keys() ?? [])].filter((id) => !read.items.some((x) => x.itemId === id)).map((id) => ({ id: `a${id}`, itemId: id, bought: true })), ...read.items];
export const stateOf = (read, x) => (x.bought ? 'bought' : read.next?.id === x.id ? 'next' : 'later');

/** Over the map: only the next purchase and the decision ahead. A tall box (the scene's column) also says who plays whom. */
export function Square({ w, h, me, read, name }) {
  const u = Math.min(w, h) / 100;
  const d = read.decision;
  const ways = d ? d.ways.slice(0, 4) : [];
  const icon = d ? (ways.length > 3 ? 20 : 26) : 46;
  return (
    <div className="ob ob-quadro" style={{ '--u': `${u}px` }}>
      {h / w > 1.35 && <Versus me={me} size={24 * u} />}
      {read.next ? (
        <div className={`ob-q-next${d ? '' : ' alone'}`}>
          {tile('next', read.next.itemId, icon * u)}
          <p><small>{t('plan.next')}</small><strong>{name(read.next.itemId)}</strong></p>
        </div>
      ) : (
        <div className="ob-q-next alone"><ChampionAvatar eager name={me.player.champion} size={Math.round(40 * u)} /><p><strong>{t('plan.done')}</strong></p></div>
      )}
      {d && <Ways decision={d} name={name} size={(ways.length > 3 ? 10 : 12.5) * u} max={4} />}
    </div>
  );
}

/** The ways of the decision ahead, the one on now lit, with what each buys. */
export function Ways({ decision, name, size, max }) {
  const now = decision.ways.find((x) => x.id === decision.way.id);
  const shown = decision.ways.length > max ? [now, ...decision.ways.filter((x) => x !== now)].slice(0, max) : decision.ways;
  return (
    <ul className="ob-q-ways">
      {shown.map((x) => (
        <li key={x.id} className={x === now ? 'on' : ''}>
          <span>{label(x.cond, name)}</span>
          <span className="ob-q-buys">{buysOf(x, 2).map((id, k) => <ItemIcon eager key={`${id}${k}`} id={id} size={Math.round(size)} />)}</span>
        </li>
      ))}
    </ul>
  );
}

/** Who plays whom, and what the opponent already has. */
export function Versus({ me, size }) {
  const foe = me.opponent?.player;
  return (
    <div className="ob-versus" style={{ '--v': `${size}px` }}>
      <ChampionAvatar eager name={me.player.champion} size={Math.round(size)} />
      {foe && <><span className="ob-x">×</span><ChampionAvatar eager name={foe.champion} size={Math.round(size)} /></>}
      {foe?.items?.length > 0 && <span className="ob-foe-items">{foe.items.map((id) => <ItemIcon eager key={id} id={id} size={Math.round(size * 0.46)} />)}</span>}
    </div>
  );
}

/** The scene's bar: the loadout, the build in the middle and, on the other end, the decision and the objectives' clocks, or the opponent before the clock is known. */
export function Bar({ w, h, me, read, load, name, decided, stacks, objectives }) {
  const line = lineOf(read, stacks);
  const d = decided ? null : read.decision;
  const foe = objectives?.length ? null : me.opponent?.player;
  const ends = objectives?.length ? (d ? 6.6 : 0) + objectives.length * 1.75 : d ? 6.6 : foe ? 1.6 + Math.min(6, foe.items?.length ?? 0) * 0.5 : 0;
  const size = Math.min(h * 0.68, w / (7.4 + line.length * 1.16 + ends));
  return (
    <div className="ob ob-barra" style={{ '--u': `${size / 10}px` }}>
      <span className="ob-side"><ChampionAvatar eager name={me.player.champion} size={Math.round(size)} /><Setup load={load} size={size * 0.86} /></span>
      <span className="ob-line">{line.map((x) => tile(stateOf(read, x), x.itemId, size, x.id, stacks?.get(x.itemId)))}</span>
      <span className="ob-side end">
        {d ? <Ways decision={d} name={name} size={size * 0.42} max={2} /> : foe && <Versus me={{ player: foe, opponent: null }} size={size * 0.86} />}
        {!d && foe?.items?.length > 0 && <span className="ob-foe-items">{foe.items.map((id) => <ItemIcon eager key={id} id={id} size={Math.round(size * 0.46)} />)}</span>}
        {objectives?.length > 0 && <ObjectiveRow list={objectives} size={size} />}
      </span>
    </div>
  );
}

/** A wide area under a smaller game: who plays whom and the loadout by name over the build in big pictures, with the decision when nothing else shows it. */
export function Board({ w, h, me, read, load, name, decided, stacks, objectives }) {
  const line = lineOf(read, stacks);
  const d = decided ? null : read.decision;
  const foe = objectives?.length ? null : me.opponent?.player;
  const size = Math.min(h * 0.46, ((d ? w * 0.6 : w) * 0.94) / Math.max(5, line.length * 1.2));
  const top = h * 0.24;
  return (
    <div className="ob ob-quadro-largo" style={{ '--u': `${size / 10}px`, '--h': `${h / 100}px` }}>
      <header>
        <ChampionAvatar eager name={me.player.champion} size={Math.round(top)} />
        <Setup load={load} size={top * 0.92} names={w / h > 3.4} />
        {foe && <span className="ob-side end"><Versus me={{ player: foe, opponent: null }} size={top * 0.92} />{foe.items?.length > 0 && <span className="ob-foe-items">{foe.items.map((id) => <ItemIcon eager key={id} id={id} size={Math.round(top * 0.5)} />)}</span>}</span>}
        {objectives?.length > 0 && <span className="ob-side end"><ObjectiveRow list={objectives} size={top * 0.92} /></span>}
      </header>
      <main>
        <span className="ob-line">{line.map((x) => tile(stateOf(read, x), x.itemId, size, x.id, stacks?.get(x.itemId)))}</span>
        {d && <Ways decision={d} name={name} size={size * 0.34} max={4} />}
      </main>
    </div>
  );
}

/** The long strip (or the same standing up): who I am, runes, spells and the build of the active way. */
export function Strip({ w, h, me, read, load, standing, stacks }) {
  const line = lineOf(read, stacks);
  const side = standing ? w : h;
  const long = standing ? h : w;
  // everything in one line, in portraits: the portrait, the runes and spells with their gaps (6), and the items
  const parts = 7.1 + line.length * 1.14;
  const size = Math.min(side * 0.72, long / parts);
  return (
    <div className={`ob ob-faixa${standing ? ' standing' : ''}`} style={{ '--u': `${size / 10}px` }}>
      <ChampionAvatar eager name={me.player.champion} size={Math.round(size)} />
      <Setup load={load} size={size * 0.86} />
      <span className="ob-line">{line.map((x) => tile(stateOf(read, x), x.itemId, size, x.id, stacks?.get(x.itemId)))}</span>
    </div>
  );
}

/** The whole plan: the trunk and every way of its forks, the one the match is on lit. */
export function Whole({ w, h, me, nodes, read, load, name, stacks }) {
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
        parts.push(tile(active && items.has(n.id) ? stateOf(read, items.get(n.id)) : 'off', n.itemId, size, n.id, active && items.get(n.id)?.bought ? stacks?.get(n.itemId) : null));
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
