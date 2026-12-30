import { useCallback, useEffect, useState } from 'react';
import { api, asset } from '../api.js';
import { t } from '../i18n.js';

/** OBS and the recordings, asked now and then: { obs, rec, setRec(patch), error }. */
export function useStudio(every = 3000) {
  const [obs, setObs] = useState(null);
  const [rec, setRecState] = useState(null);
  const [error, setError] = useState(null);
  const ask = useCallback(() => {
    api.get('/api/aovivo/obs').then(setObs).catch(() => {});
    api.get('/api/aovivo/gravacoes').then(setRecState).catch(() => {});
  }, []);
  useEffect(() => {
    ask();
    const timer = setInterval(ask, every);
    return () => clearInterval(timer);
  }, [ask, every]);
  const setRec = (patch) => api.post('/api/aovivo/gravacoes', patch).then((s) => { setRecState(s); setError(null); }).catch((e) => setError(e.message));
  return { obs, rec, setRec, error };
}

/** What OBS is doing, the switch that records each match, and the videos already made. */
export default function Studio() {
  const { obs, rec, setRec, error } = useStudio();
  const [open, setOpen] = useState(null);
  if (!obs || !rec) return null;
  const videos = rec.videos.filter((v) => v.existe);
  const why = error ?? rec.aviso;
  return (
    <div className="se-air-phone">
      <button type="button" className={rec.ligado ? 'active' : ''} aria-pressed={rec.ligado} title={t('rec.help')} onClick={() => setRec({ ligado: !rec.ligado })}>{t(rec.ligado ? 'rec.on' : 'rec.off')}</button>
      <span role="status" className={why ? 'se-warn' : 'muted'}>{why ?? t(!obs.ligado ? 'rec.noObs' : rec.gravando ? 'rec.now' : obs.gravando ? 'rec.yours' : obs.aoVivo ? 'rec.live' : 'rec.ready')}</span>
      {videos.length > 0 && (
        <select value={open ?? ''} aria-label={t('rec.videos')} onChange={(e) => setOpen(Number(e.target.value) || null)}>
          <option value="">{t('rec.videosN', { n: videos.length })}</option>
          {videos.map((v) => <option key={v.id} value={v.id}>{v.nome}</option>)}
        </select>
      )}
      {open && <video className="se-video" key={open} src={asset(`/api/aovivo/gravacoes/${open}/video`)} controls autoPlay />}
    </div>
  );
}
