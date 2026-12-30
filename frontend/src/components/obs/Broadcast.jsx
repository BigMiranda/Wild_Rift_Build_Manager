import { useEffect, useState } from 'react';
import { api } from '../../api.js';
import { t } from '../../i18n.js';
import { stageOf } from '../../liveGame.js';
import { countdown, DRAFT_STYLES, FAVORITES, onAir, PAUSE_MAX, SCREENS } from '../../obsScene.js';
import { ChampionChoice } from './SceneEditor.jsx';
import { useSecondsLeft } from './OffAir.jsx';
import './sceneEditor.css';

/**
 * What is on air in the one OBS page, at hand in the whole Ao vivo (the list and any match): the match, the draft, out of
 * a match or a pause, each with its few options. It belongs to the stream, not to a match: opening and closing matches
 * leaves it as it is.
 */
export default function Broadcast({ sc, game, live }) {
  const { scene, change, air, elos, mine, error } = sc;
  if (!scene) return error ? <p className="notice error">{error}</p> : null;
  const { ar } = scene;
  const set = (key, patch) => change((s) => ({ [key]: { ...s[key], ...patch } }));
  const pause = (minutes) => {
    set('pausa', { minutos: minutes });
    air({ tela: 'pausa', ate: Date.now() + minutes * 60000, antes: ar.tela === 'pausa' ? ar.antes : ar.tela });
  };
  const go = (k) => {
    if (k === 'pausa') { if (ar.tela !== 'pausa') pause(scene.pausa.minutos); } else air({ tela: k });
  };
  const drawn = onAir(scene, game && stageOf(game), live?.reader);
  const camera = scene.livres.some((a) => a.on) && (
    <label><input type="checkbox" checked={!!scene[drawn]?.camera} onChange={(e) => set(drawn, { camera: e.target.checked })} /> {t('air.camera')}</label>
  );
  const account = elos.find((x) => x.conta === scene.fora.conta) ?? elos[0];
  return (
    <section className={`se-air${scene.oculta ? '' : ' on-air'}`} aria-label={t('air.title')}>
      <div className="se-air-main">
        <strong>{t('air.title')}</strong>
        <span className="se-seg" role="group" aria-label={t('air.title')}>
          {SCREENS.map((k) => <button key={k} type="button" className={ar.tela === k ? 'on' : ''} aria-pressed={ar.tela === k} title={t(`air.${k}Help`)} onClick={() => go(k)}>{t(`air.${k}`)}</button>)}
        </span>
        <button type="button" className={scene.oculta ? '' : 'active'} aria-pressed={!scene.oculta} onClick={() => change({ oculta: !scene.oculta })}>{t(scene.oculta ? 'plan.obs.off' : 'plan.obs.on')}</button>
      </div>
      <div className="se-air-more">
        {ar.tela === 'auto' && <span>{t('air.now')} <b>{t(`air.${drawn}`)}</b></span>}
        {drawn === 'draft' && (
          <span className="se-seg" role="group" aria-label={t('camp.style')}>
            {DRAFT_STYLES.map((k) => <button key={k} type="button" className={scene.draft.estilo === k ? 'on' : ''} aria-pressed={scene.draft.estilo === k} title={t(`camp.s.${k}Help`)} onClick={() => set('draft', { estilo: k })}>{t(`camp.s.${k}`)}</button>)}
          </span>
        )}
        {drawn === 'draft' && <label title={t('air.loadingHelp')}><input type="checkbox" checked={scene.draft.carregamento} onChange={(e) => set('draft', { carregamento: e.target.checked })} /> {t('air.loading')}</label>}
        {(drawn === 'draft' || drawn === 'analise') && camera}
        {drawn === 'fora' && (
          <>
            <label className="se-queue"><input type="checkbox" checked={ar.fila} onChange={(e) => air({ fila: e.target.checked })} /> {t('air.queueing')}</label>
            {elos.length > 1 && (
              <select value={scene.fora.conta ?? ''} aria-label={t('air.account')} onChange={(e) => set('fora', { conta: e.target.value || null })}>
                <option value="">{t('air.accountLast', { name: elos[0].conta })}</option>
                {elos.map((x) => <option key={x.conta} value={x.conta}>{x.conta}</option>)}
              </select>
            )}
            {mine.length > 0 && (
              <>
                <select value={scene.fora.favoritos} aria-label={t('air.fav.show')} onChange={(e) => set('fora', { favoritos: e.target.value })}>
                  {FAVORITES.map((k) => <option key={k} value={k}>{t(`air.fav.${k}`)}</option>)}
                </select>
                {scene.fora.favoritos !== 'nao' && <ChampionChoice mine={mine} value={scene.fora.campeao} onChange={(campeao) => set('fora', { campeao })} />}
              </>
            )}
            <span className="muted">{account ? t('air.from', { when: whenOf(account.coletado_em) }) : t('air.noRank')}{!scene.build.on && ` ${t('air.needsBar')}`}</span>
          </>
        )}
        {ar.tela === 'pausa' && <PauseFields {...{ scene, air, set, pause, camera }} />}
      </div>
      {live && <PhoneReader {...live} />}
      {error && <p className="notice error">{error}</p>}
    </section>
  );
}

