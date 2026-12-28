import React from 'react';
import { createRoot } from 'react-dom/client';
import { PUBLIC, STATIC } from './publicMode.js';
import './styles.css';
import './casca.css';

// The static site (Rodada 11.b) is its own small app: the full app's build never loads it, and the site's never
// loads the full app (the branch Vite does not take is dropped from the bundle).
const root = createRoot(document.getElementById('root'));
const show = (App) => root.render(<React.StrictMode><App /></React.StrictMode>);
if (STATIC) {
  import('./site/StaticApp.jsx').then((m) => show(m.default));
} else if (!PUBLIC && window.location.hash.startsWith('#/obs')) {
  import('./pages/Obs.jsx').then((m) => show(m.default));   // the page OBS shows: no shell, a transparent background
} else {
  import('./App.jsx').then((m) => show(m.default));
}
