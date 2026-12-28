import { Fragment, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { t } from '../../i18n.js';
import { unzoom } from '../../zoom.js';
import { findRune, pageSlots, runeIcon } from '../../runes.js';
import { askText, momentText, wayText } from '../../guideWords.js';
import { chainOf, choicesTo, edgePath, isPurchase, layoutTree, minorRunes, placeOf, SIZE, slotsOf, stepsTo, subjectOf } from '../../guideTree.js';
import { dragSource, dropPlace } from '../../dragSteps.js';
import { slotText } from './Slots.jsx';
import ItemIcon from '../ItemIcon.jsx';
import Icon from './GuideIcons.jsx';
import { Loadout } from './GuideMenus.jsx';

const ROOT = 98;      // the "before the match" card over the trunk
const PAD = 24;
const ZOOMS = [0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1, 1.15, 1.3];

function StepBody({ n, itemName, buildName, exitName }) {
  if (n.decision === 'runas' || (n.itemId == null && n.runePage)) {
    const r = findRune(n.runePage?.keystone);
    return <>{r ? <img className="gt-rune" src={runeIcon(r)} alt="" width="28" height="28" /> : <span className="gt-glyph"><Icon name="rune" /></span>}<span className="gt-name">{n.runePage?.keystone ?? t('guide.runes')}<small>{t('guide.runes')}</small></span></>;
  }
  if (n.decision === 'momento') {
    return <><span className="gt-glyph"><Icon name="clock" /></span><span className="gt-name">{momentText(n)}<small>{t('moment.title')}</small></span></>;
  }
  if (n.decision === 'venda') {
    return <><ItemIcon id={n.sells} size={30} /><span className="gt-name">{t('g.sellName', { name: itemName(n.sells) })}<small>{t(n.sellWhen === 'afford' ? 'sell.whenAfford' : 'sell.whenAfter')}</small></span></>;
  }
  if (n.decision === 'ajustes') {
    return <><span className="gt-glyph"><Icon name="build" /></span><span className="gt-name">{n.setup?.nome || t('g.setup')}<small>{t('g.setup')}</small></span></>;
  }
  if (n.decision === 'feiticos') {
    return <><Loadout spells={n.spells} size={26} /><span className="gt-name">{(n.spells ?? []).join(' + ') || t('g.spells')}<small>{t('g.spells')}</small></span></>;
  }
  if (n.decision === 'estilo') return <><span className="gt-glyph"><Icon name="text" /></span><span className="gt-name tip">{t('g.addTip')}</span></>;
  if (n.decision === 'saida') return <><span className="gt-glyph"><Icon name="flag" /></span><span className="gt-name">{exitName?.(n.exit) ?? n.exit}<small>{t('g34.exit')}</small></span></>;
  if (n.decision === 'build') return <><span className="gt-glyph"><Icon name="build" /></span><span className="gt-name">{n.buildName ?? buildName(n.buildId)}<small>{t('guide.dec.build')}</small></span></>;
  return <><ItemIcon id={n.itemId} size={30} /><span className="gt-name">{itemName(n.itemId)}</span></>;
}

/** Rodada 39: the runes under a keystone: three of the primary tree, then the secondary, each by its picture. */
const MinorRunes = ({ page }) => (
  <span className="gt-runes">
    {pageSlots(page).slice(1).map(({ key, rune }) => rune && <img key={key} className={key === 'secondary' ? 'second' : undefined} src={runeIcon(rune)} alt={rune.name} title={rune.name} width="24" height="24" />)}
  </span>
);

/**
 * The guide as a tree: purchases one under the other, each decision opening its ways side by side; the path followed is
 * lit and numbered. A click on a way follows it; a click on a step (or the "…" of a way) opens its menu (`onOpen`), and
 * the "+" of a line adds there. `menu` is the open menu ({ key, body }), placed beside the box it belongs to.
 */
export default function GuideCanvas({
  nodes, choice, setChoice, collapsed, setCollapsed, start = {}, editable, itemName, buildName, exitName, onOpen, onHelp, onMove, byId, menu, onClose,
}) {
  const scroller = useRef(null);
  const menuRef = useRef(null);
  const [scale, setScale] = useState(1);
  const [view, setView] = useState({ w: 0, left: 0 });
  const tree = useMemo(() => layoutTree(nodes, { choice, collapsed, editable, wayText: (c) => wayText(c, itemName) }),
    [nodes, choice, collapsed, editable, itemName]);
  const w = tree.w + 2 * PAD;
  const h = tree.h + ROOT + 2 * PAD;

  // the width the tree has to live in (and its scroll, for the menu's place)
  useLayoutEffect(() => {
    const el = scroller.current;
    if (!el) return undefined;
    const read = () => setView({ w: el.clientWidth, left: el.scrollLeft });
    read();
    const ro = new ResizeObserver(read);
    ro.observe(el);
    el.addEventListener('scroll', read, { passive: true });
    return () => { ro.disconnect(); el.removeEventListener('scroll', read); };
  }, []);
  const fit = () => {
    const el = scroller.current;
    if (el?.clientWidth) setScale(ZOOMS.filter((z) => z <= 1 && z * w <= el.clientWidth).at(-1) ?? ZOOMS[0]);
  };
  const step = (by) => setScale((s) => ZOOMS[Math.max(0, Math.min(ZOOMS.length - 1, ZOOMS.indexOf(s) + by))]);
  // the trunk starts in the middle of the view
  const centred = useRef(false);
  useEffect(() => {
    const el = scroller.current;
    if (!el || !view.w || centred.current) return;
    centred.current = true;
    el.scrollLeft = Math.max(0, (w * scale - view.w) / 2);
  }, [view.w, w, scale]);

  // a way just chosen (here, or by the match read) comes into view when the tree is wider than its room
  const chosen = useRef(choice);
  useEffect(() => {
    const el = scroller.current;
    if (chosen.current === choice) return;
    const forks = Object.keys(choice).filter((k) => chosen.current[k] !== choice[k]);
    chosen.current = choice;
    const ways = tree.boxes.filter((b) => b.kind === 'way' && b.on && forks.some((k) => choice[k] === b.node?.id || b.key === `${k}:else`));
    const to = ways.at(-1);
    if (!el || !to) return;
    const x = (to.x + PAD) * scale - el.scrollLeft;
    const half = (SIZE.w / 2) * scale + 12;
    if (x - half < 0 || x + half > view.w) el.scrollTo({ left: (to.x + PAD) * scale - view.w / 2, behavior: 'smooth' });
  }, [choice, tree, scale, view.w]);

  // the background drags the tree sideways and the page up and down
  const drag = (e) => {
    if (e.pointerType !== 'mouse' || e.button !== 0 || e.target.closest('button, input, textarea, .gt-menu')) return;
    const el = scroller.current;
    const from = { x: e.clientX, y: e.clientY, left: el.scrollLeft, top: window.scrollY };
    const move = (m) => {
      el.scrollLeft = from.left - unzoom(m.clientX - from.x);
      window.scrollTo(window.scrollX, from.top - (m.clientY - from.y));
    };
    const up = () => { window.removeEventListener('pointermove', move); window.removeEventListener('pointerup', up); el.classList.remove('drag'); };
    el.classList.add('drag');
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
  };

  const allWays = useMemo(() => {
    const keys = [];
    const walk = (list) => (list ?? []).forEach((n) => {
      if (n.kind !== 'condicao') return;
      const chain = chainOf(n);
      chain.forEach((c) => { keys.push(c.id); walk(c.then); });
      keys.push(`${n.id}:else`);
      walk(chain.at(-1).otherwise);
    });
    walk(nodes);
    return keys;
  }, [nodes]);
  const folded = allWays.length > 0 && allWays.every((k) => collapsed.has(k));
  const fold = (key) => { const s = new Set(collapsed); if (!s.delete(key)) s.add(key); setCollapsed(s); };

  // ---------------------------------------------------------------- the menu, beside its box (a sheet on a phone)
  const anchor = menu && (menu.key === 'pre' ? { x: tree.w / 2, y: -ROOT, w: SIZE.w, h: ROOT - 18 } : tree.boxes.find((b) => `${b.kind}:${b.key}` === menu.key));
  useEffect(() => { if (menu && !anchor) onClose(); });
  useEffect(() => { menuRef.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' }); }, [menu?.key]);
  useEffect(() => {
    if (!menu) return undefined;
    const away = (e) => { if (!menuRef.current?.contains(e.target) && !e.target.closest?.('[data-opens], .drawer, .drawer-scrim')) onClose(); };
    const esc = (e) => { if (e.key === 'Escape' && !document.querySelector('.drawer')) onClose(); };
    window.addEventListener('pointerdown', away);
    window.addEventListener('keydown', esc);
    return () => { window.removeEventListener('pointerdown', away); window.removeEventListener('keydown', esc); };
  }, [menu, onClose]);
  const MENU_W = 320;
  // a tree narrower than its room is centred in it
  const shift = Math.max(0, (view.w - w * scale) / 2);
  const place = (() => {
    if (!anchor) return null;
    const x = (anchor.x + PAD) * scale - view.left + shift;
    // a "+" with a text is as wide as it
    const half = ((anchor.w ?? (anchor.empty || (anchor.all && anchor.end) ? 150 : 24)) / 2) * scale + 10;
    const right = x + half + MENU_W <= view.w;
    const left = right ? x + half : x - half - MENU_W;
    const beside = right || left >= 0;
    return beside ? { left, top: (anchor.y + ROOT + PAD - (anchor.w ? 0 : 20)) * scale }
      : { left: Math.max(0, Math.min(view.w - MENU_W, x - MENU_W / 2)), top: (anchor.y + ROOT + PAD + (anchor.h ?? 12)) * scale + 6 };
  })();

  const open = (b) => onOpen({ ...b, key: `${b.kind}:${b.key}`, box: b });
  const at = (b) => ({ left: b.x - (b.w ?? 0) / 2, top: b.y, width: b.w, height: b.h });
  /** A step's place among the finished items of the way that leads to it, lit or not (only what buys an item of the shop). */
  const slotOf = (b) => {
    if (!byId || b.node.itemId == null || !isPurchase(b.node)) return null;
    const p = placeOf(nodes, b.node.id);
    const before = (stepsTo(nodes, p.addr, p.index, choice) ?? []).filter((n) => n.itemId != null && isPurchase(n)).map((n) => n.itemId);
    return slotsOf([...before, b.node.itemId], byId).at(-1);
  };
  /** A step dropped on another: before or after it, in its list. */
  const dropOn = (b) => (held, after) => { const p = placeOf(nodes, b.node.id); onMove(held, p.addr, p.index + (after ? 1 : 0)); };
  const count = (n) => (n === 0 ? t('g.steps0') : n === 1 ? t('g.steps1') : t('g.steps', { n }));

  return (
    <div className="gt">
      <div className="gt-tools">
        {allWays.length > 0 && <button type="button" onClick={() => setCollapsed(folded ? new Set() : new Set(allWays))}>{folded ? t('g.unfoldAll') : t('g.foldAll')}</button>}
        <button type="button" onClick={() => step(-1)} aria-label={t('g.zoomOut')} title={t('g.zoomOut')}><Icon name="minus" /></button>
        <span className="gt-zoom">{Math.round(scale * 100)}%</span>
        <button type="button" onClick={() => step(1)} aria-label={t('g.zoomIn')} title={t('g.zoomIn')}><Icon name="plus" /></button>
        <button type="button" onClick={fit} aria-label={t('g.fit')} title={t('g.fit')}><Icon name="fit" /></button>
      </div>
      <div className="gt-scroll" ref={scroller} onPointerDown={drag} title={w * scale > view.w ? t('g.dragHint') : undefined}>
        <div className="gt-size" style={{ width: w * scale, height: h * scale }}>
          <div className="gt-sheet" style={{ width: w, height: h, transform: `scale(${scale})` }}>
            <div className="gt-origin" style={{ left: PAD, top: PAD + ROOT }}>
              <svg className="gt-lines" width={tree.w} height={tree.h} aria-hidden="true">
                {[...tree.edges].sort((a, b) => Number(a.on) - Number(b.on)).map((e, i) => (
                  <path key={i} d={edgePath(e)} className={`${e.on ? 'on' : ''}${e.faint ? ' faint' : ''}`} />
                ))}
              </svg>
              <button type="button" className="gt-root" data-opens style={{ left: tree.w / 2 - SIZE.w / 2, top: -ROOT + 16, width: SIZE.w }}
                onClick={() => onOpen({ kind: 'pre', key: 'pre' })}>
                <span className="gt-name">{t('g.start')}<small>{start.own ? [start.page?.keystone, ...(start.spells ?? [])].filter(Boolean).join(' · ') : t('g.startNone')}</small></span>
                {start.page?.keystone || start.spells?.length ? <Loadout page={start.page} spells={start.spells} size={26} all /> : <span className="gt-glyph"><Icon name="rune" /></span>}
              </button>
              {tree.boxes.map((b) => {
                const key = `${b.kind}:${b.key}`;
                const isOpen = menu?.key === key;
                if (b.kind === 'merge') return null;
                if (b.kind === 'add') {
                  const label = b.empty ? (b.addr ? t('g.addWay') : t('g.addFirst')) : b.all && b.end ? t(b.addr ? 'g.addAfter' : 'g.addAll') : null;
                  return (
                    <button key={key} type="button" data-opens className={`gt-add${b.end ? ' end' : ''}${isOpen ? ' open' : ''}${label ? ' labelled' : ''}`}
                      style={{ left: b.x, top: b.y }} aria-label={label ?? t('g.add')} title={label ?? t('g.add')} onClick={() => open(b)}
                      {...(onMove ? dropPlace((held) => onMove(held, b.addr, b.index), null) : {})}>
                      <Icon name="plus" size={12} />{label && <span>{label}</span>}
                    </button>
                  );
                }
                if (b.kind === 'head') {
                  const s = subjectOf(b.node.cond);
                  return (
                    <button key={key} type="button" data-opens disabled={!editable} className={`gt-head s-${s}${b.on ? ' on' : ''}${isOpen ? ' open' : ''}`} style={at(b)} onClick={() => open(b)}>
                      <span className={`gm-dot s-${s}`} />{askText(b.node.cond)}
                    </button>
                  );
                }
                if (b.kind === 'way') {
                  const text = wayText(b.node?.cond ?? null, itemName);
                  const s = subjectOf(b.fork.cond);
                  return (
                    <div key={key} className={`gt-way s-${s}${b.followed ? ' followed' : ''}${b.on ? ' on' : ''}${b.node ? '' : ' else'}${isOpen ? ' open' : ''}`} style={at(b)}>
                      <button type="button" className="gt-way-main" aria-pressed={b.on} title={t('g.follow')} onClick={() => setChoice((c) => ({ ...c, ...choicesTo(nodes, b.fork.id, b.way) }))}>
                        <span className="gt-way-text">{text}</span>
                        {b.node?.note && <small className="gt-note">{b.node.note}</small>}
                      </button>
                      {onHelp && <button type="button" className="gt-mini" aria-label={t('gh.whatOf', { v: text })} title={t('gh.open')} onClick={() => onHelp(b)}><Icon name="info" size={14} /></button>}
                      <button type="button" className="gt-mini" aria-expanded={!b.folded} title={b.folded ? `${t('g.unfold')} · ${count(b.steps)}` : t('g.fold')} aria-label={b.folded ? t('g.unfold') : t('g.fold')} onClick={() => fold(b.key)}>
                        {b.folded ? <span className="gt-count">{b.steps}</span> : <span className="gt-chev"><Icon name="chevron" size={12} /></span>}
                      </button>
                      {editable && b.node && <button type="button" data-opens className="gt-mini" aria-label={`${t('g.edit')}: ${text}`} title={t('g.edit')} onClick={() => open(b)}><Icon name="dots" size={14} /></button>}
                    </div>
                  );
                }
                return (
                  <Fragment key={key}>
                  {b.order === 1 && <span className="gt-shop" style={{ left: b.x - SIZE.w / 2, top: b.y - 17 }}>{t('g.shopStarts')}</span>}
                  <button type="button" data-opens={editable || undefined} tabIndex={editable ? 0 : -1}
                    className={`gt-step${b.on ? ' on' : ''}${isOpen ? ' open' : ''}${editable ? '' : ' still'} d-${b.node.decision ?? 'item'}`} style={at(b)} onClick={() => editable && open(b)}
                    {...(editable && onMove ? { ...dragSource({ tree: 'guia', id: b.node.id, itemId: b.node.itemId ?? null }), ...dropPlace(dropOn(b), 'y') } : {})}>
                    <span className="gt-step-main"><StepBody n={b.node} itemName={itemName} buildName={buildName} exitName={exitName} />{(slotText(slotOf(b)) || b.order) && <span className="gt-order">{slotText(slotOf(b)) || b.order}</span>}</span>
                    {b.node.runePage && minorRunes(b.node.runePage).length > 0 && <MinorRunes page={b.node.runePage} />}
                    {b.node.note && <span className="gt-note">{b.node.note}</span>}
                  </button>
                  </Fragment>
                );
              })}
            </div>
          </div>
        </div>
      </div>
      {menu && place && (
        <>
          <div className="gt-veil" onClick={onClose} aria-hidden="true" />
          <div className="gt-menu" ref={menuRef} role="dialog" aria-label={menu.title} style={{ left: place.left, top: place.top + 34, width: MENU_W }}>
            {menu.title && <header><b>{menu.title}</b><button type="button" onClick={onClose} aria-label={t('g.close')} title={t('g.close')}><Icon name="close" size={14} /></button></header>}
            <div className="gt-menu-body">{menu.body}</div>
          </div>
        </>
      )}
    </div>
  );
}
