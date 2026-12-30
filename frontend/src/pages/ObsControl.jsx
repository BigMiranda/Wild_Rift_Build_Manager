import { useEffect } from 'react';
import { api, asset } from '../api.js';

/** How often the app is told that OBS is there (ms). */
const PULSE = 5000;

/**
 * `#/obs/controle`: a tiny see-through page inside OBS (docs/ao-vivo-estudio.md). It tells the app whether OBS is live and
 * recording, and starts or stops a recording when the app asks. It never starts nor ends the live, and nothing else of the
 * web is ever loaded in it.
 */
export default function ObsControl() {
  useEffect(() => {
    document.documentElement.classList.add('obs');
    const obs = window.obsstudio;
    if (!obs) return undefined;
    const now = { aoVivo: false, gravando: false, desde: 0, controla: false };
    const tell = () => api.post('/api/aovivo/obs', now).catch(() => {});
    const set = (patch) => { Object.assign(now, patch); tell(); };
    const events = {
      obsStreamingStarted: () => set({ aoVivo: true }),
      obsStreamingStopped: () => set({ aoVivo: false }),
      obsRecordingStarted: () => set({ gravando: true, desde: Date.now() }),
      obsRecordingStopped: () => set({ gravando: false, desde: 0 }),
    };
    Object.entries(events).forEach(([k, f]) => window.addEventListener(k, f));
    const look = () => {
      obs.getControlLevel?.((level) => { now.controla = level >= 5; });
      obs.getStatus?.((s) => { if (s) set({ aoVivo: !!s.streaming, gravando: !!s.recording, desde: s.recording ? now.desde : 0 }); else tell(); });
    };
    look();
    const timer = setInterval(look, PULSE);
    const orders = new EventSource(asset('/api/aovivo/obs/ordens'));
    orders.onmessage = (e) => {
      const { ordem } = JSON.parse(e.data);
      if (ordem === 'gravar' && !now.gravando) obs.startRecording?.();
      if (ordem === 'parar' && now.gravando) obs.stopRecording?.();
    };
    return () => {
      clearInterval(timer);
      orders.close();
      Object.entries(events).forEach(([k, f]) => window.removeEventListener(k, f));
    };
  }, []);
  return null;
}
