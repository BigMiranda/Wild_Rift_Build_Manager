import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { wayText } from '../guideWords.js';
import { editList, isCond, moveStep, placeOf, removeStep, updateNode } from '../guideTree.js';
import { enemyOf, teamKey } from '../liveGame.js';
import {
  addIf, dropWay, factsOf, keepPlan, likelyNodes, loadoutNow, meIn, planAgainst, planNodes, putItem, readPlan, reduceBy, sameNodes, swapItem, watchedItems, wayNow, waysOf, withLoadout,
} from '../livePlan.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import ItemIcon from './ItemIcon.jsx';
import RuneEditor from './RuneEditor.jsx';
import SpellEditor from './SpellEditor.jsx';
import { ItemPicker, Loadout, Row } from './guide/GuideMenus.jsx';
import Icon from './guide/GuideIcons.jsx';
import Fold from './Fold.jsx';
import '../pages/guides.css';
import './livePlan.css';

/** The guide the plans are kept in, one way per opponent (its name is stored: the same in both languages). */
const PLAN_GUIDE = 'Meus planos';
const obsLink = () => `${window.location.origin}${window.location.pathname}#/obs`;

/**
 * The user's plan for the match being followed (docs/ao-vivo-obs.md): who they are, the next purchase, the decision ahead
 * and the small tree of ways, edited in place. It is kept in the match (`game.plan`, livePlan.js), what the OBS page reads.
 * `onQuiet` changes the match without an undo step (the plan still following the draft by itself).
 */
