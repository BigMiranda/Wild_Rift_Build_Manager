import { useEffect, useRef, useState } from 'react';
import { api } from './api.js';

/**
 * What the OBS pages are drawn from (`/api/draft/obs`), followed by the Ao vivo screen while the phone's reader is on: it
 * writes the match, and the screen shows it as it comes. Off = asked now and then, as another screen may turn it on.
 * Returns { data (the last answer), reader (its state), turn(on), error, again() }.
 */
export function useReader(on = true) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [round, setRound] = useState(0);
  const version = useRef(null);
  const reading = !!data?.leitor?.ligado;
  useEffect(() => {
    if (!on) return undefined;
    let live = true;
    let timer = null;
    const ask = async () => {
      try {
        const d = await api.get(`/api/draft/obs${version.current ? `?desde=${encodeURIComponent(version.current)}` : ''}`);
        if (!live) return;
        if (d.versao !== version.current) {
          version.current = d.versao;
          setData(d);
        }
      } catch { /* the app is down: asked again */ }
      if (live) timer = setTimeout(ask, reading ? 1000 : 5000);
    };
    ask();
    return () => { live = false; clearTimeout(timer); };
  }, [on, reading, round]);
  const turn = async (want) => {
    setError(null);
    try {
      await api.post(`/api/draft/leitor?ligado=${want}`, {});
      setRound((x) => x + 1);
    } catch (e) {
      setError(e.message);
    }
  };
  return { data, reader: data?.leitor ?? null, turn, error, again: () => setRound((x) => x + 1) };
}
