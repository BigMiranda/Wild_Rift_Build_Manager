import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { navigate } from '../router.js';
import { PUBLIC, STATIC } from '../publicMode.js';

const EVERY_MS = 20000;

/**
 * The AI training queue (Admin › Campanhas) seen from any screen: while it runs, a badge in the header with the owner on
 * the way and its generation, and the two ways to stop it (pause now; let the current one finish). The queue may have
 * been resumed by the scheduled task (tools/retomar_treino_ias.ps1) without the user opening the app. Local only.
 */
export default function TrainingBadge() {
  const [state, setState] = useState(null);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);

  const reload = () => api.get('/api/ai-campaign').then(setState).catch(() => setState(null));
  useEffect(() => {
    if (PUBLIC || STATIC) return undefined;
    reload();
    const id = setInterval(reload, EVERY_MS);
    return () => clearInterval(id);
  }, []);

  if (PUBLIC || STATIC || !state?.running) return null;
  const run = (path) => {
    setBusy(true);
    api.post(path, {}).then(reload).finally(() => setBusy(false));
  };
  const pending = (state.rows || []).filter((r) => r.status === 'pendente').length;
  const gen = state.generations ? ` · ${state.generation ?? 0}/${state.generations}` : '';
  return (
    <span className="training-badge">
      <button className="training-pill" onClick={() => setOpen((o) => !o)} aria-expanded={open}
        title={t('trainBadge.title')}>
        <span className="training-dot" aria-hidden="true" />
        {t('trainBadge.label')}{state.currentOwner ? `: ${state.currentOwner}` : ''}{gen}
      </button>
      {open && (
        <div className="task-list" role="dialog" aria-label={t('trainBadge.title')}>
          <p className="small" style={{ marginTop: 0 }}>
            {t('trainBadge.detail', { owner: state.currentOwner || '—', stage: state.stage || '—', pending })}
          </p>
          {state.stopAfterCurrent && <p className="small muted">{t('trainBadge.stopping')}</p>}
          <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
            <button disabled={busy} onClick={() => run('/api/ai-campaign/pause')}>{t('trainBadge.pause')}</button>
            <button disabled={busy || state.stopAfterCurrent} onClick={() => run('/api/ai-campaign/stop-after-current')}>
              {t('aicamp.stopAfter')}
            </button>
            <button className="link" onClick={() => { navigate('/admin/campanhas'); setOpen(false); }}>{t('trainBadge.open')}</button>
          </div>
          <p className="small muted" style={{ marginBottom: 0 }}>{t('trainBadge.help')}</p>
        </div>
      )}
    </span>
  );
}
