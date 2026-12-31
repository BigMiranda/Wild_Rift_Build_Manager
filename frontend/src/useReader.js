import { useEffect, useRef, useState } from 'react';
import { api } from './api.js';

/**
 * What the OBS pages are drawn from (`/api/draft/obs`), followed by the Ao vivo screen while the phone's reader is on: it
 * writes the match, and the screen shows it as it comes. Off = asked now and then, as another screen may turn it on.
 * Returns { data (the last answer), reader (its state), turn(on), look(match id or null: the analysis), error, again() }.
 */
export function useReader(on = true) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [round, setRound] = useState(0);
  const version = useRef(null);
  const l = data?.leitor;
  const reading = !!(l?.ligado || l?.coletando || l?.analise != null);
  const every = l?.etapa === 'partida' ? 350 : reading ? 1000 : 5000;     // in a match a purchase is heard as it happens, as on the page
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
      if (live) timer = setTimeout(ask, every);
    };
    ask();
    return () => { live = false; clearTimeout(timer); };
  }, [on, every, round]);
  const turn = async (want) => {
    setError(null);
    try {
      await api.post(`/api/draft/leitor?ligado=${want}`, {});
      setRound((x) => x + 1);
    } catch (e) {
      setError(e.message);
    }
  };
  const look = async (id) => {
    await api.post(`/api/draft/analise${id == null ? '' : `?jogo=${id}`}`, {});
    setRound((x) => x + 1);
  };
  return { data, reader: data?.leitor ?? null, turn, look, error, again: () => setRound((x) => x + 1) };
}
