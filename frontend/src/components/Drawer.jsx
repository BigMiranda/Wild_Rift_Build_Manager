import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { t } from '../i18n.js';
import { navigate } from '../router.js';

/**
 * The side drawer (Rodada 8, parte 3): another sub tab's content over the screen, without leaving it. It never changes
 * the screen below, closes with Esc or ×, and "abrir como aba" takes the content to its full tab.
 *
 * `open({ title, render, path, params })`: `render()` gives the content, `path` the tab it comes from (optional).
 * `push(panel)` opens one over the current, and "← voltar" goes back to it (an item's sheet from an explanation).
 */
const DrawerContext = createContext({ open: () => {}, push: () => {}, close: () => {} });
export const useDrawer = () => useContext(DrawerContext);

export function DrawerProvider({ children }) {
  const [stack, setStack] = useState([]);
  const panel = stack.length ? stack[stack.length - 1] : null;
  const open = useCallback((p) => setStack([p]), []);
  const push = useCallback((p) => setStack((s) => [...s, p]), []);
  const back = useCallback(() => setStack((s) => s.slice(0, -1)), []);
  const close = useCallback(() => setStack([]), []);
  useEffect(() => {
    if (!panel) return undefined;
    const onKey = (e) => { if (e.key === 'Escape') setStack([]); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [panel]);
  return (
    <DrawerContext.Provider value={{ open, push, close, panel }}>
      {children}
      {panel && (
        <>
          <div className="drawer-scrim" onClick={close} aria-hidden="true" />
          <aside className="drawer" role="dialog" aria-modal="false" aria-label={panel.title}>
            <header className="drawer-head">
              {stack.length > 1 && <button className="link" onClick={back}>{t('drawer.back')}</button>}
              <h3>{panel.title}</h3>
              {panel.path && (
                <button className="link" onClick={() => { navigate(panel.path, panel.params); close(); }}>{t('drawer.asTab')}</button>
              )}
              <button className="icon" onClick={close} aria-label={t('close')} title={t('drawer.closeHint')}>✕</button>
            </header>
            <div className="drawer-body">{panel.render()}</div>
          </aside>
        </>
      )}
    </DrawerContext.Provider>
  );
}
