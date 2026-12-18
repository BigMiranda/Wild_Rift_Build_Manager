import { makeHash, navigate, navigateFrom, wantsNewTab } from '../router.js';

/**
 * A route as a real link: Ctrl / middle click (or "open in a new tab") opens it in another tab and leaves this one where
 * it is; a plain click goes there here, with "← voltar: <back>" when `back` is given, and the page that was left keeps
 * its scroll (router.js › followScroll). `onGo` runs before a plain click leaves (closing a drawer...).
 */
export default function RouteLink({ to, params, back, onGo, className = 'link', title, children }) {
  const click = (e) => {
    e.stopPropagation();
    if (wantsNewTab(e)) return;
    e.preventDefault();
    onGo?.();
    if (back) navigateFrom(to, params, back);
    else navigate(to, params);
  };
  return <a href={makeHash(to, params)} className={className} title={title} onClick={click} onAuxClick={(e) => e.stopPropagation()}>{children}</a>;
}
