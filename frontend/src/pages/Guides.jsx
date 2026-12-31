import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { CAIXA, GUIDES_EDIT, PUBLIC } from '../publicMode.js';
import { t } from '../i18n.js';
import { mmss, n1 } from '../format.js';
import { useBuild } from '../buildContext.jsx';
import { loadChampions } from '../championList.js';
import { wayText, momentText } from '../guideWords.js';
import {
  addWay, afterLoadout, branchAt, branchWithBuild, buildOfPath, chainOf, choicesOf, choicesTo, countPaths, findNode, follow, goldOf, insertAt, isCond, listOf, loadoutOn, moveStep, newCondition, newStep,
  moveTo, kindOf, isPurchase, placeOf, removeFork, removeStep, removeWay, slotsOf, stepsOfBuild, stepsTo, subjectOf, updateNode, varyStep, withIds,
} from '../guideTree.js';
import { looseToWay } from '../livePlan.js';
import LooseBuilds from '../components/guide/LooseBuilds.jsx';
import ShopWindow from '../components/ShopWindow.jsx';
import { SlotStrip, slotText } from '../components/guide/Slots.jsx';
import { emptyRunePage } from '../runes.js';
import RuneEditor from '../components/RuneEditor.jsx';
import SpellEditor from '../components/SpellEditor.jsx';
import ItemIcon from '../components/ItemIcon.jsx';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import { useDrawer } from '../components/Drawer.jsx';
import SendInbox from '../components/SendInbox.jsx';
import { buildsCalled, guideData } from '../inbox.js';
import HowToPlayCard from '../components/HowToPlayCard.jsx';
import GuideAssemblyPanel, { ASSEMBLED_KEY } from '../components/GuideAssemblyPanel.jsx';
import GuideMeasurePanel from '../components/GuideMeasurePanel.jsx';
import ApplyToRealMatches from '../components/ApplyToRealMatches.jsx';
import RouteLink from '../components/RouteLink.jsx';
import GuideCanvas from '../components/guide/GuideCanvas.jsx';
import { BlockHelp, WayHelp } from '../components/guide/ConditionHelp.jsx';
import { loadExamples } from '../guideExamples.js';
import Icon from '../components/guide/GuideIcons.jsx';
import MatchReader from '../components/guide/MatchReader.jsx';
import ExitCards, { starsText } from '../components/guide/ExitCards.jsx';
import GroupLibrary from '../components/guide/GroupLibrary.jsx';
import { useGroups } from '../components/guide/GuideMenus.jsx';
import {
  ConditionPicker, Frequency, InsertMenu, ItemPicker, Loadout, MomentFields, NoteField, Row, SubjectList,
} from '../components/guide/GuideMenus.jsx';
import { useGuideDoc } from '../components/guide/useGuideDoc.js';
import { guideFileName, guideFromFile } from '../guideFile.js';
import { saveFile } from '../saveFile.js';
import './guides.css';

const pathsText = (n) => (n === 1 ? t('g.path1') : t('g.paths', { n }));

/**
 * Build › Guias: a champion's guides as documents. The home lists them; an open guide is a page with its title, the tree
 * (components/guide/GuideCanvas) edited in place, and the path followed at the foot. Everything saves by itself.
 */
export default function Guides() {
  const { draft, items, itemsById, builds, openDraft, loadTree } = useBuild();
  const unit = draft?.unitCode;
  const [list, setList] = useState(null);
  const [msg, setMsg] = useState(null);
  const [champion, setChampion] = useState(null);
  const unitNow = useRef(unit);
  unitNow.current = unit;
  const reload = useCallback(() => {
    const u = unitNow.current;
    if (!u) return;
    api.get(`/api/guides?unit=${encodeURIComponent(u)}`).then((l) => { if (unitNow.current === u) setList(l); }).catch((e) => setMsg(e.message));
  }, []);
  const guide = useGuideDoc(reload);
  useGroups();   // Rodada 34: the groups' names, for the tree's words

  useEffect(() => {
    setList(null);
    setMsg(null);
    guide.open(null);
    reload();
    loadChampions().then((l) => setChampion(l.find((c) => c.code === unit)?.nome ?? unit)).catch(() => setChampion(unit));
    // Rodada 22, part 4: a guide assembled in the Discovery or the calculator waits here to be opened
    const raw = localStorage.getItem(ASSEMBLED_KEY);
    if (!raw || !unit) return;
    try {
      const g = JSON.parse(raw);
      if (g.unitCode === unit) {
        localStorage.removeItem(ASSEMBLED_KEY);
        guide.open({ ...g, id: null, nodes: withIds(g.nodes) }, { save: true });
      }
    } catch {
      localStorage.removeItem(ASSEMBLED_KEY);
    }
  }, [unit]); // eslint-disable-line react-hooks/exhaustive-deps

  if (!draft) return null;
  const itemName = (id) => itemsById.get(id)?.name ?? `item ${id}`;
  const suggest = async () => {
    setMsg(null);
    try {
      const g = await api.post('/api/guides/suggest', { unitCode: unit, latest: true });
      guide.open({ ...g, id: null, nodes: withIds(g.nodes) }, { save: true });
    } catch (e) {
      setMsg(e.message);
    }
  };

  return (
    <div className="gdoc">
      {guide.doc
        ? <GuidePage key={guide.doc.ref.key} {...{ guide, champion, unit, draft, items, itemsById, builds, openDraft, loadTree, list, itemName }} />
        : (
          <div className="gd-home">
            <header className="gd-title">
              <ChampionAvatar name={champion} size={44} />
              <div><h2>{t('g.home')}<span> {champion}</span></h2><p>{t('g.homeHelp')}</p></div>
            </header>
            {msg && <p className="gd-error">{msg}</p>}
            {list?.length === 0 && <p className="gm-none">{PUBLIC ? t('pub.noGuides') : t('g.empty')}</p>}
            <ul className="gd-cards">
              {(list ?? []).map((g) => {
                const nodes = withIds(g.nodes);
                const core = follow(nodes, {}).steps.filter((n) => n.itemId != null);
                return (
                  <li key={g.id}>
                    <button type="button" onClick={() => guide.open({ ...g, nodes })}>
                      <b>{g.name || t('g.untitled')}</b>
                      <span className="gd-icons">{core.slice(0, 7).map((n, i) => <ItemIcon key={i} id={n.itemId} size={28} />)}</span>
                      <small>
                        {pathsText(countPaths(nodes))}{g.publico && !CAIXA ? ` · ${t('g.public')}` : ''}
                        {(g.saidas ?? []).length > 0 && ` · ${t('g34.nExits', { n: g.saidas.length })}`}
                        {` · ${t('g34.ai')} ${starsText(g.nota_ia)} · ${t('g34.mine')} ${starsText(g.nota_usuario)}`}
                        {g.origem === 'ia' && ` · ${t('g34.fromAi')}`}
                      </small>
                    </button>
                  </li>
                );
              })}
            </ul>
            {CAIXA && (
              <div className="gd-new">
                <Row icon={<Icon name="plus" />} label={t('g.new')} onClick={() => guide.open({ id: null, unitCode: unit, name: '', nodes: [] })} />
                <ImportGuide unit={unit} champion={champion} onGuide={(g) => guide.open({ ...g, id: null, nodes: withIds(g.nodes) }, { save: true })} onError={setMsg} />
              </div>
            )}
            {!PUBLIC && (
              <>
                <div className="gd-new">
                  <Row icon={<Icon name="plus" />} label={t('g.new')} onClick={() => guide.open({ id: null, unitCode: unit, name: '', nodes: [] })} />
                  <Row icon={<Icon name="fork" />} label={t('g.suggest')} help={t('g.suggestHelp')} onClick={suggest} />
                  <ImportGuide unit={unit} champion={champion} onGuide={(g) => guide.open({ ...g, nodes: withIds(g.nodes) })} onError={setMsg} />
                </div>
                <details className="gd-more">
                  <summary>{t('g34.groups')}</summary>
                  <GroupLibrary />
                </details>
                <details className="gd-more">
                  <summary>{t('g.assemble')}</summary>
                  <p className="gm-none">{t('assemble.discHelp')}</p>
                  <GuideAssemblyPanel label="guias" request={{ build: draft, fonte: 'descoberta' }} itemName={itemName}
                    onUse={(g) => guide.open({ ...g, id: null, nodes: withIds(g.nodes) }, { save: true })} />
                </details>
              </>
            )}
          </div>
        )}
    </div>
  );
}