/** The phone's reader (docs/ao-vivo-celular.md): on or off, and what it sees now. */
function PhoneReader({ reader, turn, error }) {
  const on = !!reader?.ligado;
  return (
    <div className="se-air-phone">
      <button type="button" className={on ? 'active' : ''} aria-pressed={on} title={t('phone.help')} onClick={() => turn(!on)}>{t(on ? 'phone.on' : 'phone.off')}</button>
      <span role="status" className={reader?.aviso ? 'se-warn' : 'muted'}>
        {reader?.aviso ?? (on ? t(`phone.s.${reader.etapa ?? 'olhando'}`, { n: reader.runas }) : t('phone.idle'))}
        {on && !reader.aviso && reader.fonte && ` ${t(`phone.f.${reader.fonte}`)}`}
      </span>
      {error && <span className="se-warn">{error}</span>}
      <Mirror />
    </div>
  );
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

const whenOf = (iso) => `${iso.slice(8, 10)}/${iso.slice(5, 7)} ${iso.slice(11, 16)}`;

function PauseFields({ scene, air, set, pause, camera }) {
  const { ar, pausa } = scene;
  const left = useSecondsLeft(ar.ate);
  return (
    <>
      <output className="se-left">{left > 0 ? countdown(left) : t('air.backNow')}</output>
      <button type="button" className="primary" onClick={() => air({ tela: ar.antes, ate: null })}>{t('air.back')}</button>
      <span className="se-seg" role="group" aria-label={t('air.restart')}>
        {[5, 10, 15].map((n) => <button key={n} type="button" title={t('air.restart')} onClick={() => pause(n)}>{t('air.min', { n })}</button>)}
      </span>
      <form className="se-min" onSubmit={(e) => { e.preventDefault(); const n = Number(e.currentTarget.elements.min.value); if (n >= 1) pause(Math.min(PAUSE_MAX, Math.round(n))); }}>
        <input key={pausa.minutos} name="min" type="number" min="1" max={PAUSE_MAX} defaultValue={pausa.minutos} aria-label={t('air.minutes')} />
        <button type="submit">{t('air.restartShort')}</button>
      </form>
      <button type="button" onClick={() => air({ ate: Math.max(Date.now(), ar.ate ?? 0) + 60000 })}>{t('air.more')}</button>
      <input className="se-text" value={pausa.frase} maxLength={60} placeholder={t('air.pauseText')} aria-label={t('air.pauseTextLabel')} onChange={(e) => set('pausa', { frase: e.target.value })} />
      {camera}
    </>
  );
}