export default function LivePlanPanel({ game, likely, items, profiles, onChange, onQuiet, onBuy, onOpenPlayer }) {
  const byId = useMemo(() => new Map(items.map((i) => [i.id, i])), [items]);
  const ally = game.allySide ?? 'azul';
  const foe = enemyOf(ally);
  const plan = game.plan ?? null;
  const me = meIn(game, likely);
  const code = profiles.find((p) => p.name === me?.player.champion)?.code;
  const [guides, setGuides] = useState([]);
  const [menu, setMenu] = useState(null);
  const [msg, setMsg] = useState(null);
  const itemName = (id) => byId.get(id)?.name ?? `item ${id}`;

  useEffect(() => {
    setGuides([]);
    if (!code) return undefined;
    let live = true;
    api.get(`/api/guides?unit=${encodeURIComponent(code)}`).then((g) => live && setGuides(g)).catch(() => {});
    return () => { live = false; };
  }, [code]);

  const opponent = me?.opponent?.player.champion ?? null;
  const kept = useMemo(() => {
    for (const g of guides) {
      const w = g.origem === 'ia' ? null : planAgainst(g.nodes, opponent);
      if (w) return w.steps;
    }
    return null;
  }, [guides, opponent]);

  const set = (patch) => onChange({ ...game, plan: { ...plan, ...patch } });
  /** Every edit makes the plan the user's: it stops following the draft. */
  const edit = (nodes) => { set({ nodes, auto: false, from: 'own' }); };
  /** The runes and spells of the plan are the match's own: the player's card says the same. */
  const editLoadout = (nodes, told) => {
    const key = teamKey(ally);
    onChange({ ...game, [key]: { ...game[key], players: game[key].players.map((p, i) => (i === me.index ? { ...p, ...told } : p)) },
      plan: { ...plan, nodes, auto: false, from: 'own' } });
  };

  // until the user touches it, the plan follows the draft: their plan for this opponent, else what real players buy
  const auto = me && plan?.auto ? (kept ? planNodes(kept) : likelyNodes(me)) : null;
  useEffect(() => {
    if (auto?.length && !sameNodes(auto, plan.nodes)) onQuiet((g) => ({ ...g, plan: { ...g.plan, nodes: auto, from: kept ? 'mine' : 'real', choice: {} } }));
  }); // the comparison is what stops it

  const startFrom = async (v) => {
    setMenu(null);
    if (v === 'real' || v === 'mine') {
      set({ auto: true, choice: {}, from: v });
      return;
    }
    const g = guides.find((x) => `g${x.id}` === v);
    if (!g) return;
    const names = (side, not) => game[teamKey(side)].players.filter((p, i) => p.champion && i !== not).map((p) => p.champion);
    let answers = {};
    try {
      answers = await api.post('/api/guides/respostas', { guide: { unitCode: g.unitCode, nodes: g.nodes },
        draft: { campeao: me.player.champion, inimigos: names(foe), adversario: opponent, aliados: names(ally, me.index), rota: me.lane } });
    } catch { /* the guide whole: its forks wait for a click */ }
    set({ nodes: planNodes(reduceBy(g.nodes, answers ?? {})), auto: false, choice: {}, from: `guide:${g.name}` });
  };

  const keep = async () => {
    try {
      const mine = guides.find((g) => g.origem !== 'ia' && g.name === PLAN_GUIDE);
      const kept = keepPlan(mine?.nodes, opponent, withLoadout(nodes, read, load));
      const saved = mine ? await api.put(`/api/guides/${mine.id}`, { ...mine, nodes: kept })
        : await api.post('/api/guides', { unitCode: code, name: PLAN_GUIDE, nodes: kept, publico: false });
      setGuides((l) => (mine ? l.map((g) => (g.id === saved.id ? saved : g)) : [...l, saved]));
      setMsg(t('plan.kept', { name: PLAN_GUIDE }));
    } catch (e) {
      setMsg(e.message);
    }
  };

  const picks = game[teamKey(ally)].players.map((p, i) => ({ p, i })).filter(({ p }) => p.champion);
  if (!picks.length) return null;
  const who = (
    <div className="lp-who" role="group" aria-label={t('plan.who')}>
      {!me && <strong>{t('plan.who')}</strong>}
      {picks.map(({ p, i }) => (
        <button key={i} type="button" className={plan?.me === i ? 'on' : ''} aria-pressed={plan?.me === i} title={p.champion}
          onClick={() => plan?.me !== i && onChange({ ...game, plan: { me: i, nodes: [], choice: {}, auto: true, hidden: plan?.hidden } })}>
          <ChampionAvatar name={p.champion} size={30} />
        </button>
      ))}
    </div>
  );
  if (!me) return <section className="panel lp"><h4>{t('plan.title')}</h4><p className="small muted">{t('plan.help')}</p>{who}</section>;

  const nodes = plan.nodes ?? [];
  const facts = factsOf(game, likely, byId);
  const read = readPlan(nodes, facts, plan.choice);
  const load = loadoutNow(me, read);
  const pathIds = new Set(read.seq.map((x) => x.step?.id ?? x.fork.id));
  const pick = (fork, way) => {
    const choice = { ...plan.choice };
    if (choice[fork.id] === way) delete choice[fork.id];
    else choice[fork.id] = way;
    set({ choice });
  };
  const text = (c) => (c ? wayText(c, itemName) : t('plan.default'));
  const from = plan.from ?? 'real';
  const fromValue = from === 'own' || from.startsWith('guide:') ? 'own' : from;
  const watched = watchedItems(nodes);
  const foeItems = me.opponent ? [...new Set([...watched, ...(me.opponent.card?.items ?? []).filter((x) => !x.bought).map((x) => x.itemId)])]
    .filter((id) => !(me.opponent.player.items ?? []).includes(id)).slice(0, 5) : [];

  const openMenu = (m) => setMenu(menu && JSON.stringify(menu) === JSON.stringify(m) ? null : m);
  const sameAddr = (a, b) => (a?.id ?? null) === (b?.id ?? null) && (a?.side ?? null) === (b?.side ?? null);
  const menuFor = (list, addr) => {
    if (!menu || !sameAddr(menu.addr, addr)) return null;
    const n = menu.id ? list.find((x) => x.id === menu.id) : null;
    const done = (next) => { edit(next); setMenu(null); };
    if (menu.kind === 'step' && n) {
      const at = list.indexOf(n);
      return (
        <Popover title={itemName(n.itemId)} onClose={() => setMenu(null)}>
          <Row icon={<Icon name="swap" />} label={t('plan.step.swap')} onClick={() => setMenu({ kind: 'swap', id: n.id, addr })} />
          <Row icon={<Icon name="plus" />} label={t('plan.step.before')} onClick={() => setMenu({ kind: 'add', addr, index: at })} />
          <Row icon={<Icon name="fork" />} label={t('plan.step.if')} help={t('plan.ifHelp')} onClick={() => setMenu({ kind: 'if', addr, index: at })} />
          {at > 0 && !isCond(list[at - 1]) && list[at - 1].itemId != null && <Row icon="←" label={t('plan.step.left')} onClick={() => edit(moveStep(nodes, n.id, -1))} />}
          {at < list.length - 1 && !isCond(list[at + 1]) && <Row icon="→" label={t('plan.step.right')} onClick={() => edit(moveStep(nodes, n.id, 1))} />}
          <Row danger icon="✕" label={t('plan.step.remove')} onClick={() => done(removeStep(nodes, n.id))} />
        </Popover>
      );
    }
    if (menu.kind === 'swap' && n) {
      return <Popover title={t('plan.step.swap')} onClose={() => setMenu(null)}><ItemPicker items={items} onPick={(i) => done(swapItem(nodes, n.id, i.id))} /></Popover>;
    }
    if (menu.kind === 'add') {
      return <Popover title={t('plan.add')} onClose={() => setMenu(null)}><ItemPicker items={items} onPick={(i) => done(putItem(nodes, addr, menu.index, i.id))} /></Popover>;
    }
    if (menu.kind === 'if') {
      return <Popover title={t('plan.if')} onClose={() => setMenu(null)}><CondPicker items={items} onPick={(c) => done(addIf(nodes, addr, menu.index, c).nodes)} /></Popover>;
    }
    if (menu.kind === 'cond') {
      return <Popover title={t('plan.way.edit')} onClose={() => setMenu(null)}><CondPicker items={items} onPick={(c) => done(updateNode(nodes, menu.cond, (x) => ({ ...x, cond: { op: '>=', ...c } })))} /></Popover>;
    }
    return null;
  };

  /** One list of the plan: its steps in a row, a fork as rows of ways. */
  const branch = (list, addr, on) => {
    const purchases = list.filter((n) => !isCond(n) && n.itemId != null);
    const fork = list.find(isCond);
    return (
      <div className={`lp-list${on ? '' : ' off'}`}>
        <div className="lp-steps">
          {list.map((n) => {
            if (isCond(n)) return null;
            if (n.decision === 'runas' || n.decision === 'feiticos') {
              const here = pathIds.has(n.id);   // on the path being played: what the match has, as the OBS page shows it
              const page = n.decision === 'runas' ? (here ? load.page : n.runePage) : null;
              const spells = n.decision === 'feiticos' ? (here ? load.spells : n.spells) : null;
              return (
                <button key={n.id} type="button" className="lp-load" title={page?.keystone ?? (spells ?? []).join(' + ')} onClick={() => openMenu({ kind: n.decision, id: n.id, addr })}>
                  <Loadout page={page} spells={spells} size={28} all />
                </button>
              );
            }
            const x = pathIds.has(n.id) ? read.items.find((k) => k.id === n.id) : null;
            const state = x?.bought ? ' bought' : x && read.next?.id === n.id ? ' next' : '';
            return (
              <button key={n.id} type="button" className={`lp-item${state}`} title={itemName(n.itemId)} aria-label={itemName(n.itemId)}
                onClick={() => openMenu({ kind: 'step', id: n.id, addr })}><ItemIcon id={n.itemId} size={38} /></button>
            );
          })}
          {!fork && <button type="button" className="lp-add" title={t('plan.add')} aria-label={t('plan.add')} onClick={() => openMenu({ kind: 'add', addr, index: list.length })}>+</button>}
          {!fork && <button type="button" className="lp-if" title={t('plan.ifHelp')} onClick={() => openMenu({ kind: 'if', addr, index: purchases.length ? list.indexOf(purchases.at(-1)) + 1 : list.length })}>{t('plan.if')}</button>}
        </div>
        {menuFor(list, addr)}
        {fork && forkRows(fork, on, addr, list.indexOf(fork))}
      </div>
    );
  };
  const forkRows = (fork, on, addr, index) => {
    const { way, why } = wayNow(fork, facts, plan.choice);
    return (
      <div className="lp-ways">
        {waysOf(fork).map((w) => {
          const active = on && way.id === w.id;
          return (
            <div key={w.id} className={`lp-way${active ? ' active' : ''}`}>
              <div className="lp-way-head">
                <button type="button" className="lp-way-name" aria-pressed={way.id === w.id} title={way.id === w.id ? t(`plan.why.${why}`) : undefined} onClick={() => pick(fork, w.id)}>
                  {text(w.cond)}{way.id === w.id && why === 'mao' ? ' ●' : ''}
                </button>
                {w.cond && <button type="button" className="lp-mini" title={t('plan.way.edit')} aria-label={t('plan.way.edit')} onClick={() => openMenu({ kind: 'cond', cond: w.id, addr })}>✎</button>}
                {w.cond && <button type="button" className="lp-mini" title={t('plan.way.remove')} aria-label={t('plan.way.remove')} onClick={() => edit(dropWay(nodes, w.id))}>✕</button>}
              </div>
              {branch(w.steps, w.addr, active)}
            </div>
          );
        })}
        <button type="button" className="lp-if" title={t('plan.ifHelp')} onClick={() => openMenu({ kind: 'if', addr, index })}>{t('plan.if')}</button>
      </div>
    );
  };

  const editing = menu && (menu.kind === 'runas' || menu.kind === 'feiticos') ? { ...menu, step: (placeOf(nodes, menu.id) ? findStep(nodes, menu.id) : null) } : null;
  if (editing?.step?.decision === 'runas') {
    return <RuneEditor page={pathIds.has(menu.id) ? load.page : editing.step.runePage} onClose={() => setMenu(null)}
      onChange={(p) => editLoadout(updateNode(nodes, menu.id, (x) => ({ ...x, runePage: p })), pathIds.has(menu.id) ? { runes: p } : {})} />;
  }
  if (editing?.step) {
    return <SpellEditor spells={pathIds.has(menu.id) ? load.spells : editing.step.spells} onClose={() => setMenu(null)}
      onChange={(s) => editLoadout(updateNode(nodes, menu.id, (x) => ({ ...x, spells: s.filter(Boolean) })), pathIds.has(menu.id) ? { spells: s.filter(Boolean) } : {})} />;
  }
  return (
    <section className="panel lp" aria-label={t('plan.title')}>
      <div className="lp-head">
        <h4>{t('plan.title')} <small className="muted">{opponent ? t('plan.against', { name: opponent }) : t('plan.noOpponent')}</small></h4>
        {who}
        <label className="lp-from">{t('plan.from')}{' '}
          <select value={fromValue} onChange={(e) => startFrom(e.target.value)}>
            {fromValue === 'own' && <option value="own">{from.startsWith('guide:') ? t('plan.from.guide', { name: from.slice(6) }) : t('plan.from.own')}</option>}
            {kept && <option value="mine">{t('plan.from.mine', { name: opponent })}</option>}
            {(!kept || fromValue === 'real') && <option value="real">{t('plan.from.real')}</option>}
            {guides.map((g) => <option key={g.id} value={`g${g.id}`}>{t('plan.from.guide', { name: g.name })}</option>)}
          </select>
        </label>
        <button type="button" onClick={keep} disabled={!code || !nodes.length} title={opponent ? t('plan.keepHelp', { name: opponent }) : t('plan.keepHelpNone')}>{t('plan.keep')}</button>
      </div>
      {msg && <p className="small lp-msg" role="status">{msg}</p>}
      {plan.auto && <p className="small muted lp-msg">{t('plan.auto')}</p>}

      <div className="lp-now">
        {read.next ? (
          <span className="lp-next">
            <ItemIcon id={read.next.itemId} size={46} />
            <span><small className="muted">{t('plan.next')}</small><strong>{itemName(read.next.itemId)}</strong></span>
            <button type="button" className="primary" onClick={() => onBuy(me.side, me.index, read.next.itemId)}>{t('plan.bought')}</button>
          </span>
        ) : <strong>{read.items.length ? t('plan.done') : '—'}</strong>}
        {read.decision && (
          <span className="lp-choices" role="group" aria-label={t('plan.decide')}>
            <small className="muted">{t(read.decision.now ? 'plan.decide' : 'plan.then')}</small>
            {read.decision.ways.map((w) => (
              <button key={w.id} type="button" className={read.decision.way.id === w.id ? 'on' : ''} aria-pressed={read.decision.way.id === w.id}
                title={read.decision.way.id === w.id ? t(`plan.why.${read.decision.why}`) : undefined} onClick={() => pick(read.decision.fork, w.id)}>{text(w.cond)}</button>
            ))}
          </span>
        )}
        {me.opponent && (
          <span className="lp-foe">
            <ChampionAvatar name={opponent} size={26} /><small className="muted">{t('plan.enemyBought', { name: opponent })}</small>
            {foeItems.map((id) => (
              <button key={id} type="button" className={watched.includes(id) ? 'watched' : ''} title={itemName(id)} aria-label={itemName(id)} onClick={() => onBuy(foe, me.opponent.index, id)}><ItemIcon id={id} size={30} /></button>
            ))}
            <button type="button" className="link" onClick={() => onOpenPlayer(foe, me.opponent.index)}>{t('plan.other')}</button>
          </span>
        )}
        <span className="lp-foe">
          <small className="muted">{t('plan.enemies')}</small>
          {game[teamKey(foe)].players.map((p, i) => p.champion && i !== me.opponent?.index && (
            <button key={i} type="button" title={p.champion} aria-label={p.champion} onClick={() => onOpenPlayer(foe, i)}><ChampionAvatar name={p.champion} size={26} /></button>
          ))}
        </span>
      </div>

      <div className="lp-tree">{branch(nodes, null, true)}</div>
      <ObsBox hidden={!!plan.hidden} onToggle={() => set({ hidden: !plan.hidden })} />
    </section>
  );
}

