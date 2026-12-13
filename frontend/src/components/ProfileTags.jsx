import { useEffect, useRef, useState } from 'react';
import { t, currentLang } from '../i18n.js';
import { loadAllTags, loadTag, teamSummary, filterOptions, passes } from '../profileTags.js';
import { loadChampions } from '../championList.js';

const pct = (v) => (v == null ? '—' : `${Math.round(100 * v)}%`);

/** A profile in words, with the numbers behind each label one hover away. */
export function ProfileText({ phase }) {
  if (!phase) return <span className="muted">{t('threat.none')}</span>;
  const en = currentLang() === 'en';
  return (
    <span className="threat-labels">
      {(phase.labels ?? []).map((l) => (
        <span key={l.key} className={`threat-tag${l.incomplete ? ' warn' : ''}`}
          title={`${Object.entries(l.because ?? {}).map(([k, [v, lim]]) => `${k} ${v} ≥ ${lim}`).join(' · ')}${l.incomplete ? ` — ${t('threat.incomplete', { gaps: (l.gaps ?? []).join(', ') || 'D' })}` : ''}`}>
          {en ? l.nameEn : l.name}{l.incomplete ? ' ⚠' : ''}
        </span>
      ))}
      {phase.damageType && <span className="threat-tag type">{en ? phase.damageTypeEn : phase.damageType}</span>}
    </span>
  );
}

/** The derived measures of a phase, in a small table. */
export function Measures({ m }) {
  const rows = [
    ['ataques', pct], ['habilidades', pct], ['periodico', pct], ['cutucada', pct], ['explosao', pct], ['sustentado', pct],
    ['trocas_por_min', (v) => v], ['troca_media', (v) => `${v} s`], ['corpo', pct], ['sustento', pct], ['sustento_aliados', pct],
    ['avanco_entra', (v) => v], ['avanco_sai', (v) => v], ['controle', (v) => `${v} s`],
    ['fisico', pct], ['magico', pct], ['verdadeiro', pct], ['dano_por_luta', (v) => Math.round(v)], ['venceu', pct],
  ];
  return (
    <table className="compact threat-measures">
      <tbody>
        {rows.map(([k, f]) => (
          <tr key={k}><td title={t(`threat.m.${k}.title`)}>{t(`threat.m.${k}`)}</td><td className="num">{m?.[k] == null ? '—' : f(m[k])}</td></tr>
        ))}
      </tbody>
    </table>
  );
}

/** Part 3: a style's effectiveness with its interval, viable or not, and its highlight with the measured reason. */
export function Rating({ r }) {
  if (!r?.effectiveness) return <span className="muted">—</span>;
  const e = r.effectiveness;
  const parts = Object.entries(r.parts ?? {}).filter(([, p]) => p)
    .map(([k, p]) => `${t(`threat.part.${k}`)}: ${f1(p.mean)} (${f1(p.low)}–${f1(p.high)}, n=${p.n})`).join(' · ');
  const en = currentLang() === 'en';
  return (
    <span title={parts}>
      {f1(e.mean)} <small className="muted">({f1(e.low)}–{f1(e.high)})</small>
      {' '}{r.viable ? <span className="threat-viable">{t('threat.viable')}</span> : <span className="muted">{t('threat.notViable', { gap: f1(r.gap) })}</span>}
      {r.highlight && <span className={`threat-hl threat-hl-${r.highlight}`} title={en ? r.whyEn : r.why}> {t(`threat.hl.${r.highlight}`)}</span>}
    </span>
  );
}

export function f1(v) {
  return v == null ? '—' : (Math.round(v * 10) / 10).toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR');
}

/** A champion's tag, loaded with the others on screen (null while loading or with no profile). */
export function useTag(champion) {
  const [tag, setTag] = useState(null);
  useEffect(() => {
    let live = true;
    setTag(null);
    loadTag(champion).then((x) => live && setTag(x));
    return () => { live = false; };
  }, [champion]);
  return tag;
}

/**
 * Rodada 28, part 7: the threat profile tags beside a champion's portrait (the likeliest style's lane labels and damage
 * type). A tap opens the phases and the numbers. Nothing when the champion has no profile measured.
 */
