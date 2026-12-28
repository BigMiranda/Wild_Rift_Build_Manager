/**
 * Purchases dragged with the mouse, between the places of a plan, a guide's tree and the loose proposals: `held` is what is
 * being dragged: { tree (where from: 'plano', 'guia', a loose proposal's id), id, itemId }. While it goes, <html> has the
 * class `dragging-step` (the screens light the places to drop), and the place under it says `data-drop` = before | after.
 */
let held = null;

export const dragSource = (what) => ({
  draggable: true,
  onDragStart: (e) => {
    held = what;
    e.stopPropagation();
    e.dataTransfer.effectAllowed = 'copyMove';
    e.dataTransfer.setData('text/plain', String(what.itemId ?? what.id));
    // after the browser took its picture of what is dragged
    setTimeout(() => document.documentElement.classList.add('dragging-step'), 0);
  },
  onDragEnd: () => { held = null; document.documentElement.classList.remove('dragging-step'); },
});

/** A place to drop: `onDrop(held, after)`; `axis` = how the places follow each other ('x' in a row, 'y' in a column, null = one place). */
export const dropPlace = (onDrop, axis = 'x') => {
  const after = (e) => {
    const r = e.currentTarget.getBoundingClientRect();
    return axis === 'x' ? e.clientX > r.left + r.width / 2 : axis === 'y' ? e.clientY > r.top + r.height / 2 : false;
  };
  return {
    onDragOver: (e) => {
      if (!held) return;
      e.preventDefault();
      e.stopPropagation();
      e.currentTarget.dataset.drop = after(e) ? 'after' : 'before';
    },
    onDragLeave: (e) => { delete e.currentTarget.dataset.drop; },
    onDrop: (e) => {
      delete e.currentTarget.dataset.drop;
      if (!held) return;
      e.preventDefault();
      e.stopPropagation();
      const what = held;
      held = null;
      document.documentElement.classList.remove('dragging-step');
      onDrop(what, after(e));
    },
  };
};
