/**
 * The public version (Rodada 11): built with `VITE_PUBLIC=1` (`npm run build:publico`). No admin, no training, no heavy
 * calculations; the visitor's builds live in the browser (localStore.js). The local app leaves it off.
 */
export const PUBLIC = import.meta.env.VITE_PUBLIC === '1' || import.meta.env.VITE_CAIXA === '1';

/**
 * The static site (Rodada 11.b): built with `VITE_STATIC=1` (`npm run build:estatico`), served as plain files (GitHub
 * Pages). Every GET reads the JSON the generation script saved (staticPath.js); nothing is calculated.
 */
export const STATIC = import.meta.env.VITE_STATIC === '1';

/**
 * The box running the app's own screens (Rodada 38, part 2): built by `npm run build:caixa` (frontend/caixa/index.html).
 * It is the public version with no server at all: a GET reads the exported file (dados/api/, the static site's names),
 * a calculation runs in the core compiled to WebAssembly (caixa/motor.js), the visitor's builds and guides stay in the
 * browser. PUBLIC is on too: the screens hide what the public version hides.
 */
export const CAIXA = import.meta.env.VITE_CAIXA === '1';

/** Guides are written by the local app and by the box (kept in the browser, localGuides.js); the public version only reads. */
export const GUIDES_EDIT = !PUBLIC || CAIXA;
