import { useEffect, useRef, useState } from 'react';
import { asset } from '../api.js';
import { mmss } from '../format.js';
import { t } from '../i18n.js';
import { eventsOf, momentsOf, curveOf } from '../matchAnalysis.js';
import { clipsOf, LASTS, startOf, videoOf } from '../replays.js';
import { useStudio } from './Studio.jsx';

/**
 * A piece of the match's video over the analysis, the same in the app and on the stream: `clip` = { id (video), de (its
 * second), n (each click another) }. It leaves by itself at its end.
 */
export function Clip({ clip, box, muted, onEnd }) {
  const v = useRef(null);
  const end = useRef(onEnd);
  end.current = onEnd;
  const [bad, setBad] = useState(false);
  useEffect(() => {
    setBad(false);
    const el = v.current;
    el.currentTime = clip.de;
    el.play().catch(() => {});
    const timer = setInterval(() => { if (el.currentTime >= clip.de + LASTS || el.ended) end.current(); }, 200);
    return () => clearInterval(timer);
  }, [clip.id, clip.n]); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <div className="ob-replay" style={{ left: box.x, top: box.y, width: box.w, height: box.h }}>
      <video ref={v} src={asset(`/api/aovivo/gravacoes/${clip.id}/video`)} muted={muted} preload="auto" onError={() => setBad(true)} />
      <strong style={{ fontSize: box.h * 0.035 }}>{t(bad ? 'rep.bad' : 'rep.on')}</strong>
    </div>
  );
}

/** The buttons under the analysis, one for each moment the video has. */
export default function Replays({ analise, now, onPlay }) {
  const { rec } = useStudio(5000);
  const video = videoOf(rec?.videos, analise.jogo.id);
  if (!video) return null;
  const p = analise.jogo.progress;
  const clips = clipsOf(eventsOf(p), momentsOf(curveOf(p, analise.real).gold, analise.real?.venceu ?? p?.venceu ?? null)).map((c) => ({ ...c, de: startOf(video, c.t) })).filter((c) => c.de != null);
  return (
    <div className="an-app-collect" role="group" aria-label={t('rep.title')}>
      <strong>{t('rep.title')}</strong>
      {clips.map((c) => <button key={`${c.k}${c.t}`} type="button" onClick={() => onPlay({ id: video.id, de: c.de, n: Date.now() })}>{mmss(c.t / 60)} {t(`rep.${c.k}`, c.vars)}</button>)}
      {now && <button type="button" className="primary" onClick={() => onPlay(null)}>{t('rep.stop')}</button>}
      {!clips.length && <span className="small muted">{t(video.zero == null ? 'rep.noClock' : 'rep.none')}</span>}
    </div>
  );
}