/** An open guide. */
function GuidePage({ guide, champion, unit, draft: openBuild, items, itemsById, builds, openDraft, loadTree, list, itemName }) {
  const { doc, change, undo, redo, status, error } = guide;
  const { nodes } = doc;
  const drawer = useDrawer();
  // Rodada 39: a path opened as the open build must not lend its runes to the next path: while nothing else changed it,
  // the guide goes on reading the build that was open before
  const lent = useRef(null);
  const same = (a, b) => ['steps', 'runePage', 'spells'].every((k) => JSON.stringify(a?.[k] ?? null) === JSON.stringify(b?.[k] ?? null));
  const draft = lent.current && same(lent.current.made, openBuild) ? lent.current.base : openBuild;
  const [read, setRead] = useState([]);        // the champions of the match being read
  // Rodada 38: the runes or spells editor open over the page: { kind: 'runas' | 'feiticos', id } (a step) or { kind, addr, index } (a new one)
  const [loadout, setLoadout] = useState(null);
  const [choice, setChoice] = useState({});
  const [collapsed, setCollapsed] = useState(() => new Set());
  const [menu, setMenu] = useState(null);      // what the canvas opened: { kind, key, box } and where in it ({ view, subject })
  const [matching, setMatching] = useState(false);
  const [options, setOptions] = useState(false);
  const [sure, setSure] = useState(false);
  const [msg, setMsg] = useState(null);
  const page = useRef(null);
  const title = useRef(null);
  const editable = GUIDES_EDIT;
  const close = useCallback(() => setMenu(null), []);
  const setNodes = (next) => change({ nodes: next });
  const buildName = (id) => builds.find((b) => b.id === id)?.name ?? `build ${id}`;
  const ownBuilds = useMemo(() => builds.filter((b) => b.unitCode === unit), [builds, unit]);

  useEffect(() => { if (editable && !doc.name && !doc.id) title.current?.focus(); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { loadExamples().catch(() => {}); }, []);
  // Ctrl+Z / Ctrl+Y, while the page is the one on screen and no text is being written
  useEffect(() => {
    const onKey = (e) => {
      if (!(e.ctrlKey || e.metaKey) || !page.current?.offsetParent || /^(input|textarea|select)$/i.test(e.target.tagName)) return;
      const k = e.key.toLowerCase();
      const go = k === 'y' || (k === 'z' && e.shiftKey) ? redo : k === 'z' ? undo : null;
      if (go) { e.preventDefault(); setMenu(null); go(); }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [undo, redo]);

  // ---------------------------------------------------------------- the edits
  /** A new way is followed at once and opens the "+" of its empty list. */
  const showWay = (next, forkId, wayId) => {
    setNodes(next);
    setChoice((c) => ({ ...c, ...choicesTo(next, forkId, wayId) }));
    const empty = (findNode(next, wayId)?.then ?? []).length === 0;
    setMenu(empty ? { kind: 'add', key: `add:${wayId}:then:end`, box: { addr: { id: wayId, side: 'then' }, index: 0 } } : null);
  };
  /** A purchase put at the end of a list leaves the menu open on the next one: a build is written item after item. */
  const put = (addr, index, node) => {
    const last = index === (listOf(nodes, addr) ?? []).length;
    setNodes(insertAt(nodes, addr, index, node));
    setMenu(last ? { kind: 'add', key: `add:${addr?.id ?? 'root'}:${addr?.side ?? ''}:end`, box: { addr, index: index + 1 } } : null);
  };
  const updateStep = (id, patch) => setNodes(updateNode(nodes, id, (n) => ({ ...n, ...patch })));

  // ---------------------------------------------------------------- Rodada 39: the open build, and the explanations
  const openSteps = (before = []) => stepsOfBuild(openBuild, { before, kindOf: (id) => kindOf(itemsById.get(id)) });
  const canUseOpen = openBuild.unitCode === unit && (openBuild.steps ?? []).some((x) => x.itemId != null);
  /** The open build's steps put in a list, after what its path already bought. */
  const useOpenAt = (addr, index) => {
    const add = openSteps(stepsTo(nodes, addr, index, choice) ?? []);
    setNodes(add.reduceRight((tree, n) => insertAt(tree, addr, index, n), nodes));
    setMenu(null);
  };
  /** A way explained with the branch it hangs from (its last decision is the way); the ones above open the same way. */
  const helpBranch = (show, branch, steps, name) => show({
    title: name ?? wayText(branch.at(-1).cond, itemName),
    render: () => <WayHelp branch={branch} steps={steps} match={read} itemName={itemName} onOpen={(i) => helpBranch(drawer.push, branch.slice(0, i + 1))} />,
  });
  /** The decisions above the condition the menu is writing (its own fork's other ways do not count). */
  const branchOfMenu = () => {
    if (!menu || menu.kind === 'pre') return [];
    if (menu.kind === 'add') return branchAt(nodes, menu.box.addr);
    if (menu.kind === 'way' && menu.view === 'forkCond') return branchAt(nodes, { id: menu.box.node?.id, side: 'then' });
    const of = menu.kind === 'way' ? branchAt(nodes, { id: menu.box.node?.id, side: 'then' }) : null;
    return of ? of.slice(0, -1) : branchAt(nodes, placeOf(nodes, menu.box.key)?.addr);
  };
  const helpBlock = ({ title: name, type, values }) => {
    const branch = branchOfMenu();
    drawer.open({
      title: name,
      render: () => <BlockHelp type={type} values={values} branch={branch} match={read} itemName={itemName}
        onOpen={(cond, text) => helpBranch(drawer.push, [...branch, { cond, not: [] }], [], text)} />,
    });
  };
  const helpWay = (b) => helpBranch(drawer.open,
    branchAt(nodes, b.node ? { id: b.node.id, side: 'then' } : { id: chainOf(b.fork).at(-1).id, side: 'otherwise' }),
    follow(nodes, { ...choice, ...choicesTo(nodes, b.fork.id, b.way) }).steps);

  /** A step dropped in the tree: its own moves; a loose proposal's item is copied. */
  const moveHere = (held, addr, index) => {
    setMenu(null);
    if (held.tree === 'guia') setNodes(moveTo(nodes, held.id, addr, index));
    else if (held.itemId != null) setNodes(insertAt(nodes, addr, index, newStep(held.itemId, kindOf(itemsById.get(held.itemId)))));
  };
  const idsOf = (steps) => (steps ?? []).filter((x) => x.itemId != null && isPurchase(x)).map((x) => x.itemId);
  /** Where the item being chosen goes in its path: what is bought before it, the place and what comes after in its list. */
  const strip = (addr, index, now = null) => (
    <SlotStrip before={idsOf(stepsTo(nodes, addr, index, choice))} now={now} byId={itemsById}
      after={idsOf(follow((listOf(nodes, addr) ?? []).slice(now == null ? index : index + 1), choice).steps)} />
  );

  /** The whole shop on a place of the tree. */
  const shop = (addr, index, on, now = null) => {
    const steps = stepsTo(nodes, addr, index, choice);
    return (
      <ShopWindow {...{ items, now }} {...on} {...loadoutOn(steps)} byId={itemsById} unitCode={doc.unitCode} before={idsOf(steps)} onClose={() => setMenu(null)}
        after={idsOf(follow((listOf(nodes, addr) ?? []).slice(now == null ? index : index + 1), choice).steps)} />
    );
  };

  // ---------------------------------------------------------------- the menus
  const go = (patch) => setMenu((m) => ({ ...m, ...patch }));
  const back = (patch) => <button type="button" className="gm-link" onClick={() => go(patch)}><Icon name="back" /> {t('g.back')}</button>;
  const menuOf = () => {
    if (!menu) return null;
    const { box, view } = menu;
    if (menu.kind === 'pre') {
      // Rodada 38: before the match is the top of the tree: runes, spells and decisions before the first purchase
      if (view === 'cond') {
        return {
          title: t(`g.subj.${menu.subject}.ask`),
          body: <>{back({ view: null })}<ConditionPicker subject={menu.subject} cond={null} items={items} onHelp={helpBlock} unitCode={doc.unitCode} onChange={(cond) => { const n = newCondition(cond); showWay(insertAt(nodes, null, afterLoadout(nodes), n), n.id, n.id); }} /></>,
        };
      }
      // Rodada 39: a whole path made of the open build, chosen by a condition from the start
      if (view === 'branch') return { title: t('g.branchOpen'), body: <>{back({ view: null })}<p className="gm-none">{t('g.branchOpenWhen', { name: openBuild.name || t('g.untitled') })}</p><SubjectList onPick={(subject) => go({ view: 'branchCond', subject })} /></> };
      if (view === 'branchCond') {
        return {
          title: t(`g.subj.${menu.subject}.ask`),
          body: <>{back({ view: 'branch' })}<ConditionPicker subject={menu.subject} cond={null} items={items} onHelp={helpBlock} unitCode={doc.unitCode} onChange={(cond) => { const out = branchWithBuild(nodes, cond, openSteps()); showWay(out.nodes, out.fork, out.id); }} /></>,
        };
      }
      return {
        title: t('g.start'),
        body: (
          <>
            <p className="gm-none">{t('g.preIntro')}</p>
            {editable && (
              <>
                <Row icon={<Icon name="rune" />} label={t('g.addRunes')} help={draft.runePage?.keystone ? t('g.addRunesHelp', { name: draft.runePage.keystone }) : t('g.addRunesHelpNone')} onClick={() => { setMenu(null); setLoadout({ kind: 'runas', addr: null, index: 0 }); }} />
                <Row icon={<Icon name="spell" />} label={t('g.addSpells')} help={t('g.addSpellsHelp')} onClick={() => { setMenu(null); setLoadout({ kind: 'feiticos', addr: null, index: 0 }); }} />
                {canUseOpen && <Row icon={<Icon name="build" />} label={t('g.branchOpen')} help={t('g.branchOpenHelp', { name: openBuild.name || t('g.untitled') })} onClick={() => go({ view: 'branch' })} />}
                <section><h6>{t('g.preVary')}</h6><SubjectList onPick={(subject) => go({ view: 'cond', subject })} /></section>
              </>
            )}
          </>
        ),
      };
    }
    if (menu.kind === 'add') {
      const index = Math.min(box.index, (listOf(nodes, box.addr) ?? []).length);
      if (view === 'cond') {
        return {
          title: t(`g.subj.${menu.subject}.ask`),
          body: <>{back({ view: null })}<ConditionPicker subject={menu.subject} cond={null} items={items} onHelp={helpBlock} unitCode={doc.unitCode} onChange={(cond) => { const n = newCondition(cond); showWay(insertAt(nodes, box.addr, index, n), n.id, n.id); }} /></>,
        };
      }
      if (view === 'shop') {
        const last = (listOf(nodes, box.addr) ?? [])[index - 1];
        return {
          title: null,
          body: shop(box.addr, index, {
            onAdd: (id) => { setNodes(insertAt(nodes, box.addr, index, newStep(id, kindOf(itemsById.get(id))))); go({ box: { ...box, index: index + 1 } }); },
            onUndo: last?.itemId != null && !isCond(last) ? () => { setNodes(removeStep(nodes, last.id)); go({ box: { ...box, index: index - 1 } }); } : null,
          }),
        };
      }
      const before = stepsTo(nodes, box.addr, index, choice) ?? [];
      const heldThere = [...new Set(before.filter((n) => n.itemId != null).map((n) => n.itemId))];
      if (view === 'sell') {
        return {
          title: t('g.addSell'),
          body: <>{back({ view: null })}{heldThere.map((id) => <Row key={id} icon={<ItemIcon id={id} size={26} />} label={itemName(id)} onClick={() => put(box.addr, index, newStep(undefined, 'venda', { sells: id, sellWhen: 'afford' }))} />)}</>,
        };
      }
      return {
        title: null,
        body: (
          <>{strip(box.addr, index)}
          <InsertMenu key={index} items={items} draft={openBuild} builds={ownBuilds} empty={(listOf(nodes, box.addr) ?? []).length === 0}
            onOpenBuild={canUseOpen ? () => useOpenAt(box.addr, index) : null} onSell={heldThere.length ? () => go({ view: 'sell' }) : null} onShop={() => go({ view: 'shop' })} onSubject={(subject) => go({ view: 'cond', subject })}
            onItem={(it) => put(box.addr, index, newStep(it.id, kindOf(it)))}
            onLoadout={(kind) => { setMenu(null); setLoadout({ kind, addr: box.addr, index }); }}
            onStep={(s) => {
              const n = { ...newStep(undefined, s.decision), ...s };
              setNodes(insertAt(nodes, box.addr, index, n));
              setMenu(s.decision === 'estilo' || s.decision === 'momento' ? { kind: 'step', key: `step:${n.id}`, box: { key: n.id } } : null);
            }} />
          </>
        ),
      };
    }
    if (menu.kind === 'step') {
      const n = findNode(nodes, box.key);
      const at = n && placeOf(nodes, n.id);
      if (!at) return null;
      const size = listOf(nodes, at.addr).length;
      if (view === 'shop') return { title: null, body: shop(at.addr, at.index, { onAdd: (id) => { updateStep(n.id, { itemId: id, decision: kindOf(itemsById.get(id)) }); setMenu(null); } }, n.itemId) };
      if (view === 'swap') return { title: t('g.replace'), body: <>{back({ view: null })}{strip(at.addr, at.index, n.itemId)}<ItemPicker items={items} onShop={() => go({ view: 'shop' })} onPick={(it) => { updateStep(n.id, { itemId: it.id, decision: kindOf(it) }); setMenu(null); }} /></> };
      if (view === 'vary') return { title: t('g.vary'), body: <>{back({ view: null })}<SubjectList onPick={(subject) => go({ view: 'cond', subject })} /></> };
      if (view === 'cond') {
        return {
          title: t(`g.subj.${menu.subject}.ask`),
          body: <>{back({ view: 'vary' })}<ConditionPicker subject={menu.subject} cond={null} items={items} onHelp={helpBlock} unitCode={doc.unitCode} onChange={(cond) => { const out = varyStep(nodes, n.id, cond, menu.rest); showWay(out.nodes, out.id, out.id); }} /></>,
        };
      }
      const tip = n.decision === 'estilo';
      const bought = n.itemId != null;
      return {
        title: tip ? t('g.addTip') : bought ? `${slotText(slotsOf([...idsOf(stepsTo(nodes, at.addr, at.index, choice)), n.itemId], itemsById).at(-1))} · ${itemName(n.itemId)}` : n.decision === 'runas' ? n.runePage?.keystone ?? t('guide.runes')
          : n.decision === 'feiticos' ? (n.spells ?? []).join(' + ') || t('g.spells')
          : n.decision === 'momento' ? t('moment.title') : n.decision === 'venda' ? t('g.sellName', { name: itemName(n.sells) })
          : n.decision === 'ajustes' ? t('g.setup') : n.buildName ?? buildName(n.buildId),
        body: (
          <>
            {n.decision === 'momento' && <MomentFields step={n} onChange={(patch) => updateStep(n.id, patch)} />}
            {n.decision === 'venda' && (
              <section><div className="gm-chips">
                {[['after', 'sell.whenAfter'], ['afford', 'sell.whenAfford']].map(([k, text]) => (
                  <button key={k} type="button" className={`gm-chip${(n.sellWhen ?? 'after') === k ? ' on' : ''}`} aria-pressed={(n.sellWhen ?? 'after') === k} onClick={() => updateStep(n.id, { sellWhen: k })}>{t(text)}</button>
                ))}
              </div></section>
            )}
            {n.decision === 'ajustes' && <p className="gm-none">{t('g.setupHelp', { name: n.setup?.nome || t('g.untitled') })}</p>}
            <NoteField key={n.id} value={n.note} placeholder={t(tip ? 'g.tipPh' : 'g.notePh')} label={t(tip ? 'g.addTip' : 'g.note')} onChange={(note) => change((d) => ({ nodes: updateNode(d.nodes, n.id, (x) => ({ ...x, note: note.trim() ? note : null })) }))} />
            {bought && <Row icon={<Icon name="swap" />} label={t('g.replace')} onClick={() => go({ view: 'swap' })} />}
            {n.decision === 'runas' && <Row icon={<Icon name="rune" />} label={t('g.swapRunes')} onClick={() => { setMenu(null); setLoadout({ kind: 'runas', id: n.id }); }} />}
            {n.decision === 'feiticos' && <Row icon={<Icon name="spell" />} label={t('g.swapSpells')} onClick={() => { setMenu(null); setLoadout({ kind: 'feiticos', id: n.id }); }} />}
            {n.decision !== 'momento' && <Row icon={<Icon name="fork" />} label={t('g.varyStep')} help={t('g.varyStepHelp')} onClick={() => go({ view: 'vary', rest: false })} />}
            {at.index < size - 1 && <Row icon={<Icon name="forkRest" />} label={t('g.varyRest')} help={t('g.varyRestHelp')} onClick={() => go({ view: 'vary', rest: true })} />}
            {at.index > 0 && <Row icon={<Icon name="up" />} label={t('g.up')} onClick={() => setNodes(moveStep(nodes, n.id, -1))} />}
            {at.index < size - 1 && <Row icon={<Icon name="down" />} label={t('g.down')} onClick={() => setNodes(moveStep(nodes, n.id, 1))} />}
            <Row icon={<Icon name="trash" />} label={t('g.remove')} danger onClick={() => { setNodes(removeStep(nodes, n.id)); setMenu(null); }} />
          </>
        ),
      };
    }
    if (menu.kind === 'head') {
      const fork = findNode(nodes, box.key);
      if (!fork) return null;
      const subject = subjectOf(fork.cond);
      if (view === 'cond') {
        return {
          title: t('g.moreWays'),
          body: (
            <>{back({ view: null })}
              <ConditionPicker subject={subject} cond={null} items={items} onHelp={helpBlock} unitCode={doc.unitCode} onChange={(cond) => {
                const out = addWay(nodes, fork.id, cond);
                const at = placeOf(nodes, fork.id);
                const next = menu.withBuild ? updateNode(out.nodes, out.id, (n) => ({ ...n, then: openSteps(stepsTo(nodes, at.addr, at.index, choice) ?? []) })) : out.nodes;
                showWay(next, fork.id, out.id);
              }} />
            </>
          ),
        };
      }
      return {
        title: t(`g.subj.${subject}`),
        body: (
          <>
            <Row icon={<Icon name="plus" />} label={t('g.moreWays')} onClick={() => go({ view: 'cond', withBuild: false })} />
            {canUseOpen && <Row icon={<Icon name="build" />} label={t('g.moreWaysOpen')} help={t('g.useOpenHelp', { name: openBuild.name || t('g.untitled') })} onClick={() => go({ view: 'cond', withBuild: true })} />}
            <Row icon={<Icon name="trash" />} label={t('g.removeFork')} help={t('g.removeForkHelp')} danger onClick={() => { setNodes(removeFork(nodes, fork.id)); setMenu(null); }} />
          </>
        ),
      };
    }
    const n = findNode(nodes, box.node?.id);
    if (!n) return null;
    const subject = subjectOf(n.cond);
    // Rodada 38: a decision right at the start of this case, before any purchase ("depois, variar conforme…")
    if (view === 'fork') return { title: t('g.wayFork'), body: <>{back({ view: null })}<SubjectList onPick={(s) => go({ view: 'forkCond', subject: s })} /></> };
    if (view === 'forkCond') {
      return {
        title: t(`g.subj.${menu.subject}.ask`),
        body: <>{back({ view: 'fork' })}<ConditionPicker subject={menu.subject} cond={null} items={items} onHelp={helpBlock} unitCode={doc.unitCode} onChange={(cond) => { const c = newCondition(cond); showWay(insertAt(nodes, { id: n.id, side: 'then' }, afterLoadout(n.then), c), c.id, c.id); }} /></>,
      };
    }
    return {
      title: wayText(n.cond, itemName),
      body: (
        <>
          <ConditionPicker key={n.id} subject={subject} cond={n.cond} items={items} onHelp={helpBlock} unitCode={doc.unitCode} onChange={(cond) => updateStep(n.id, { cond })} />
          <section><h6>{t('g.note')}</h6>
            <NoteField key={n.id} value={n.note} placeholder={t('g.notePh')} label={t('g.note')} onChange={(note) => change((d) => ({ nodes: updateNode(d.nodes, n.id, (x) => ({ ...x, note: note.trim() ? note : null })) }))} />
          </section>
          <Frequency value={n.frequency} onChange={(frequency) => updateStep(n.id, { frequency })} />
          <Row icon={<Icon name="fork" />} label={t('g.wayFork')} help={t('g.wayForkHelp')} onClick={() => go({ view: 'fork' })} />
          <Row icon={<Icon name="trash" />} label={t('g.removeWay')} danger onClick={() => { setNodes(removeWay(nodes, n.id)); setMenu(null); }} />
        </>
      ),
    };
  };
  const open = menuOf();

  // ---------------------------------------------------------------- the path followed, as a build
  const path = follow(nodes, choice);
  const buys = path.steps.filter((n) => n.itemId != null || n.decision === 'build');
  const gold = goldOf(buys.filter((n) => n.itemId != null).map((n) => n.itemId), itemsById);
  const own = loadoutOn(path.steps);
  const runes = own.page ?? draft.runePage;
  const spells = own.spells ?? draft.spells ?? [];
  // Rodada 34: the exits the path followed arrives at, and a new exit from it (a leaf at the end of the path)
  const exitsOnPath = new Set(path.steps.filter((n) => n.decision === 'saida').map((n) => n.exit));
  const exitName = (id) => (doc.saidas ?? []).find((e) => e.id === id)?.nome || t('g34.unnamed');
  const newFromPath = () => {
    const id = `s${Date.now().toString(36)}`;
    const exit = {
      id, nome: path.when.length ? path.when.map((c) => wayText(c, itemName)).join(' · ') : (doc.name || t('g34.main')),
      itens: [...new Set(buys.filter((n) => n.itemId != null).map((n) => n.itemId))], runePage: runes ?? null,
      feiticos: spells, regras: [], qualidades: {}, origem: 'usuario',
    };
    const leaf = { ...newStep(undefined, 'saida'), exit: id };
    const last = path.steps.at(-1);
    const at = last ? placeOf(nodes, last.id) : null;
    const next = at ? insertAt(nodes, at.addr, at.index + 1, leaf) : insertAt(nodes, null, nodes.length, leaf);
    change((d) => ({ saidas: [...(d.saidas ?? []), exit], nodes: next }));
  };
  const timed = path.steps.filter((n) => n.itemId != null || ['build', 'momento', 'venda'].includes(n.decision));
  const pathName = [doc.name || champion, ...path.when.map((c) => wayText(c, itemName))].join(' · ');
  /** Rodada 39: the path followed as a build: purchases, moments, sales, runes, spells and the adjustments it carries. */
  const pathBuild = async () => {
    const ids = [...new Set(path.steps.filter((n) => n.decision === 'build' && n.buildId != null).map((n) => n.buildId))];
    const called = new Map(await Promise.all(ids.map(async (id) => [id, (await api.get(`/api/builds/${id}`)).steps ?? []])));
    const b = buildOfPath(draft, path.steps, { called, whole: (id) => !itemsById.get(id)?.section || itemsById.get(id).section === 'aprimorado' });
    // an open build with no gold yet: the pace the Discovery plans with
    return { ...b, id: null, name: pathName, unitCode: unit, goldPerMin: Number(b.goldPerMin) || 700, xpPerMin: Number(b.xpPerMin) || 700 };
  };
  const saveBuild = async () => {
    setMsg(null);
    try {
      await api.post('/api/builds', await pathBuild());
      await loadTree();
      setMsg(t(CAIXA ? 'g.path.savedBox' : 'g.path.saved', { name: pathName }));
    } catch (e) {
      setMsg(e.message);
    }
  };
  /** The guide with nothing it depends on: the builds it calls exist only here, so their items go in its steps. */
  const wholeGuide = async () => {
    const called = new Map(await Promise.all(buildsCalled(nodes).map(async (id) => [id, (await api.get(`/api/builds/${id}`)).steps ?? []])));
    return guideData({ ...doc, nodes }, called);
  };
  const exportGuide = async () => {
    setOptions(false);
    try {
      saveFile(guideFileName(doc), JSON.stringify(await wholeGuide(), null, 2));
    } catch (e) {
      setMsg(e.message);
    }
  };
  /** Rodada 39 (the box): the guide goes for review, or is reported; nothing is sent before the button of the drawer. */
  const sendGuide = (kind) => {
    const about = t('rec.guideTitle', { champion, name: doc.name || t('g.untitled') });
    const data = async () => {
      const guide = await wholeGuide();
      return kind === 'guia' ? guide : { alvo: 'guia', guia: guide };
    };
    setOptions(false);
    drawer.open({ title: t(kind === 'guia' ? 'rec.recommend' : 'rec.reportGuide'), render: () => <SendInbox kind={kind} title={about} about={about} data={data} /> });
  };
  /** The path becomes the app's open build (not saved); the guide stays on the screen. */
  const openPath = async () => {
    setMsg(null);
    try {
      const made = await pathBuild();
      if (openDraft(made)) {
        lent.current = { made, base: draft };
        setMsg(<>{t('g.path.opened', { name: pathName })} <RouteLink to="/build/loja" back={t('g.home')}>{t('g.path.seeShop')}</RouteLink></>);
      }
    } catch (e) {
      setMsg(e.message);
    }
  };

  return (
    <div className="gd-page" ref={page}>
      <nav className="gd-bar">
        <button type="button" className="gm-link" onClick={() => guide.open(null)}><Icon name="back" /> {t('g.home')} · {champion}</button>
        <span className="gd-space" />
        {editable && (
          <>
            <span className={`gd-status ${status}`} role="status">{status === 'erro' ? t('g.saveError', { msg: error }) : t(status === 'salvando' ? 'g.saving' : status === 'rascunho' ? 'g.draft' : 'g.saved')}</span>
            {status === 'erro' && <button type="button" className="gm-link" onClick={guide.flush}>{t('g.retry')}</button>}
            <button type="button" className="gd-tool" disabled={!undo} onClick={() => { close(); undo(); }} aria-label={t('g.undo')} title={`${t('g.undo')} (Ctrl+Z)`}><Icon name="undo" /></button>
            <button type="button" className="gd-tool" disabled={!redo} onClick={() => { close(); redo(); }} aria-label={t('g.redo')} title={`${t('g.redo')} (Ctrl+Y)`}><Icon name="redo" /></button>
            <span className="gd-options" onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget)) { setOptions(false); setSure(false); } }}>
              <button type="button" className="gd-tool" aria-expanded={options} onClick={() => { setOptions(!options); setSure(false); }} aria-label={t('g.more')} title={t('g.more')}><Icon name="dots" /></button>
              {options && (
                <div className="gd-menu">
                  {!CAIXA && (
                    <button type="button" className="gm-row" role="switch" aria-checked={!!doc.publico} onClick={() => change({ publico: !doc.publico }, { quiet: true })}>
                      <span className={`gd-switch${doc.publico ? ' on' : ''}`} aria-hidden="true" /><span className="gm-label">{t('g.public')}<small>{t('g.publicHelp')}</small></span>
                    </button>
                  )}
                  {nodes.length > 0 && <Row icon={<Icon name="down" />} label={t('g.export')} help={t('g.exportHelp')} onClick={exportGuide} />}
                  {CAIXA && nodes.length > 0 && <Row icon={<Icon name="up" />} label={t('rec.recommend')} help={t('rec.recommendHelp')} onClick={() => sendGuide('guia')} />}
                  {CAIXA && nodes.length > 0 && <Row icon={<Icon name="search" />} label={t('rec.reportGuide')} help={t('rec.reportGuideHelp')} onClick={() => sendGuide('denuncia')} />}
                  <Row icon={<Icon name="copy" />} label={t('g.duplicate')} onClick={() => guide.open({ ...doc, id: null, publico: false, name: t('g.copyOf', { name: doc.name || t('g.untitled') }), nodes: withIds(nodes, true) }, { save: true })} />
                  {/* a press on the button keeps the focus, so the menu stays for the second one */}
                  <Row icon={<Icon name="trash" />} danger label={sure ? t('g.deleteSure') : t('g.delete')} onClick={() => (sure ? guide.remove().catch((e) => setMsg(e.message)) : setSure(true))} />
                </div>
              )}
            </span>
          </>
        )}
      </nav>
      <header className="gd-title">
        <ChampionAvatar name={champion} size={44} />
        <div>
          {editable
            ? <input ref={title} className="gd-name" value={doc.name ?? ''} placeholder={t('g.untitled')} aria-label={t('efx.name')} onChange={(e) => change({ name: e.target.value }, { quiet: true })} />
            : <h2>{doc.name}</h2>}
          <p>{champion} · {pathsText(countPaths(nodes))}</p>
        </div>
        <div className="gd-acts">
        {editable && canUseOpen && <button type="button" data-opens className="gd-matchbtn" title={t('g.branchOpenHelp', { name: openBuild.name || t('g.untitled') })} onClick={() => setMenu({ kind: 'pre', key: 'pre', view: 'branch' })}><Icon name="fork" size={14} /> {t('g.branchOpen')}</button>}
        {buys.length > 0 && <button type="button" className="gd-matchbtn" title={t('g.path.openHelp')} onClick={openPath}><Icon name="open" size={14} /> {t('g.path.open')}</button>}
        {editable && <button type="button" className={`gd-matchbtn${matching ? ' on' : ''}`} aria-expanded={matching} onClick={() => setMatching(!matching)}><Icon name="search" size={14} /> {t('g.match')}</button>}
        </div>
      </header>
      {matching && <MatchReader guide={doc} onChampions={setRead} onAnswers={(a) => setChoice((c) => ({ ...c, ...choicesOf(nodes, a) }))} />}
      {msg && <p className="gd-said" role="status">{msg}</p>}
      {editable && nodes.length === 0 && <p className="gm-none gd-hint">{t('g.hintEmpty')}</p>}

      <GuideCanvas nodes={nodes} choice={choice} setChoice={setChoice} collapsed={collapsed} setCollapsed={setCollapsed} editable={editable}
        start={{ page: runes, spells, own: !!(own.page || own.spells) }}
        itemName={itemName} buildName={buildName} exitName={exitName} byId={itemsById} onMove={editable ? moveHere : undefined} onOpen={setMenu} onHelp={!PUBLIC || CAIXA ? helpWay : undefined} onClose={close} menu={open ? { key: menu.key, ...open } : null} />

      {editable && (
        <div className="gd-loose">
          <LooseBuilds list={doc.hipoteses ?? []} items={items} byId={itemsById} unitCode={doc.unitCode} onChange={(hipoteses) => change({ hipoteses })}
            onToWay={(x) => {
              const r = looseToWay(nodes, x);
              change({ nodes: r.nodes, hipoteses: doc.hipoteses.filter((y) => y.id !== x.id) });
              setChoice((c) => ({ ...c, ...choicesTo(r.nodes, r.fork, r.id) }));
            }} />
        </div>
      )}

      <footer className="gd-path">
        <div>
          <small>{t('g.path')}: {path.when.length ? path.when.map((c) => wayText(c, itemName)).join(' · ') : t('g.path.core')}</small>
          <div className="gd-icons">
            {buys.length === 0 && <span className="gm-none">{t('g.path.empty')}</span>}
            {timed.map((n) => (n.itemId != null
              ? <span key={n.id} title={itemName(n.itemId)}><ItemIcon id={n.itemId} size={32} /><i>{slotText(slotsOf(idsOf(path.steps), itemsById)[path.steps.filter((x) => x.itemId != null && isPurchase(x)).indexOf(n)]) || buys.indexOf(n) + 1}</i></span>
              : n.decision === 'momento' ? <span key={n.id} className="gd-when" title={momentText(n)}>{n.atMinute != null ? mmss(n.atMinute) : `+${mmss(n.afterMinutes ?? 0)}`}</span>
                : n.decision === 'venda' ? <span key={n.id} className="gd-sold" title={t('g.sellName', { name: itemName(n.sells) })}><ItemIcon id={n.sells} size={32} /></span>
                  : <span key={n.id} className="gd-called">{n.buildName ?? buildName(n.buildId)}</span>))}
          </div>
          {(runes?.keystone || spells.length > 0) && <Loadout page={runes} spells={spells} size={26} all />}
        </div>
        {buys.length > 0 && (
          <div className="gd-path-side">
            <small>{t('g.path.gold', { n: gold.toLocaleString() })}</small>
            <div>
              {!PUBLIC && <button type="button" onClick={() => drawer.open({ title: t('g.path.play'), render: () => <HowToPlayCard unitCode={unit} keystone={runes?.keystone} /> })}>{t('g.path.play')}</button>}
              {(!PUBLIC || CAIXA) && <button type="button" onClick={saveBuild}>{t('g.path.save')}</button>}
            </div>
          </div>
        )}
      </footer>
      <ExitCards doc={doc} onPath={exitsOnPath} editable={editable} unit={unit} drawer={drawer} change={change} itemName={itemName}
        onNewFromPath={newFromPath} canNewFromPath={buys.length > 0 && exitsOnPath.size === 0 && (doc.saidas ?? []).length < 10} />
      {loadout && (
        <LoadoutEditor kind={loadout.kind}
          value={loadout.id ? findNode(nodes, loadout.id)?.[loadout.kind === 'runas' ? 'runePage' : 'spells'] : loadout.kind === 'runas' ? runes ?? emptyRunePage() : spells}
          onDone={(v) => {
            const field = loadout.kind === 'runas' ? 'runePage' : 'spells';
            const value = loadout.kind === 'runas' ? v : (v ?? []).filter(Boolean);
            const empty = loadout.kind === 'runas' ? !value?.keystone : value.length === 0;
            if (loadout.id) {
              if (!empty) updateStep(loadout.id, { [field]: value });
            } else if (!empty) {
              setNodes(insertAt(nodes, loadout.addr, Math.min(loadout.index, (listOf(nodes, loadout.addr) ?? []).length), newStep(undefined, loadout.kind, { [field]: value })));
            }
            setLoadout(null);
          }} />
      )}
      {editable && nodes.length > 0 && <Tools {...{ guide: doc, draft, list, ownBuilds }} />}
    </div>
  );
}

