import { useEffect, useRef, useState } from 'react';

/**
 * A detail of a screen that opens in place: its content is only made once opened (the charts and reports are heavy) and
 * stays made. `open` (an address's `?ver=`) opens it and brings it into view;
 * `start` only makes it begin open.
 */
export default function Fold({ title, open = false, start = false, note, children }) {
  const [on, setOn] = useState(open || start);
  const [made, setMade] = useState(open || start);
  const ref = useRef(null);
  useEffect(() => {
    if (!open) return undefined;
    setOn(true);
    setMade(true);
    const timer = setTimeout(() => ref.current?.scrollIntoView({ block: 'start', behavior: 'smooth' }), 80);
    return () => clearTimeout(timer);
  }, [open]);
  return (
    <section className="fold" ref={ref}>
      <button type="button" className="fold-head" aria-expanded={on} onClick={() => { setOn(!on); setMade(true); }}>
        <span className="fold-mark" aria-hidden="true" /><span>{title}</span>{note && <small className="muted">{note}</small>}
      </button>
      {made && <div className="fold-body" hidden={!on}>{children}</div>}
    </section>
  );
}
