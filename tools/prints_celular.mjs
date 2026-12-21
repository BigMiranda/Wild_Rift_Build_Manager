// Prints at a phone's width (the headless window does not go below ~500 px): Edge or Chrome already installed, driven
// by its DevTools protocol (Node 18+'s WebSocket), with Emulation.setDeviceMetricsOverride.
//
//   node tools/prints_celular.mjs <pasta> <largura>x<altura> nome=url [nome=url ...]
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const NAVEGADORES = ['C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', 'C:/Program Files/Google/Chrome/Application/chrome.exe'];
const [pasta, tamanho, ...pares] = process.argv.slice(2);
const [w, h] = tamanho.split('x').map(Number);
fs.mkdirSync(pasta, { recursive: true });
const nav = NAVEGADORES.find((n) => fs.existsSync(n));
const perfil = fs.mkdtempSync(path.join(os.tmpdir(), 'prints-cel-'));
const porta = 9300 + Math.floor(Math.random() * 400);
const proc = spawn(nav, ['--headless=new', '--disable-gpu', '--hide-scrollbars', `--user-data-dir=${perfil}`,
  `--remote-debugging-port=${porta}`, '--window-size=800,1000', 'about:blank'], { stdio: 'ignore' });
const espera = (ms) => new Promise((r) => setTimeout(r, ms));

async function alvo() {
  for (let i = 0; i < 50; i++) {
    try {
      const lista = await (await fetch(`http://127.0.0.1:${porta}/json`)).json();
      const pagina = lista.find((t) => t.type === 'page');
      if (pagina) return pagina.webSocketDebuggerUrl;
    } catch { /* not up yet */ }
    await espera(200);
  }
  throw new Error('o navegador não abriu');
}

try {
  const ws = new WebSocket(await alvo());
  await new Promise((r) => ws.addEventListener('open', r, { once: true }));
  let seq = 0;
  const pendentes = new Map();
  ws.addEventListener('message', (ev) => {
    const m = JSON.parse(ev.data);
    if (m.id && pendentes.has(m.id)) { pendentes.get(m.id)(m); pendentes.delete(m.id); }
  });
  const cmd = (method, params = {}) => new Promise((r) => { const id = ++seq; pendentes.set(id, r); ws.send(JSON.stringify({ id, method, params })); });
  await cmd('Page.enable');
  await cmd('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 1, mobile: true });
  await cmd('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 });
  for (const par of pares) {
    const i = par.indexOf('=');
    const nome = par.slice(0, i);
    const url = par.slice(i + 1);
    await cmd('Page.navigate', { url: 'about:blank' });
    await cmd('Page.navigate', { url });
    await espera(3500);
    const r = await cmd('Page.captureScreenshot', { format: 'png', clip: { x: 0, y: 0, width: w, height: h, scale: 1 } });
    fs.writeFileSync(path.join(pasta, `${nome}.png`), Buffer.from(r.result.data, 'base64'));
    console.log(nome, 'ok');
  }
  ws.close();
} finally {
  proc.kill();
}
