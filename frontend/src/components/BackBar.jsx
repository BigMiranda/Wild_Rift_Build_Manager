import { useEffect, useState } from 'react';
import { t } from '../i18n.js';
import { backTarget, clearBack } from '../router.js';

/**
 * Rodada 29, part 7: "← voltar" to the screen a cross-screen link left (the match that opened the Arena, the calibration
 * that opened a match). Shown on any other screen until the user goes back or closes it.
 */
export default function BackBar({ hash }) {
  const [back, setBack] = useState(backTarget);
  useEffect(() => {
    const on = () => setBack(backTarget());
    window.addEventListener('ornn-back', on);
    return () => window.removeEventListener('ornn-back', on);
  }, []);
  if (!back?.hash || back.hash === hash) return null;
  const go = () => {
    const to = back.hash;
    clearBack();
    window.location.hash = to;
  };
  return (
    <span className="back-bar">
      <button type="button" className="link" onClick={go} title={t('back.help')} aria-label={t('back.to', { label: back.label })}>← {back.label}</button>
      <button type="button" className="link muted" onClick={clearBack} aria-label={t('back.close')} title={t('back.close')}>×</button>
    </span>
  );
}
