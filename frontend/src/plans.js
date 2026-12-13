import { useEffect, useState } from 'react';
import { api } from './api.js';

let cache = null;
let pending = null;

/** Rodada 28: the game plans of the seed (planos_7_3h.yml, EST), fetched once (none in the public version). */
export function usePlans() {
  const [plans, setPlans] = useState(cache ?? []);
  useEffect(() => {
    if (cache) return undefined;
    let live = true;
    pending = pending ?? api.get('/api/estilos/planos').then((p) => { cache = p ?? []; return cache; }).catch(() => { cache = []; return cache; });
    pending.then((p) => { if (live) setPlans(p); });
    return () => { live = false; };
  }, []);
  return plans;
}

/** A plan's name in the interface's language. */
export const planName = (p, lang) => (lang === 'en' ? p.nome_en ?? p.nome : p.nome);
