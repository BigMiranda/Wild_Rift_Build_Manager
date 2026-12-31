import { useCallback, useEffect, useState } from 'react';
import { api, asset } from '../api.js';
import { t } from '../i18n.js';
import { plays } from '../obsStudio.js';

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
      <span role="status" className={why ? 'se-warn' : 'muted'}>{why ?? t(!obs.ligado ? 'rec.noObs' : !obs.controla ? 'rec.noPower' : rec.gravando ? 'rec.now' : obs.gravando ? 'rec.yours' : obs.aoVivo ? 'rec.live' : 'rec.ready')}</span>
      {videos.length > 0 && (
        <select value={open ?? ''} aria-label={t('rec.videos')} onChange={(e) => setOpen(Number(e.target.value) || null)}>
          <option value="">{t('rec.videosN', { n: videos.length })}</option>
          {videos.map((v) => <option key={v.id} value={v.id}>{v.nome}</option>)}
        </select>
      )}
      {(!obs.controla || rec.ligado) && <Folder rec={rec} setRec={setRec} />}
      {!obs.controla && <ObsSteps />}
      {open && <video className="se-video" key={open} src={asset(`/api/aovivo/gravacoes/${open}/video`)} controls autoPlay />}
    </div>
  );
}

/** Where the videos go: OBS's own folder, read by the app; asked only when it is not known. */
function Folder({ rec, setRec }) {
  const [text, setText] = useState('');
  if (rec.pasta) return <span className="small muted">{t('rec.folder', { folder: rec.pasta })}{!plays(rec.formato) && ` ${t('studio.format', { f: rec.formato })}`}</span>;
  return (
    <form className="se-row" onSubmit={(e) => { e.preventDefault(); setRec({ pasta: text }); }}>
      <input value={text} placeholder="C:\Users\...\Videos" aria-label={t('rec.folderAsk')} onChange={(e) => setText(e.target.value)} />
      <button type="submit" disabled={!text.trim()}>{t('rec.folderAsk')}</button>
    </form>
  );
}

/** Once, by hand in OBS and with no password: the small page that lets the app record and change scenes. */
export function ObsSteps() {
  const [copied, setCopied] = useState(false);
  const address = `${window.location.origin}${window.location.pathname}#/obs/controle`;
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(address);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch { /* no clipboard: the address is on the screen */ }
  };
  return (
    <details className="se-obs-steps">
      <summary>{t('ctl.title')}</summary>
      <ol className="se-steps small">
        <li>{t('ctl.1')}</li>
        <li>{t('ctl.2')} <code>{address}</code> <button type="button" onClick={copy}>{t(copied ? 'plan.obs.copied' : 'plan.obs.copy')}</button></li>
        <li>{t('ctl.3')}</li>
        <li>{t('ctl.4')}</li>
      </ol>
      <p className="small muted">{t('ctl.why')}</p>
    </details>
  );
}