const findStep = (nodes, id) => {
  const p = placeOf(nodes, id);
  let found = null;
  if (p) editList(nodes, p.addr, (l) => { found = l[p.index]; return l; });
  return found;
};

function Popover({ title, onClose, children }) {
  return (
    <div className="gdoc lp-menu" role="dialog" aria-label={title}>
      <div className="lp-menu-head"><strong>{title}</strong><button type="button" onClick={onClose} aria-label={t('plan.close')}>✕</button></div>
      {children}
    </div>
  );
}

/** What opens a way: how the match goes, an enemy's item, the minute or the user's own words. */
function CondPicker({ items, onPick }) {
  const [item, setItem] = useState(false);
  const [minute, setMinute] = useState(10);
  const [own, setOwn] = useState('');
  if (item) return <ItemPicker items={items} onPick={(i) => onPick({ type: 'item_adversario', itemId: i.id })} />;
  return (
    <>
      <Row icon="↑" label={t('plan.cond.ahead')} onClick={() => onPick({ type: 'ouro', value: 'frente' })} />
      <Row icon="↓" label={t('plan.cond.behind')} onClick={() => onPick({ type: 'ouro', value: 'atras' })} />
      <Row icon={<Icon name="search" />} label={t('plan.cond.item')} onClick={() => setItem(true)} />
      <form className="gm-inline lp-cond" onSubmit={(e) => { e.preventDefault(); onPick({ type: 'minuto', op: '>=', number: Number(minute) || 0 }); }}>
        <label>{t('plan.cond.minute')} <input type="number" min="1" max="40" value={minute} onChange={(e) => setMinute(e.target.value)} /></label>
        <button type="submit">{t('plan.cond.use')}</button>
      </form>
      <form className="gm-inline lp-cond" onSubmit={(e) => { e.preventDefault(); if (own.trim()) onPick({ type: 'situacao', value: own.trim() }); }}>
        <input value={own} maxLength={60} placeholder={t('plan.cond.ownPh')} aria-label={t('plan.cond.own')} onChange={(e) => setOwn(e.target.value)} />
        <button type="submit" disabled={!own.trim()}>{t('plan.cond.use')}</button>
      </form>
      <p className="gm-none">{t('plan.cond.ownHelp')}</p>
    </>
  );
}

/** The link for OBS: one address for every size. */
function ObsBox({ hidden, onToggle }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(obsLink());
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch { /* no clipboard: the address is on the screen */ }
  };
  return (
    <Fold title={t('plan.obs')}>
      <div className="row lp-obs">
        <code>{obsLink()}</code>
        <button type="button" onClick={copy}>{t(copied ? 'plan.obs.copied' : 'plan.obs.copy')}</button>
        <a href="#/obs" target="_blank" rel="noreferrer">{t('plan.obs.open')}</a>
        <button type="button" aria-pressed={!hidden} className={hidden ? '' : 'active'} onClick={onToggle}>{t(hidden ? 'plan.obs.off' : 'plan.obs.on')}</button>
      </div>
      <p className="small muted">{t('plan.obs.help')}</p>
      <ul className="small">
        <li>{t('plan.obs.full')}</li><li>{t('plan.obs.square')}</li><li>{t('plan.obs.strip')}</li>
      </ul>
    </Fold>
  );
}
