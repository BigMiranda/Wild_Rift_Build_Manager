/**
 * The mouse as a small hammer over the whole app and the site (docs/ao-vivo-obs.md, "O martelo no site todo"), pure: the
 * pictures of the pointer and what the user can choose. The pointer is the browser's own cursor with a hammer drawn on
 * it, so it never falls behind the hand; `components/SiteHammer.jsx` adds the tap, the sparks and the lava.
 */
export const MOUSE = ['som', 'mudo', 'nao'];
export const mouseOf = (saved) => (MOUSE.includes(saved) ? saved : 'som');

/** Where nothing is hammered: the analysis has the stream's own hammer, and on the phone's screen a click is a touch of the game. */
export const QUIET = '.an-app-stage, .fone-tela';

const SIZE = 32;
/** The point that clicks: the face of the hammer's head, in the picture's own px. */
const TIP = [2, 11];

/** A CSS cursor: `hot` = over something to click, its head glows; `up` = raised, while the button is held. */
export function hammerCursor({ hot = false, up = false, or = 'auto' } = {}) {
  const head = hot ? '#F7CB73' : '#EDE4DA';
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${SIZE}" height="${SIZE}" viewBox="0 0 60 60"><g stroke="#1A1412" stroke-width="2.5" stroke-linejoin="round"${up ? ' transform="rotate(24 54 56)"' : ''}>`
    + `<path fill="#E8742A" d="M20 26l5-5 32 31a4 4 0 0 1-6 6z"/><path fill="${head}" d="M2 20L20 2l14 12-9 4-8 9-3 8z"/></g></svg>`;
  return `url("data:image/svg+xml,${encodeURIComponent(svg)}") ${TIP[0]} ${TIP[1]}, ${or}`;
}
