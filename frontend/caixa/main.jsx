// Rodada 37: the box's entry (frontend/caixa/index.html; Vite's root for `--mode caixa`). It loads only the box: the
// forge theme and its own styles.
import React from 'react';
import { createRoot } from 'react-dom/client';
import '../src/tema/forja.css';
import '../src/caixa/caixa.css';
import Caixa from '../src/caixa/Caixa.jsx';

createRoot(document.getElementById('root')).render(<React.StrictMode><Caixa /></React.StrictMode>);
