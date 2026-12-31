import { useEffect, useMemo, useRef } from 'react';
import { createPortal } from 'react-dom';
import { t } from '../i18n.js';
import { emptyBuild, toPayload, useBuild } from '../buildContext.jsx';
import { emptyRunePage } from '../runes.js';
import Shop from './Shop.jsx';
import { SlotStrip } from './guide/Slots.jsx';
import './shopWindow.css';

/**
 * The planner's own shop over the page, for whoever writes an order anywhere else (the match's plan, a guide, a loose
 * proposal): its tabs, recipes, numbers and rules, and the same component as many times as wanted. `before` / `after` = the
 * item ids around the place, `now` = the one being swapped. It stays open for the next purchase; the caller moves the place on.
 */
export default function ShopWindow({ items, byId, before = [], now = null, after = [], unitCode, page, spells, onAdd, onUndo, onClose }) {
  const { meta } = useBuild();
  const ref = useRef(null);
  const close = useRef(onClose);
  close.current = onClose;
  useEffect(() => {
    const back = document.activeElement;
    ref.current?.querySelector('input[type=search]')?.focus({ preventScroll: true });
    const onKey = (e) => {
      if (e.key !== 'Escape') return;
      e.stopPropagation();
      close.current();
    };
    window.addEventListener('keydown', onKey, true);
    return () => { window.removeEventListener('keydown', onKey, true); back?.focus?.({ preventScroll: true }); };
  }, []);
  const order = before.join(',');
  // what the item would be worth there: the champion with the purchases before the place, on the usual gold per minute
  const payload = useMemo(() => (unitCode ? toPayload({ ...emptyBuild(null), unitCode, runePage: page ?? emptyRunePage(), spells: spells ?? [],
    steps: before.map((itemId) => ({ itemId, includeConditional: true })) }) : null), [unitCode, order, page, spells]); // eslint-disable-line react-hooks/exhaustive-deps
  return createPortal(
    <div className="shop-window" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <section ref={ref} className="panel" role="dialog" aria-modal="true" aria-label={t('shopw.title')}>
        <header>
          <SlotStrip {...{ before, now, after, byId }} />
          {onUndo && before.length > 0 && now == null && <button type="button" onClick={onUndo}>{t('shopw.undo')}</button>}
          <button type="button" className="primary" onClick={onClose}>{t(now == null ? 'shopw.done' : 'shopw.cancel')}</button>
        </header>
        <Shop items={items} shopRules={meta?.shopRules} buildPayload={payload} ownedIds={[...before, ...after]} purchase={null} onPurchaseClear={() => {}} onAdd={onAdd} />
      </section>
    </div>,
    document.body,
  );
}
