import { useState } from 'react';
import ItemIcon from './ItemIcon.jsx';
import { t } from '../i18n.js';

/** One step of the core or of a branch: an item, a called build, the runes or a lane style. */
function Step({ n, itemName, buildName }) {
  if (n.decision === 'runas') return <span className="gc-step gc-runes" title={t('guide.runes')}>⚙ {n.runePage?.keystone ?? '—'}</span>;
  if (n.decision === 'estilo') return <span className="gc-step gc-style" title={n.note}>{t('guide.dec.estilo')}</span>;
  if (n.decision === 'build') return <span className="gc-step gc-build" title={t('guide.dec.build')}>↪ {buildName(n.buildId)}</span>;
  return (
    <span className="gc-step" title={itemName(n.itemId)}>
      <ItemIcon id={n.itemId} size={30} />
    </span>
  );
}

/**
 * Rodada 22, part 3: a guide as a branched build. The core in one line with its icons; each branch only with the piece
 * that changes, drawn as a detour from the core step where it leaves to the one where it rejoins, with its condition;
 * a click on a branch shows the whole build of that path.
 */
export default function GuideCore({ shape, itemName = (id) => `item ${id}`, buildName = (id) => `build ${id}` }) {
  const [open, setOpen] = useState(null);
  if (!shape?.core?.length) return null;
  const core = shape.core;
  const label = (i) => (i == null ? t('guide.toEnd') : core[i]?.decision === 'runas' ? t('guide.runes') : itemName(core[i]?.itemId));
  return (
    <div className="guide-core">
      <div className="gc-line">
        <span className="gc-tag">{t('guide.core')}</span>
        {core.map((n, i) => <Step key={i} n={n} itemName={itemName} buildName={buildName} />)}
      </div>
      {shape.branches.map((b) => (
        <div key={b.index} className={`gc-branch${open === b.index ? ' open' : ''}`}>
          <button type="button" className="link gc-when" onClick={() => setOpen(open === b.index ? null : b.index)}>
            {t('guide.if')} {b.when.join(` ${t('guide.and')} `) || '—'}
            <small className="muted"> · {Math.round(100 * b.weight)}%</small>
          </button>
          <div className="gc-detour">
            <small className="muted">{b.at === 0 ? t('guide.fromStart') : t('guide.after', { item: label(b.at - 1) })}</small>
            {b.steps.length === 0 ? <span className="muted small">{t('guide.skip')}</span>
              : b.steps.map((n, i) => <Step key={i} n={n} itemName={itemName} buildName={buildName} />)}
            {b.replaced.length > 0 && (
              <small className="muted gc-instead">{t('guide.instead')} {b.replaced.map((n) => (n.decision === 'runas' ? t('guide.runes') : itemName(n.itemId))).join(', ')}</small>
            )}
            <small className="gc-rejoin">{b.rejoin == null ? t('guide.toEnd') : t('guide.rejoin', { item: label(b.rejoin) })}</small>
          </div>
          {open === b.index && (
            <div className="gc-line gc-full">
              <span className="gc-tag">{t('guide.fullPath')}</span>
              {b.path.map((n, i) => <Step key={i} n={n} itemName={itemName} buildName={buildName} />)}
            </div>
          )}
        </div>
      ))}
    </div>
  );
}
