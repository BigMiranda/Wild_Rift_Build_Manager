import { t } from '../i18n.js';
import { slotsOf } from '../guideTree.js';
import { dragSource, dropPlace } from '../dragSteps.js';
import { moveItem } from '../liveGame.js';
import { slotText } from './guide/Slots.jsx';
import ItemIcon from './ItemIcon.jsx';

const TREE = 'ficha';   // a drag of this strip is only for this strip

/**
 * What a player of the live match holds, in purchase order, as the bench's purchase bar: drag or ‹ › to change the order,
 * ✕ to take out, a click picks the item the next one chosen in the shop replaces (`swap` = its place).
 */
export default function HeldItems({ ids, byId, swap, onSwap, onChange }) {
  const slots = slotsOf(ids, byId);
  const move = (from, to) => { onSwap(null); onChange(moveItem(ids, from, to)); };
  return (
    <div className="buildbar live-order">
      <div className="buildbar-head">
        <h4>{t('live.order')}</h4>
        {ids.length > 0 && <small className="muted">{t(swap == null ? 'live.orderHelp' : 'live.orderSwap', { name: byId.get(ids[swap])?.name ?? '' })}</small>}
        {ids.length > 0 && <button type="button" className="link" onClick={() => { onSwap(null); onChange([]); }}>{t('bar.clear')}</button>}
      </div>
      {ids.length === 0 && <p className="muted">{t('live.orderEmpty')}</p>}
      <ol className="buildbar-list" {...dropPlace((held) => { if (held.tree === TREE) move(held.id, ids.length); }, null)}>
        {ids.map((id, k) => {
          const name = byId.get(id)?.name ?? `item ${id}`;
          return (
            <li key={`${id}-${k}`} className={`buildbar-item${swap === k ? ' selected' : ''}`} title={name} {...dragSource({ tree: TREE, id: k, itemId: id })}
              {...dropPlace((held, after) => { if (held.tree === TREE) move(held.id, k + (after ? 1 : 0)); })}>
              <button type="button" className="tile-icon tile-select" aria-pressed={swap === k} aria-label={`${slotText(slots[k])}: ${name}`} onClick={() => onSwap(swap === k ? null : k)}>
                <ItemIcon id={id} size={52} />
              </button>
              <span className="buildbar-when">{slotText(slots[k])}</span>
              <span className="buildbar-actions">
                <button type="button" className="icon" disabled={k === 0} aria-label={t('bar.before', { name })} onClick={() => move(k, k - 1)}>‹</button>
                <button type="button" className="icon danger" aria-label={t('bar.remove', { name })} onClick={() => { onSwap(null); onChange(ids.filter((_, j) => j !== k)); }}>✕</button>
                <button type="button" className="icon" disabled={k === ids.length - 1} aria-label={t('bar.after', { name })} onClick={() => move(k, k + 2)}>›</button>
              </span>
            </li>
          );
        })}
      </ol>
    </div>
  );
}