/**
 * Rodada 38: the game's runes or spells editor over the page, for a step of the guide; what is chosen is written when it
 * closes (a page without keystone or no spell writes nothing).
 */
function LoadoutEditor({ kind, value, onDone }) {
  const [v, setV] = useState(() => (kind === 'runas' ? JSON.parse(JSON.stringify(value ?? emptyRunePage())) : [...(value ?? [])]));
  return kind === 'runas'
    ? <RuneEditor page={v} onChange={setV} onClose={() => onDone(v)} />
    : <SpellEditor spells={v} onChange={setV} onClose={() => onDone(v)} />;
}

/** The measures of the guide in the simulations, folded: they are read after the tree, not while writing it. */
function Tools({ guide, draft, list, ownBuilds }) {
  const [shown, setShown] = useState(false);
  const [evaluation, setEvaluation] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  useEffect(() => setEvaluation(null), [guide.nodes]);
  const evaluate = async () => {
    setBusy(true);
    setError(null);
    try {
      setEvaluation(await api.post('/api/guides/evaluate', { guide, ...(draft.id ? { buildId: draft.id } : { build: draft }) }));
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <details className="gd-more" onToggle={(e) => setShown(e.currentTarget.open)}>
      <summary>{t('g.tools')}</summary>
      {shown && (
        <>
          <p className="gm-none">{t('g.toolsHelp')}</p>
          <GuideMeasurePanel guide={guide} draft={draft} guides={list ?? []} builds={ownBuilds} />
          {guide.id && <ApplyToRealMatches guide={guide.id} />}
          <button type="button" disabled={busy} onClick={evaluate} title={t('guide.evaluateHelp')}>{busy ? t('compare.calculating') : t('guide.evaluate')}</button>
          {error && <p className="gd-error">{error}</p>}
          {evaluation && (
            <ul className="gd-eval">
              <li><b>{t('score.total')}: {n1(evaluation.score)}</b></li>
              {evaluation.paths.map((p, i) => (
                <li key={i}>{n1(p.score)} <span>{p.choices.join(' · ') || t('guide.noCondition')} ({n1(p.weight * 100)}%)</span></li>
              ))}
            </ul>
          )}
        </>
      )}
    </details>
  );
}

/**
 * Rodada 38, step 6: opens a guide file. The box keeps it in the browser and refuses another champion's with why; the
 * app's server checks it like a guide that arrived from the site and saves it private, whoever the champion is.
 */
function ImportGuide({ unit, champion, onGuide, onError }) {
  const input = useRef(null);
  const read = async (file) => {
    if (!file) return;
    try {
      const g = guideFromFile(await file.text());
      if (!PUBLIC) {
        const saved = await api.post('/api/recebidos/arquivo', g);
        if (saved.unitCode === unit) {
          onError(null);
          onGuide(saved);
        } else {
          const name = (await loadChampions()).find((c) => c.code === saved.unitCode)?.nome ?? saved.unitCode;
          onError(t('g.importedOther', { name: saved.name, champion: name }));
        }
        return;
      }
      if (g.unitCode !== unit) throw new Error(t('g.importOther', { champion: champion ?? unit, other: g.unitCode }));
      onError(null);
      onGuide(g);
    } catch (e) {
      onError(e.message);
    } finally {
      input.current.value = '';
    }
  };
  return (
    <>
      <Row icon={<Icon name="up" />} label={t('g.import')} help={t('g.importHelp')} onClick={() => input.current.click()} />
      <input ref={input} type="file" accept=".json,application/json" hidden onChange={(e) => read(e.target.files?.[0])} />
    </>
  );
}