export default function ProfileTags({ champion: given, unitCode, compact = false, still = false }) {
  const [byCode, setByCode] = useState(null);
  useEffect(() => {
    if (given || !unitCode) return;
    loadChampions().then((cs) => setByCode((cs ?? []).find((c) => c.code === unitCode)?.nome ?? null)).catch(() => {});
  }, [given, unitCode]);
  const champion = given ?? byCode;
  const tag = useTag(champion);
  const [open, setOpen] = useState(false);
  const box = useRef(null);
  useEffect(() => {
    if (!open) return undefined;
    const off = (e) => { if (box.current && !box.current.contains(e.target)) setOpen(false); };
    document.addEventListener('mousedown', off);
    return () => document.removeEventListener('mousedown', off);
  }, [open]);
  if (!tag?.lanes) return null;
  const en = currentLang() === 'en';
  const labels = tag.lanes.labels ?? [];
  const shown = compact ? labels.slice(0, 2) : labels;
  const inner = (
    <>
      {shown.map((l) => <span key={l.key} className="threat-tag">{en ? l.nameEn : l.name}</span>)}
      {compact && labels.length > shown.length && <span className="threat-tag">+{labels.length - shown.length}</span>}
      {tag.lanes.damageType && <span className="threat-tag type">{en ? tag.lanes.damageTypeEn : tag.lanes.damageType}</span>}
    </>
  );
  // inside a link or a button (a card), the tags alone: the tap belongs to the card
  if (still) return <span className="ptags" title={t('ptags.title', { style: tag.style ?? '' })}>{inner}</span>;
  return (
    <span className="ptags" ref={box}>
      <button type="button" className="ptags-btn" title={t('ptags.title', { style: tag.style ?? '' })}
        onClick={(e) => { e.stopPropagation(); setOpen(!open); }}>
        {inner}
      </button>
      {open && (
        <div className="ptags-pop" role="dialog" onClick={(e) => e.stopPropagation()}>
          <b>{champion}</b> · {tag.style}{tag.lane ? ` · ${tag.lane}` : ''}
          <div className="muted small">{t('ptags.source', { patch: tag.patch ?? '' })}</div>
          <div className="ptags-phase"><b>{en ? tag.lanes.nameEn : tag.lanes.name}</b> <small className="muted">({t('threat.fights', { n: tag.lanes.fights })})</small>: <ProfileText phase={tag.lanes} /></div>
          {(tag.phases ?? []).map((p) => (
            <div key={p.phase} className="ptags-phase"><b>{en ? p.nameEn : p.name}</b> <small className="muted">({t('threat.fights', { n: p.fights })})</small>: <ProfileText phase={p} /></div>
          ))}
          <details>
            <summary className="small">{t('ptags.numbers')}</summary>
            <Measures m={tag.lanes.measures} />
          </details>
          {(tag.styles ?? []).length > 1 && (
            <div className="small">
              {t('ptags.styles')}: {tag.styles.map((s) => `${s.name}${s.viable ? '' : ` (${t('ptags.notViable')})`}`).join(' · ')}
            </div>
          )}
        </div>
      )}
    </span>
  );
}

/**
 * Rodada 28, part 7: the champion lists' filters by profile (lane label), style (purpose) and plan. Returns the selects
 * and a test for a champion's name; the tags are asked when `active` (the list is open).
 */
export function useProfileFilter(active = true) {
  const [tags, setTags] = useState(null);
  const [pf, setPf] = useState({ label: '', purpose: '', plan: '' });
  useEffect(() => { if (active && !tags) loadAllTags().then((x) => setTags(x ?? {})); }, [active, tags]);
  const opts = filterOptions(tags ?? {}, currentLang() === 'en');
  const test = (name) => passes(tags?.[name], pf);
  const selects = opts.labels.length === 0 ? null : (
    <>
      {[['label', opts.labels, 'picker.fLabel'], ['purpose', opts.purposes, 'picker.fPurpose'], ['plan', opts.plans, 'picker.fPlan']].map(([k, list, label]) => (
        <label key={k} className="inline small">{t(label)}
          <select value={pf[k]} onChange={(e) => setPf({ ...pf, [k]: e.target.value })}>
            <option value="">{t('picker.fAny')}</option>
            {list.map(([key, name]) => <option key={key} value={key}>{name}</option>)}
          </select>
        </label>
      ))}
    </>
  );
  return { tags, test, selects, key: `${pf.label}|${pf.purpose}|${pf.plan}|${tags ? 1 : 0}` };
}

/** Rodada 28, part 7: a team's profile by phase, "rotas: 4 de 5 físicos · 2× iniciador". */
export function TeamProfileSummary({ champions }) {
  const [tags, setTags] = useState([]);
  const key = (champions ?? []).join('|');
  useEffect(() => {
    let live = true;
    Promise.all((champions ?? []).filter(Boolean).map(loadTag)).then((x) => live && setTags(x));
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);
  const n = (champions ?? []).filter(Boolean).length;
  const phases = teamSummary(tags, currentLang() === 'en');
  if (!n || !phases.length) return null;
  return (
    <div className="ptags-team small" title={t('ptags.teamTitle')}>
      {phases.map((p) => (
        <span key={p.phase} className="ptags-team-phase">
          <b>{p.name}:</b>{' '}
          {[
            p.physical ? t('ptags.physical', { k: p.physical, n }) : null,
            p.magic ? t('ptags.magic', { k: p.magic, n }) : null,
            ...p.labels.map((l) => `${l.count}× ${l.name}`),
          ].filter(Boolean).join(' · ')}
          {p.n < n && <small className="muted"> {t('ptags.unmeasured', { k: n - p.n })}</small>}
        </span>
      ))}
    </div>
  );
}
