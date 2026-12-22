// Rodada 38: the box's page of the app's own screens (frontend/caixa/app.html). The same App.jsx as the local app, in
// box mode (VITE_CAIXA, set by `--mode caixa`): api.js answers from the exported files and the core (caixaApi.js).
import React from 'react';
import { createRoot } from 'react-dom/client';
import '../src/styles.css';
import App from '../src/App.jsx';

createRoot(document.getElementById('root')).render(<React.StrictMode><App /></React.StrictMode>);
