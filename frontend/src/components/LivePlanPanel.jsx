import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { mmss } from '../format.js';
import { t } from '../i18n.js';
import { wayText } from '../guideWords.js';
import { editList, isCond, isMoment, isSale, kindOf, moveStep, newStep, insertAt, placeOf, removeStep, slotsOf, updateNode } from '../guideTree.js';
import { enemyOf, teamKey } from '../liveGame.js';
import {
  addIf, dragItem, dropWay, factsOf, keepPlan, likelyNodes, loadoutNow, looseToWay, meIn, mergeLoose, planAgainst, planNodes, putItem, readPlan, reduceBy, sameNodes, swapItem, watchedItems, wayNow, waysOf,
  wayToLoose, withLoadout,
} from '../livePlan.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import ItemIcon from './ItemIcon.jsx';
import RuneEditor from './RuneEditor.jsx';
import SpellEditor from './SpellEditor.jsx';
import { ConditionPicker, ItemPicker, Loadout, MomentFields, Row, SubjectList } from './guide/GuideMenus.jsx';
import ShopWindow from './ShopWindow.jsx';
import Icon from './guide/GuideIcons.jsx';
import LooseBuilds from './guide/LooseBuilds.jsx';
import { Remembered } from './PlanVariations.jsx';
import { isVariation, PLAN_GUIDE, planGuide } from '../planVariations.js';
import { draftOf } from '../useAnswers.js';
import { SlotItem, slotText, useShown } from './guide/Slots.jsx';
import { dropPlace } from '../dragSteps.js';
import Fold from './Fold.jsx';
import '../pages/guides.css';
import './livePlan.css';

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
  /** A finished item is bought once; a component as many times as the plan says. */
  const once = (id) => kindOf(byId.get(id)) !== 'componente';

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
    let answers = {};
    try {
      answers = await api.post('/api/guides/respostas', { guide: { unitCode: g.unitCode, nodes: g.nodes },
        draft: draftOf(game, me, game[teamKey(ally)], game[teamKey(foe)]) });
    } catch { /* the guide whole: its forks wait for a click */ }
    set({ nodes: planNodes(reduceBy(g.nodes, answers ?? {})), auto: false, choice: {}, from: `guide:${g.name}` });
  };

  const keep = async () => {
    try {
      // read again: a variation may have been written in the analysis since (kept apart from the match's proposals)
      const mine = planGuide(await api.get(`/api/guides?unit=${encodeURIComponent(code)}`));
      const kept = nodes.length ? keepPlan(mine?.nodes, opponent, withLoadout(nodes, read, load)) : mine?.nodes ?? [];
      // what was shown is what is kept: a proposal removed here leaves the guide too
      const hipoteses = plan.hipoteses ? [...mergeLoose([], loose), ...(mine?.hipoteses ?? []).filter(isVariation)] : mine?.hipoteses ?? [];
      const saved = mine ? await api.put(`/api/guides/${mine.id}`, { ...mine, nodes: kept, hipoteses })
        : await api.post('/api/guides', { unitCode: code, name: PLAN_GUIDE, nodes: kept, hipoteses, publico: false });
      setGuides((l) => (l.some((g) => g.id === saved.id) ? l.map((g) => (g.id === saved.id ? saved : g)) : [...l, saved]));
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
  // the loose proposals of the guide show until the match has its own
  const loose = (plan.hipoteses ?? planGuide(guides)?.hipoteses ?? []).filter((x) => !isVariation(x));
  const nHyp = (JSON.stringify(nodes).match(/"hipotese"/g) ?? []).length + 1;
  /** A purchase dropped at a place of the plan: from the plan itself it moves, from a loose proposal it is copied. */
  const dropAt = (addr, index) => (held) => {
    if (held.itemId == null) return;
    edit(held.tree === 'plano' ? dragItem(nodes, held.id, addr, index, once(held.itemId)) : putItem(nodes, addr, index, held.itemId, once(held.itemId)));
    setMenu(null);
  };
  const momentText = (n) => (n.atMinute != null ? t('plan.moment.at', { m: mmss(n.atMinute) }) : t('plan.moment.after', { m: mmss(n.afterMinutes ?? 0) }));
  const extraText = (n) => (isSale(n) ? t('plan.sells', { name: itemName(n.sells) }) : momentText(n));
  /** A reason the draft already answers ("contra Tanque") takes its way at once, as the user's click would; the plan reads by itself only what the match tells as it goes. */
  const answer = async (next, fork, way) => {
    try {
      const r = await api.post('/api/guides/respostas', { guide: { unitCode: code, nodes: next }, draft: draftOf(game, me, game[teamKey(ally)], game[teamKey(foe)]) });
      if (r?.[way] === true) onQuiet((g) => ({ ...g, plan: { ...g.plan, choice: { ...g.plan?.choice, [fork]: way } } }));
    } catch { /* it waits for the click */ }
  };
  const from = plan.from ?? 'real';
  const fromValue = from === 'own' || from.startsWith('guide:') ? 'own' : from;
  const watched = watchedItems(nodes);
  const foeItems = me.opponent ? [...new Set([...watched, ...(me.opponent.card?.items ?? []).filter((x) => !x.bought).map((x) => x.itemId)])]
    .filter((id) => !(me.opponent.player.items ?? []).includes(id)).slice(0, 5) : [];

  const openMenu = (m) => setMenu(menu && JSON.stringify(menu) === JSON.stringify(m) ? null : m);
  const sameAddr = (a, b) => (a?.id ?? null) === (b?.id ?? null) && (a?.side ?? null) === (b?.side ?? null);
  const menuFor = (list, addr, before) => {
    if (!menu || !sameAddr(menu.addr, addr)) return null;
    const n = menu.id ? list.find((x) => x.id === menu.id) : null;
    const idsOf = (l) => l.filter((x) => !isCond(x) && x.itemId != null).map((x) => x.itemId);
    /** The whole shop on a place of this way, with what is bought around it. */
    const shop = (index, { now = null, ...on }) => (
      <ShopWindow {...{ items, byId, now }} {...on} before={[...before, ...idsOf(list.slice(0, index))]} after={idsOf(list.slice(now == null ? index : index + 1))}
        unitCode={code} page={load.page} spells={load.spells} onClose={() => setMenu(null)} />
    );
    const done = (next) => { edit(next); setMenu(null); };
    if (menu.kind === 'step' && n) {
      const at = list.indexOf(n);
      return (
        <Popover title={`${slotText(slotsOf([...before, ...idsOf(list.slice(0, at + 1))], byId).at(-1))} · ${itemName(n.itemId)}`} onClose={() => setMenu(null)}>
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
      return shop(list.indexOf(n), { now: n.itemId, onAdd: (id) => done(swapItem(nodes, n.id, id, once(id))) });
    }
    if (menu.kind === 'add') {
      const last = list[menu.index - 1];
      return shop(menu.index, {
        onAdd: (id) => { edit(putItem(nodes, addr, menu.index, id, once(id))); setMenu({ ...menu, index: menu.index + 1 }); },
        onUndo: last && !isCond(last) && last.itemId != null ? () => { edit(removeStep(nodes, last.id)); setMenu({ ...menu, index: menu.index - 1 }); } : null,
      });
    }
    if (menu.kind === 'more') {
      const there = [...new Set([...before, ...idsOf(list.slice(0, menu.index))])];
      return (
        <Popover title={t('plan.more')} onClose={() => setMenu(null)}>
          {menu.sell ? there.map((id) => <Row key={id} icon={<ItemIcon id={id} size={26} />} label={itemName(id)} onClick={() => done(insertAt(nodes, addr, menu.index, newStep(undefined, 'venda', { sells: id, sellWhen: 'afford' })))} />) : (
            <>
              <Row icon={<Icon name="sell" />} label={t('g.addSell')} help={t(there.length ? 'g.addSellHelp' : 'plan.sellNone')} onClick={() => there.length && setMenu({ ...menu, sell: true })} />
              <Row icon={<Icon name="clock" />} label={t('g.addMoment')} help={t('g.addMomentHelp')} onClick={() => done(insertAt(nodes, addr, menu.index, newStep(undefined, 'momento', { atMinute: 10 })))} />
            </>
          )}
        </Popover>
      );
    }
    if (menu.kind === 'extra' && n) {
      return (
        <Popover title={extraText(n)} onClose={() => setMenu(null)}>
          {isMoment(n) && <MomentFields step={n} onChange={(patch) => edit(updateNode(nodes, n.id, (x) => ({ ...x, ...patch })))} />}
          <Row danger icon="✕" label={t('plan.step.remove')} onClick={() => done(removeStep(nodes, n.id))} />
        </Popover>
      );
    }
    if (menu.kind === 'if') {
      return <Popover title={t('plan.if')} onClose={() => setMenu(null)}><CondPicker items={items} unitCode={code} onPick={(c) => { const r = addIf(nodes, addr, menu.index, c); done(r.nodes); answer(r.nodes, r.fork, r.id); }} /></Popover>;
    }
    if (menu.kind === 'cond') {
      return <Popover title={t('plan.way.edit')} onClose={() => setMenu(null)}><CondPicker items={items} unitCode={code} onPick={(c) => done(updateNode(nodes, menu.cond, (x) => ({ ...x, cond: { op: '>=', ...c } })))} /></Popover>;
    }
    return null;
  };

  /** One list of the plan: its steps in a row, a fork as rows of ways. */
  const branch = (list, addr, on, before = []) => {
    const purchases = list.filter((n) => !isCond(n) && n.itemId != null);
    const fork = list.find(isCond);
    const ids = [...before, ...purchases.map((n) => n.itemId)];
    const slots = slotsOf(ids, byId).slice(before.length);
    const forkAt = purchases.length ? list.indexOf(purchases.at(-1)) + 1 : list.length;
    return (
      <div className={`lp-list${on ? '' : ' off'}`}>
        <div className="lp-steps" {...dropPlace(dropAt(addr, forkAt), null)}>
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
            if (isSale(n) || isMoment(n)) return <button key={n.id} type="button" className="lp-extra" title={extraText(n)} onClick={() => openMenu({ kind: 'extra', id: n.id, addr })}><Icon name={isSale(n) ? 'sell' : 'clock'} size={14} />{isSale(n) ? <ItemIcon id={n.sells} size={22} /> : momentText(n)}</button>;
            if (n.itemId == null) return null;
            const x = pathIds.has(n.id) ? read.items.find((k) => k.id === n.id) : null;
            const state = x?.bought ? ' bought' : x && read.next?.id === n.id ? ' next' : '';
            return (
              <SlotItem key={n.id} tree="plano" step={n} slot={slots[purchases.indexOf(n)]} name={itemName(n.itemId)} state={state} open={menu?.id === n.id}
                onOpen={() => openMenu({ kind: 'step', id: n.id, addr })} onDrop={(held, after) => dropAt(addr, list.indexOf(n) + (after ? 1 : 0))(held)} />
            );
          })}
          {!fork && <button type="button" className="lp-add" title={t('plan.add')} aria-label={t('plan.add')} onClick={() => openMenu({ kind: 'add', addr, index: list.length })} {...dropPlace(dropAt(addr, list.length), null)}>+</button>}
          {!fork && <button type="button" className="lp-if" title={t('plan.moreHelp')} onClick={() => openMenu({ kind: 'more', addr, index: list.length })}>{t('plan.more')}</button>}
          {!fork && <button type="button" className="lp-if" title={t('plan.ifHelp')} onClick={() => openMenu({ kind: 'if', addr, index: forkAt })}>{t('plan.if')}</button>}
          {!fork && <button type="button" className="lp-if" title={t('plan.hypHelp')} onClick={() => newHyp(addr, forkAt)}>{t('plan.hyp')}</button>}
        </div>
        {menuFor(list, addr, before)}
        {fork && forkRows(fork, on, addr, list.indexOf(fork), ids)}
      </div>
    );
  };
  /** A way with no reason, at once: it starts as a copy of the default, and only a click chooses it. */
  const newHyp = (addr, index) => { edit(addIf(nodes, addr, index, { type: 'hipotese', value: t('loose.name', { n: nHyp }) }).nodes); setMenu(null); };
  const forkRows = (fork, on, addr, index, before) => {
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
                {w.cond && <button type="button" className="lp-mini" title={t('plan.way.loose')} aria-label={t('plan.way.loose')} onClick={() => set({ nodes: dropWay(nodes, w.id), auto: false, from: 'own', hipoteses: [...loose, wayToLoose(w, text(w.cond))] })}>⤓</button>}
                {w.cond && <button type="button" className="lp-mini" title={t('plan.way.remove')} aria-label={t('plan.way.remove')} onClick={() => edit(dropWay(nodes, w.id))}>✕</button>}
              </div>
              {branch(w.steps, w.addr, active, before)}
            </div>
          );
        })}
        <span className="lp-more">
          <button type="button" className="lp-if" title={t('plan.ifHelp')} onClick={() => openMenu({ kind: 'if', addr, index })}>{t('plan.if')}</button>
          <button type="button" className="lp-if" title={t('plan.hypHelp')} onClick={() => newHyp(addr, index)}>{t('plan.hyp')}</button>
        </span>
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
        <button type="button" onClick={keep} disabled={!code || !(nodes.length || loose.length)} title={opponent ? t('plan.keepHelp', { name: opponent }) : t('plan.keepHelpNone')}>{t('plan.keep')}</button>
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

      <Remembered {...{ guides, game, me, nodes, byId }} onWay={(x) => edit(looseToWay(nodes, x).nodes)} onPlan={(next) => set({ nodes: next, choice: {}, auto: false, from: 'own' })} />
      <div className="lp-tree">{branch(nodes, null, true)}</div>
      <LooseBuilds list={loose} items={items} byId={byId} unitCode={code} onChange={(hipoteses) => set({ hipoteses })}
        onToWay={(x) => set({ nodes: looseToWay(nodes, x).nodes, auto: false, from: 'own', hipoteses: loose.filter((y) => y.id !== x.id) })} />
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
  const ref = useShown();
  return (
    <div ref={ref} className="gdoc lp-menu" role="dialog" aria-label={title}>
      <div className="lp-menu-head"><strong>{title}</strong><button type="button" onClick={onClose} aria-label={t('plan.close')}>✕</button></div>
      {children}
    </div>
  );
}

