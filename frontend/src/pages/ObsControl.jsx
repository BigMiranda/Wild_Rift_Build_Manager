import { useEffect } from 'react';
import { api, asset } from '../api.js';

/** How often the app is told that OBS is there (ms). */
const PULSE = 5000;

/**
 * `#/obs/controle`: a tiny see-through page inside OBS (docs/ao-vivo-estudio.md). It tells the app whether OBS is live and
 * recording and which scene is on air, and starts or stops a recording or changes the scene when the app asks. It never starts
 * nor ends the live, and nothing else of the web is ever loaded in it.
 */
export default function ObsControl() {
  useEffect(() => {
    document.documentElement.classList.add('obs');
    const obs = window.obsstudio;
    if (!obs) return undefined;
    const now = { aoVivo: false, gravando: false, desde: 0, controla: false, cena: null, cenas: [] };
    const tell = () => api.post('/api/aovivo/obs', now).catch(() => {});
    const set = (patch) => { Object.assign(now, patch); tell(); };
    const events = {
      obsStreamingStarted: () => set({ aoVivo: true }),
      obsStreamingStopped: () => set({ aoVivo: false }),
      obsRecordingStarted: () => set({ gravando: true, desde: Date.now() }),
      obsRecordingStopped: () => set({ gravando: false, desde: 0 }),
      obsSceneChanged: (e) => { if (e.detail?.name) set({ cena: e.detail.name }); },
    };
    Object.entries(events).forEach(([k, f]) => window.addEventListener(k, f));
    const look = () => {
      obs.getScenes?.((all) => { if (Array.isArray(all)) now.cenas = all; });
      obs.getCurrentScene?.((s) => { now.cena = s?.name ?? null; });
      obs.getControlLevel?.((level) => { now.controla = level >= 5; });
      obs.getStatus?.((s) => { if (s) set({ aoVivo: !!s.streaming, gravando: !!s.recording, desde: s.recording ? now.desde : 0 }); else tell(); });
    };
    look();
    const timer = setInterval(look, PULSE);
    const orders = new EventSource(asset('/api/aovivo/obs/ordens'));
    orders.onmessage = (e) => {
      const { ordem, nome } = JSON.parse(e.data);
      if (ordem === 'gravar' && !now.gravando) obs.startRecording?.();
      if (ordem === 'parar' && now.gravando) obs.stopRecording?.();
      if (ordem === 'cena') obs.setCurrentScene?.(nome);
    };
    return () => {
      clearInterval(timer);
      orders.close();
      Object.entries(events).forEach(([k, f]) => window.removeEventListener(k, f));
    };
  }, []);
  return null;
}
