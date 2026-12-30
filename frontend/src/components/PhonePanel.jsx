import { useCallback, useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import PhoneScreen from './PhoneScreen.jsx';

const QUALITIES = ['leve', 'normal', 'alta'];

/** The phone's state, asked now and then; `set(patch)` turns it on or off or changes how it comes. */
export function usePhone() {
  const [state, setState] = useState(null);
  const quick = state?.ligado && state.etapa !== 'aberto';
  const ask = useCallback(() => api.get('/api/aovivo/tela').then(setState).catch(() => {}), []);
  useEffect(() => {
    ask();
    const timer = setInterval(ask, quick ? 700 : 2500);
    return () => clearInterval(timer);
  }, [ask, quick]);
  const set = (patch) => api.post('/api/aovivo/tela', patch).then(setState).catch((e) => setState((s) => ({ ...s, aviso: e.message })));
  return { state, set };
}

/** scrcpy kept open by the app: it comes back by itself when the cable slips. */
function Mirror() {
  const [state, setState] = useState(null);
  const on = !!state?.ligado;
  useEffect(() => {
    let live = true;
    const ask = () => api.get('/api/draft/espelho').then((s) => live && setState(s)).catch(() => {});
    ask();
    const timer = setInterval(ask, on ? 3000 : 15000);
    return () => { live = false; clearInterval(timer); };
  }, [on]);
  const turn = () => api.post(`/api/draft/espelho?ligado=${!on}`, {}).then(setState).catch((e) => setState({ aviso: e.message }));
  return (
    <>
      <button type="button" className={on ? 'active' : ''} aria-pressed={on} title={t('mirror.help')} onClick={turn}>{t(on ? 'mirror.on' : 'mirror.off')}</button>
      {(state?.aviso || on) && <span role="status" className={state.aviso ? 'se-warn' : 'muted'}>{state.aviso ?? t(`mirror.s.${state.etapa}`)}{on && state.voltas > 0 && ` ${t('mirror.back', { n: state.voltas })}`}</span>}
    </>
  );
}

const heard = () => { const v = Number(localStorage.getItem('fone.volume') ?? 0.8); return v >= 0 && v <= 1 ? v : 0.8; };

/**
 * The phone's screen with the user's hand on it, in the app (docs/ao-vivo-estudio.md): on and off, how it comes, how loud,
 * and in a window of its own (`alone` = this is that window; `folded` = the picture may be put away).
 */
export default function PhonePanel({ alone = false, folded = false }) {
  const { state, set } = usePhone();
  const [volume, setVolume] = useState(heard);
  const [shown, setShown] = useState(!folded || localStorage.getItem('fone.visivel') !== 'nao');
  const show = (v) => { setShown(v); localStorage.setItem('fone.visivel', v ? 'sim' : 'nao'); };
  if (!state) return null;
  const on = state.ligado;
  const open = state.etapa === 'aberto';
  const loud = (v) => { setVolume(v); localStorage.setItem('fone.volume', v); };
  const press = (qual) => api.post('/api/aovivo/tela/botao', { qual }).catch(() => {});
  return (
    <section className={`fone${alone ? ' so' : ''}`} aria-label={t('fone.title')}>
      <header>
        <button type="button" className={on ? 'active' : 'primary'} aria-pressed={on} onClick={() => set({ ligado: !on })}>{t(on ? 'fone.on' : 'fone.off')}</button>
        <span role="status" className={state.aviso ? 'se-warn' : 'muted'}>{state.aviso ?? (on ? t(`fone.s.${state.etapa}`) : t('fone.idle'))}{on && state.voltas > 0 && ` ${t('mirror.back', { n: state.voltas })}`}</span>
        {open && (
          <>
            {state.som && <label>{t('fone.volume')} <input type="range" min="0" max="1" step="0.05" value={volume} onChange={(e) => loud(Number(e.target.value))} /></label>}
            <button type="button" title={t('fone.backHelp')} onClick={() => press('voltar')}>{t('fone.back')}</button>
            <button type="button" title={t('fone.darkHelp')} onClick={() => press('apagar')}>{t('fone.dark')}</button>
            <button type="button" onClick={() => press('acender')}>{t('fone.light')}</button>
          </>
        )}
        {folded && open && <button type="button" aria-expanded={shown} onClick={() => show(!shown)}>{t(shown ? 'fone.hide' : 'fone.show')}</button>}
        {!alone && on && <button type="button" onClick={() => window.open(`${window.location.pathname}#/celular`, 'forja-celular', 'popup,width=1280,height=660')}>{t('fone.window')}</button>}
      </header>
      {/* hidden, it goes on playing the sound and drawing for the reader */}
      {open && <PhoneScreen hand={shown} volume={state.som ? volume : null} className={shown ? '' : 'fora'} label={t('fone.title')} />}
      <details>
        <summary>{t('fone.how')}</summary>
        <div className="fone-como">
          <label>{t('fone.quality')} <select value={state.qualidade} onChange={(e) => set({ qualidade: e.target.value })}>{QUALITIES.map((k) => <option key={k} value={k}>{t(`fone.q.${k}`)}</option>)}</select></label>
          <label><input type="checkbox" checked={state.som} onChange={(e) => set({ som: e.target.checked })} /> {t('fone.sound')}</label>
          {state.som && <label title={t('fone.bothHelp')}><input type="checkbox" checked={state.somNoCelular} onChange={(e) => set({ somNoCelular: e.target.checked })} /> {t('fone.both')}</label>}
          <label><input type="checkbox" checked={state.comLive} onChange={(e) => set({ comLive: e.target.checked })} /> {t('fone.withLive')}</label>
          {!on && <Mirror />}
        </div>
      </details>
    </section>
  );
}
