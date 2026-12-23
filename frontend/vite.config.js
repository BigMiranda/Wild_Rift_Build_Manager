import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import path from 'path';
import { fileURLToPath } from 'url';

const here = path.dirname(fileURLToPath(import.meta.url));

export default defineConfig(({ mode }) => {
  // The site (Rodada 37; one page since docs/reconstrucao.md): frontend/caixa/index.html runs the app in box mode over
  // the exported files. Relative paths, so it works in any folder of GitHub Pages; routes by hash.
  if (mode === 'caixa') {
    return {
      plugins: [react()],
      root: path.join(here, 'caixa'),
      base: process.env.VITE_BASE || './',
      publicDir: path.join(here, 'public-caixa'),
      // VITE_CAIXA: no server (caixaApi.js); on the dev server a file the export lacks is asked from API_TARGET and
      // listed. app.html only sends an old link on.
      define: { 'import.meta.env.VITE_CAIXA': JSON.stringify('1') },
      server: {
        port: 5178,
        fs: { allow: [path.join(here, '..')] },
        ...(process.env.API_TARGET ? { proxy: { '/api': process.env.API_TARGET } } : {}),
      },
      build: {
        outDir: path.join(here, 'dist-caixa'),
        emptyOutDir: true,
        rollupOptions: { input: { index: path.join(here, 'caixa', 'index.html'), app: path.join(here, 'caixa', 'app.html') } },
      },
    };
  }
  return {
    plugins: [react()],
    // The static site (Rodada 11.b) is served from a folder of GitHub Pages (/<repo>/): relative paths by default, or
    // the folder given in VITE_BASE ("/meu-repo/").
    base: mode === 'estatico' ? (process.env.VITE_BASE || './') : '/',
    server: {
      port: 5173,
      // API_TARGET points a second dev server at another backend (e.g. a copy of the database on another port).
      proxy: { '/api': process.env.API_TARGET ?? 'http://localhost:8080' },
      // the help screen reads docs/vocabulario-de-jogo.md (Rodada 28) with a ?raw import from outside the frontend
      fs: { allow: ['..'] },
    },
    build: mode === 'estatico'
      // the page only; tools/publicar_site.py puts it next to the generated api/ in site-publico/
      ? { outDir: 'dist-estatico', emptyOutDir: true }
      // `npm run build` drops the SPA into the backend so a single `mvnw spring-boot:run` serves everything.
      : { outDir: '../backend/src/main/resources/static', emptyOutDir: true },
  };
});