/** What opens a way: how the match goes, an enemy's item, the minute or the user's own words. */
function CondPicker({ items, unitCode, onPick }) {
  const [subject, setSubject] = useState(null);   // the guide's own reasons: null | 'all' | one of them
  const [item, setItem] = useState(false);
  const [hyp, setHyp] = useState('');
  const [minute, setMinute] = useState(10);
  const [own, setOwn] = useState('');
  if (item) return <ItemPicker items={items} onPick={(i) => onPick({ type: 'item_adversario', itemId: i.id })} />;
  if (subject) {
    return (
      <>
        <button type="button" className="gm-link" onClick={() => setSubject(subject === 'all' ? null : 'all')}><Icon name="back" /> {t('g.back')}</button>
        {subject === 'all' ? <SubjectList onPick={setSubject} /> : <ConditionPicker subject={subject} cond={null} items={items} unitCode={unitCode} onChange={onPick} />}
      </>
    );
  }
  return (
    <>
      <Row icon="↑" label={t('plan.cond.ahead')} onClick={() => onPick({ type: 'ouro', value: 'frente' })} />
      <Row icon="↓" label={t('plan.cond.behind')} onClick={() => onPick({ type: 'ouro', value: 'atras' })} />
      <Row icon={<Icon name="search" />} label={t('plan.cond.item')} onClick={() => setItem(true)} />
      <Row icon={<Icon name="fork" />} label={t('plan.cond.guide')} help={t('plan.cond.guideHelp')} onClick={() => setSubject('all')} />
      <form className="gm-inline lp-cond" onSubmit={(e) => { e.preventDefault(); onPick({ type: 'minuto', op: '>=', number: Number(minute) || 0 }); }}>
        <label>{t('plan.cond.minute')} <input type="number" min="1" max="40" value={minute} onChange={(e) => setMinute(e.target.value)} /></label>
        <button type="submit">{t('plan.cond.use')}</button>
      </form>
      <form className="gm-inline lp-cond" onSubmit={(e) => { e.preventDefault(); if (own.trim()) onPick({ type: 'situacao', value: own.trim() }); }}>
        <input value={own} maxLength={60} placeholder={t('plan.cond.ownPh')} aria-label={t('plan.cond.own')} onChange={(e) => setOwn(e.target.value)} />
        <button type="submit" disabled={!own.trim()}>{t('plan.cond.use')}</button>
      </form>
      <p className="gm-none">{t('plan.cond.ownHelp')}</p>
      <form className="gm-inline lp-cond" onSubmit={(e) => { e.preventDefault(); onPick({ type: 'hipotese', value: hyp.trim() }); }}>
        <input value={hyp} maxLength={60} placeholder={t('plan.cond.hypPh')} aria-label={t('g.w.hypothesis')} onChange={(e) => setHyp(e.target.value)} />
        <button type="submit">{t('g.w.hypothesis')}</button>
      </form>
    </>
  );
}

/** The separate sources of OBS: one address for every size. (The one scene is components/obs/SceneEditor.jsx.) */
export function ObsBox({ hidden, onToggle }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(obsLink());
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch { /* no clipboard: the address is on the screen */ }
  };
  return (
    <Fold title={t('plan.obs.apart')}>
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
