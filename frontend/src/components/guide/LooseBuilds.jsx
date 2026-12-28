import { useState } from 'react';
import { t } from '../../i18n.js';
import { insertAt, moveTo, newStep, removeStep, slotsOf } from '../../guideTree.js';
import { newLoose } from '../../livePlan.js';
import { dropPlace } from '../../dragSteps.js';
import { ItemPicker } from './GuideMenus.jsx';
import { SlotItem, SlotStrip, useShown } from './Slots.jsx';

/**
 * "Hipóteses soltas": builds with no place in the tree and no reason yet, kept to be tried. `list` = [{ id, nome, nodes }];
 * items are dragged among them and from the tree (a copy); `onToWay(loose)` makes one a way of the tree.
 */
export default function LooseBuilds({ list, items, byId, onChange, onToWay }) {
  const [menu, setMenu] = useState(null);   // { id (the proposal), at (place), step (a swap) }
  const one = (id, patch) => onChange(list.map((x) => (x.id === id ? { ...x, ...patch } : x)));
  const drop = (x, index) => (held) => {
    if (held.itemId == null) return;
    if (held.tree === x.id) one(x.id, { nodes: moveTo(x.nodes, held.id, null, index) });
    else if (!x.nodes.some((n) => n.itemId === held.itemId)) one(x.id, { nodes: insertAt(x.nodes, null, index, newStep(held.itemId)) });
  };
  const add = () => {
    const made = newLoose(t('loose.name', { n: list.length + 1 }));
    onChange([...list, made]);
    setMenu({ id: made.id, at: 0 });
  };
  const pick = (x, it) => {
    if (menu.step) {
      one(x.id, { nodes: x.nodes.map((n) => (n.id === menu.step ? { ...n, itemId: it.id } : n)) });
      setMenu(null);
      return;
    }
    one(x.id, { nodes: insertAt(x.nodes, null, menu.at, newStep(it.id)) });
    setMenu({ ...menu, at: menu.at + 1 });   // a build is written item after item
  };
  return (
    <section className="lb" aria-label={t('loose.title')}>
      <div className="lb-head"><h5>{t('loose.title')}</h5><p className="small muted">{t('loose.help')}</p><button type="button" onClick={add}>+ {t('loose.new')}</button></div>
      {list.map((x) => {
        const ids = x.nodes.map((n) => n.itemId);
        const slots = slotsOf(ids, byId);
        const here = menu?.id === x.id ? menu : null;
        const at = here?.step ? x.nodes.findIndex((n) => n.id === here.step) : here?.at;
        return (
          <div key={x.id} className="lb-one">
            <div className="lb-bar">
              <input value={x.nome} maxLength={60} aria-label={t('loose.nameOf')} onChange={(e) => one(x.id, { nome: e.target.value })} />
              <button type="button" disabled={!x.nodes.length} title={t('loose.toWayHelp')} onClick={() => onToWay(x)}>{t('loose.toWay')}</button>
              <button type="button" className="lp-mini" title={t('loose.remove')} aria-label={`${t('loose.remove')}: ${x.nome}`} onClick={() => onChange(list.filter((y) => y.id !== x.id))}>✕</button>
            </div>
            <div className="lb-items" {...dropPlace(drop(x, x.nodes.length), null)}>
              {x.nodes.map((n, i) => (
                <SlotItem key={n.id} tree={x.id} step={n} slot={slots[i]} name={byId.get(n.itemId)?.name ?? ''} open={here?.step === n.id}
                  onOpen={() => setMenu(here?.step === n.id ? null : { id: x.id, step: n.id })} onDrop={(held, after) => drop(x, i + (after ? 1 : 0))(held)} />
              ))}
              <button type="button" className="lb-add" title={t('plan.add')} aria-label={t('plan.add')} onClick={() => setMenu(here && !here.step ? null : { id: x.id, at: x.nodes.length })} {...dropPlace(drop(x, x.nodes.length), null)}>+</button>
            </div>
            {here && at >= 0 && (
              <Menu key={menu.step ?? 'add'}>
                <SlotStrip before={ids.slice(0, at)} now={here.step ? ids[at] : null} after={ids.slice(here.step ? at + 1 : at)} byId={byId} />
                {here.step && <button type="button" className="danger" onClick={() => { one(x.id, { nodes: removeStep(x.nodes, here.step) }); setMenu(null); }}>{t('plan.step.remove')}</button>}
                <ItemPicker key={at} items={items} onPick={(it) => pick(x, it)} />
              </Menu>
            )}
          </div>
        );
      })}
    </section>
  );
}

function Menu({ children }) {
  return <div ref={useShown()} className="gdoc lb-menu">{children}</div>;
}
