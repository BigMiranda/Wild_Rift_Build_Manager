import { useCallback } from 'react';
import { useDrawer } from './Drawer.jsx';

/** One explanation of reportText.js: labelled paragraphs. */
export function Explanation({ e }) {
  return (
    <div className="rt-explain">
      {e.lines.map((l, i) => (
        <p key={i}><strong>{l.label}.</strong> {l.text}</p>
      ))}
    </div>
  );
}

/** Opens an explanation ({title, lines}) in the side drawer; a cell's click calls it. */
export function useExplain() {
  const { open } = useDrawer();
  return useCallback((e) => {
    if (e) open({ title: e.title, render: () => <Explanation e={e} /> });
  }, [open]);
}

/** A clickable table cell: Enter or a click opens its explanation. */
export function ExplainCell({ className = '', title, onExplain, children, colSpan }) {
  return (
    <td className={`rt-click ${className}`} title={title} colSpan={colSpan} tabIndex={0} onClick={onExplain}
      onKeyDown={(ev) => { if (ev.key === 'Enter') onExplain(); }}>
      {children}
    </td>
  );
}
