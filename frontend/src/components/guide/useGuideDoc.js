import { useCallback, useEffect, useRef, useState } from 'react';
import { api } from '../../api.js';
import { absorbPre } from '../../guideTree.js';

const body = (d) => ({
  id: d.id ?? null, unitCode: d.unitCode, name: d.name, nodes: d.nodes, pre_partida: d.pre_partida ?? [], publico: !!d.publico,
  // Rodada 34: the exits and the guide's own stars
  saidas: d.saidas ?? [], hipoteses: d.hipoteses ?? [], nota_usuario: d.nota_usuario ?? null, nota_ia: d.nota_ia ?? null, origem: d.origem ?? 'usuario',
});
let opened = 0;
const hasContent = (d) => d.nodes.length > 0 || (d.pre_partida ?? []).length > 0 || !!d.name?.trim();

/**
 * The open guide as a document: every change is kept in an undo history and saved by itself a moment later (a new guide
 * is created on its first content). Saves go one at a time, in order; the answer only gives the id and never replaces
 * what is being edited. `status`: rascunho | salvando | salvo | erro.
 */
export function useGuideDoc(onSaved) {
  const [doc, setDoc] = useState(null);
  const [status, setStatus] = useState('salvo');
  const [error, setError] = useState(null);
  const [history, setHistory] = useState({ past: [], future: [] });
  const now = useRef(null);          // the open document, as of the last change
  const queue = useRef([]);          // documents with changes to save (the open one, or one just left)
  const busy = useRef(false);
  const timer = useRef(null);
  const saved = useRef(onSaved);
  saved.current = onSaved;

  const flush = useCallback(async () => {
    clearTimeout(timer.current);
    if (busy.current) return;
    busy.current = true;
    while (queue.current.length) {
      const d = queue.current[0];
      const ref = d.ref;
      if (ref.deleted) { queue.current.shift(); continue; }
      const open = () => now.current?.ref === ref;
      if (open()) setStatus('salvando');
      try {
        const out = await (ref.id ? api.put(`/api/guides/${ref.id}`, { ...body(d), id: ref.id }) : api.post('/api/guides', body(d)));
        ref.id = out.id;
        if (queue.current[0] === d) queue.current.shift();
        if (open()) {
          setDoc((x) => (x?.ref === ref && x.id !== out.id ? { ...x, id: out.id } : x));
          if (!queue.current.some((q) => q.ref === ref)) setStatus('salvo');
          setError(null);
        }
        saved.current?.();
      } catch (e) {
        if (open()) { setStatus('erro'); setError(e.message); }
        break;
      }
    }
    busy.current = false;
  }, []);

  const later = useCallback((d) => {
    if (!d.ref.id && !hasContent(d)) return;
    queue.current = [...queue.current.filter((q, i) => q.ref !== d.ref || (busy.current && i === 0)), d];
    setStatus('salvando');
    clearTimeout(timer.current);
    timer.current = setTimeout(flush, 700);
  }, [flush]);

  const show = useCallback((d) => { now.current = d; setDoc(d); }, []);

  /** Opens a guide (saved or just made); the one that was open is saved first. */
  const open = useCallback((g, { save = false } = {}) => {
    flush();
    // Rodada 38: an old pre-match block becomes the top of the tree (the server reads it the same way)
    const d = g ? { ...g, nodes: absorbPre(g.nodes, g.pre_partida), pre_partida: [], ref: { id: g.id ?? null, key: ++opened } } : null;
    show(d);
    setHistory({ past: [], future: [] });
    setError(null);
    setStatus(g?.id ? 'salvo' : 'rascunho');
    if (d && save) later(d);
  }, [flush, later, show]);

  const apply = useCallback((d) => { show(d); later(d); }, [later, show]);

  /** A change of the document (an object to merge, or a function of it); `quiet` leaves it out of the undo. */
  const change = useCallback((patch, { quiet = false } = {}) => {
    const before = now.current;
    if (!before) return;
    const after = { ...before, ...(typeof patch === 'function' ? patch(before) : patch) };
    if (!quiet) setHistory((h) => ({ past: [...h.past.slice(-49), before], future: [] }));
    apply(after);
  }, [apply]);

  const travel = useCallback((from, to) => {
    const d = now.current;
    const list = history[from];
    if (!d || !list.length) return;
    const back = { ...list.at(-1), id: d.id, ref: d.ref };
    setHistory((h) => ({ ...h, [from]: h[from].slice(0, -1), [to]: [...h[to], d] }));
    apply(back);
  }, [apply, history]);

  const remove = useCallback(async () => {
    const d = now.current;
    if (!d) return;
    clearTimeout(timer.current);
    d.ref.deleted = true;
    if (d.ref.id) await api.del(`/api/guides/${d.ref.id}`);
    open(null);
    saved.current?.();
  }, [open]);

  // the page going away saves what is waiting
  useEffect(() => {
    const leave = () => { if (document.visibilityState === 'hidden') flush(); };
    document.addEventListener('visibilitychange', leave);
    return () => { document.removeEventListener('visibilitychange', leave); flush(); };
  }, [flush]);

  return {
    doc, status, error, open, change, remove, flush,
    undo: history.past.length ? () => travel('past', 'future') : null,
    redo: history.future.length ? () => travel('future', 'past') : null,
  };
}
