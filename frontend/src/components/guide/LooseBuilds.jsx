import { useState } from 'react';
import { t } from '../../i18n.js';
import { insertAt, kindOf, loadoutOn, moveTo, newStep, removeStep, slotsOf } from '../../guideTree.js';
import { newLoose } from '../../livePlan.js';
import { dropPlace } from '../../dragSteps.js';
import ShopWindow from '../ShopWindow.jsx';
import { SlotItem, useShown } from './Slots.jsx';

/**
 * "Hipóteses soltas": builds with no place in the tree and no reason yet, kept to be tried. `list` = [{ id, nome, nodes }];
 * items are dragged among them and from the tree (a copy); `onToWay(loose)` makes one a way of the tree. A variation of a
 * match's plan is one of these too (PlanVariations.jsx): `words` = { title, help }, `starts` = what else begins one, `extra(x)`.
 */
export default function LooseBuilds({ list, items, byId, unitCode, onChange, onToWay, words, starts, extra }) {
  const [menu, setMenu] = useState(null);   // { id (the proposal), at (place), step (a swap) }
  const one = (id, patch) => onChange(list.map((x) => (x.id === id ? { ...x, ...patch } : x)));
  // runes and spells, when it has them, stay first: the places below are of the purchases
  const head = (x) => x.nodes.filter((n) => n.itemId == null).length;
  const drop = (x, at) => (held) => {
    const index = at + head(x);
    if (held.itemId == null) return;
    if (held.tree === x.id) one(x.id, { nodes: moveTo(x.nodes, held.id, null, index) });
    else if (kindOf(byId.get(held.itemId)) === 'componente' || !x.nodes.some((n) => n.itemId === held.itemId)) one(x.id, { nodes: insertAt(x.nodes, null, index, newStep(held.itemId)) });
  };
  const add = () => {
    const made = newLoose(t('loose.name', { n: list.length + 1 }));
    onChange([...list, made]);
    setMenu({ id: made.id, at: 0 });
  };
  const pick = (x, id) => {
    if (menu.step) {
      one(x.id, { nodes: x.nodes.map((n) => (n.id === menu.step ? { ...n, itemId: id } : n)) });
      setMenu(null);
      return;
    }
    one(x.id, { nodes: insertAt(x.nodes, null, menu.at + head(x), newStep(id)) });
    setMenu({ ...menu, at: menu.at + 1 });   // a build is written item after item
  };
  return (
    <section className="lb" aria-label={words?.title ?? t('loose.title')}>
      <div className="lb-head"><h5>{words?.title ?? t('loose.title')}</h5><p className="small muted">{words?.help ?? t('loose.help')}</p>{starts ?? <button type="button" onClick={add}>+ {t('loose.new')}</button>}</div>
      {list.map((x) => {
        const buys = x.nodes.filter((n) => n.itemId != null);
        const ids = buys.map((n) => n.itemId);
        const slots = slotsOf(ids, byId);
        const here = menu?.id === x.id ? menu : null;
        const at = here?.step ? buys.findIndex((n) => n.id === here.step) : here?.at;
        return (
          <div key={x.id} className="lb-one">
            <div className="lb-bar">
              <input value={x.nome} maxLength={60} aria-label={t('loose.nameOf')} onChange={(e) => one(x.id, { nome: e.target.value })} />
              {onToWay && <button type="button" disabled={!x.nodes.length} title={t('loose.toWayHelp')} onClick={() => onToWay(x)}>{t('loose.toWay')}</button>}
              <button type="button" className="lp-mini" title={t('loose.remove')} aria-label={`${t('loose.remove')}: ${x.nome}`} onClick={() => onChange(list.filter((y) => y.id !== x.id))}>✕</button>
            </div>
            <div className="lb-items" {...dropPlace(drop(x, buys.length), null)}>
              {buys.map((n, i) => (
                <SlotItem key={n.id} tree={x.id} step={n} slot={slots[i]} name={byId.get(n.itemId)?.name ?? ''} open={here?.step === n.id}
                  onOpen={() => setMenu(here?.step === n.id ? null : { id: x.id, step: n.id })} onDrop={(held, after) => drop(x, i + (after ? 1 : 0))(held)} />
              ))}
              <button type="button" className="lb-add" title={t('plan.add')} aria-label={t('plan.add')} onClick={() => setMenu(here && !here.step ? null : { id: x.id, at: buys.length })} {...dropPlace(drop(x, buys.length), null)}>+</button>
            </div>
            {here && at >= 0 && (!here.step || here.shop) && (
              <ShopWindow {...{ items, byId, unitCode }} {...loadoutOn(x.nodes)} before={ids.slice(0, at)} now={here.step ? ids[at] : null} after={ids.slice(here.step ? at + 1 : at)} onClose={() => setMenu(null)} onAdd={(id) => pick(x, id)}
                onUndo={at > 0 ? () => { one(x.id, { nodes: removeStep(x.nodes, buys[at - 1].id) }); setMenu({ ...menu, at: at - 1 }); } : null} />
            )}
            {here?.step && at >= 0 && !here.shop && (
              <Menu key={menu.step ?? 'add'}>
                <button type="button" onClick={() => setMenu({ ...menu, shop: true })}>{t('plan.step.swap')}</button>
                {<button type="button" className="danger" onClick={() => { one(x.id, { nodes: removeStep(x.nodes, here.step) }); setMenu(null); }}>{t('plan.step.remove')}</button>}
              </Menu>
            )}
            {extra?.(x)}
          </div>
        );
      })}
    </section>
  );
}

function Menu({ children }) {
  return <div ref={useShown()} className="gdoc lb-menu">{children}</div>;
}
