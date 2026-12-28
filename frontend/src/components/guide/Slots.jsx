import { useEffect, useRef } from 'react';
import { t } from '../../i18n.js';
import { kindOf, slotsOf } from '../../guideTree.js';
import { dragSource, dropPlace } from '../../dragSteps.js';
import ItemIcon from '../ItemIcon.jsx';
import './slots.css';

/** A purchase's place in words: "3º", "Bota" or "p/ o 3º" (a component on the way to it). */
export const slotText = (s) => (!s ? '' : s.kind === 'bota' ? t('slot.boots') : s.kind === 'item' ? t('slot.nth', { n: s.n }) : t('slot.part', { n: s.n }));

/** For a menu that opens in the flow of a page: it scrolls itself into view when it opens. */
export function useShown() {
  const ref = useRef(null);
  useEffect(() => { ref.current?.scrollIntoView({ block: 'nearest' }); }, []);
  return ref;
}

/** One purchase of a row: its picture with its place under it; a click opens its menu, and it can be dragged. */
export function SlotItem({ tree, step, slot, name, state = '', open = false, onOpen, onDrop }) {
  return (
    <button type="button" className={`slot-item ${state}${open ? ' open' : ''}`} title={`${slotText(slot)} · ${name}`} aria-label={`${slotText(slot)}: ${name}`} onClick={onOpen}
      {...dragSource({ tree, id: step.id, itemId: step.itemId })} {...dropPlace(onDrop)}>
      <ItemIcon id={step.itemId} size={40} /><small>{slotText(slot)}</small>
    </button>
  );
}

/**
 * Where a purchase being chosen goes, over the shop: the purchases before it, the open place, the ones after. `now` = the
 * item in that place (a swap); without it the place is the next finished item's.
 */
export function SlotStrip({ before, now = null, after = [], byId }) {
  const all = slotsOf([...before, ...(now == null ? [] : [now]), ...after], byId);
  const next = slotsOf(before, byId).filter((s) => s.kind === 'item').length + 1;
  const boots = before.some((id) => kindOf(byId.get(id)) === 'bota');
  const row = (ids, from) => ids.map((id, i) => <span key={`${from}${i}`} title={byId.get(id)?.name}><ItemIcon id={id} size={24} /><small>{slotText(all[from + i])}</small></span>);
  const here = now == null ? t('slot.nth', { n: next }) : slotText(all[before.length]);
  return (
    <div className="slot-strip">
      <p>{now == null ? t('slot.choosing', { n: next }) : t('slot.swapping', { slot: here })}{now == null && <small> {t(boots ? 'slot.partsFree' : 'slot.bootsFree')}</small>}</p>
      <div>
        {row(before, 0)}
        <span className="here">{now == null ? <b>?</b> : <ItemIcon id={now} size={24} />}<small>{here}</small></span>
        {row(after, before.length + (now == null ? 0 : 1))}
      </div>
    </div>
  );
}
