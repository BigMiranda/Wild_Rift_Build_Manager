import { useEffect, useRef, useState } from 'react';
import { api } from '../../api.js';
import { useTask } from '../../tasks.js';
import { t } from '../../i18n.js';
import { n1 } from '../../format.js';
import ItemIcon from '../ItemIcon.jsx';
import HowToPlayCard from '../HowToPlayCard.jsx';
import Icon from './GuideIcons.jsx';
import { PUBLIC } from '../../publicMode.js';
import { planName, purposeName } from '../../guideWords.js';

/** Stars 0.0 to 5.0 as text ("4,3 ★"), or a dash. */
export const starsText = (v) => (v == null ? '—' : `${n1(v)} ★`);

/** A note given by hand: 0.0 to 5.0, one decimal; empty = none. */
function StarInput({ value, onChange, label }) {
  const [text, setText] = useState(value == null ? '' : String(value).replace('.', ','));
  const give = (raw) => {
    const v = raw.trim() === '' ? null : Number(raw.replace(',', '.'));
    if (v == null) onChange(null);
    else if (Number.isFinite(v)) onChange(Math.round(Math.max(0, Math.min(5, v)) * 10) / 10);
  };
  return (
    <label className="gx-star">
      <span>{label}</span>
      <input type="text" inputMode="decimal" value={text} placeholder="—" aria-label={label}
        onChange={(e) => setText(e.target.value)} onBlur={(e) => give(e.target.value)} />
    </label>
  );
}

/** The measured qualities of an exit, as short chips (what was not measured says so). */
function Qualities({ q }) {
  if (!q || Object.keys(q).length === 0) return <small className="gm-none">{t('g34.notMeasured')}</small>;
  const keys = ['efetividade', 'versatilidade', 'seguranca', 'carregar', 'dificuldade'];
  return (
    <ul className="gx-quals">
      {keys.filter((k) => k in q).map((k) => {
        const v = q[k];
        const text = v == null ? t('g34.notMeasured') : typeof v === 'object' ? (v.texto ?? (v.valor != null ? n1(v.valor) : '—')) : typeof v === 'number' ? n1(v) : String(v);
        return <li key={k} title={typeof v === 'object' && v?.como ? v.como : undefined}><b>{t(`g34.q.${k}`)}</b> {text}</li>;
      })}
    </ul>
  );
}

/**
 * Rodada 34, part 4: "Medir as saídas": each exit fought on the real cases (local only); the measured qualities, the AI's
 * note and the name (unless renamed) come back into the document being edited.
 */
function MeasureExits({ doc, change }) {
  const [job, setJob] = useState(null);
  const timer = useRef(null);
  const running = job?.state === 'rodando';
  useTask('medir-saidas', running, { label: t('g34.measuring'), done: job?.done, total: job?.total, path: '/build/guias' });
  useEffect(() => () => clearInterval(timer.current), []);
  const apply = (rows) => change((d) => ({
    saidas: (d.saidas ?? []).map((e) => {
      const r = rows.find((x) => x.id === e.id);
      return r ? { ...e, qualidades: r.qualidades, nota_ia: r.nota_ia, confianca: r.confianca, nome: e.nome_manual ? e.nome : r.nome } : e;
    }),
  }));
  const run = async () => {
    const j = await api.post('/api/guias/saidas/medir', { guide: doc });
    setJob(j);
    clearInterval(timer.current);
    timer.current = setInterval(async () => {
      const now = await api.get(`/api/guias/medida/${j.id}`);
      setJob(now);
      if (now.state !== 'rodando') {
        clearInterval(timer.current);
        if (now.state === 'pronto' && now.result?.guardou) apply(now.result.saidas ?? []);
      }
    }, 2000);
  };
  return (
    <span className="gx-measure">
      <button type="button" className="gm-link" disabled={running} onClick={run}>{t('g34.measure')}</button>
      {running && <small className="muted">{job.stage} {job.done}/{job.total}</small>}
      {job?.state === 'erro' && <small className="error">{job.error}</small>}
      {job?.state === 'pronto' && job.result?.aviso && <small className="muted">{job.result.aviso}</small>}
    </span>
  );
}

/** A rule of an exit in words: "trocar e recuar até o minuto 6". */
export function ruleText(r) {
  const from = r.de_minuto != null ? t('g34.rule.from', { m: n1(r.de_minuto) }) : '';
  const until = r.ate_minuto != null ? t('g34.rule.until', { m: n1(r.ate_minuto) }) : '';
  return [planName(r.plano), from, until].filter(Boolean).join(' ') + (r.nota ? ` — ${r.nota}` : '');
}

/**
 * Rodada 34: the exits of a guide as cards: the AI's stars (with the confidence beside them, and the calibration's
 * warning), the user's own, the build, the style, the rules, the measured qualities and the "Como jogar". The exits of
 * the path followed are lit. An old guide shows its paths as exits (read only) until it has exits of its own.
 */
export default function ExitCards({ doc, onPath, editable, unit, drawer, change, itemName, onNewFromPath, canNewFromPath }) {
  const own = doc.saidas ?? [];
  const shown = own.length ? own : (doc.saidas_derivadas ?? []);
  const set = (id, patch) => change((d) => ({ saidas: (d.saidas ?? []).map((e) => (e.id === id ? { ...e, ...patch } : e)) }));
  const remove = (id) => change((d) => ({
    saidas: (d.saidas ?? []).filter((e) => e.id !== id),
    nodes: dropLeaves(d.nodes, id),
  }));
  return (
    <section className="gx">
      <header className="gx-head">
        <h3>{t('g34.exits')}</h3>
        <span className="gx-guide-notes">
          <span title={t('g34.aiNoteHelp')}>{t('g34.ai')}: {starsText(doc.nota_ia)}</span>
          {editable
            ? <StarInput key={`g-${doc.ref?.key}`} label={t('g34.mine')} value={doc.nota_usuario} onChange={(v) => change({ nota_usuario: v })} />
            : <span>{t('g34.mine')}: {starsText(doc.nota_usuario)}</span>}
          <span className={`gx-origin ${doc.origem === 'ia' ? 'ia' : ''}`}>{doc.origem === 'ia' ? t('g34.fromAi') : t('g34.fromUser')}</span>
        </span>
        {editable && !PUBLIC && (doc.saidas ?? []).length > 0 && <MeasureExits doc={doc} change={change} />}
        {editable && canNewFromPath && <button type="button" className="gm-link" onClick={onNewFromPath}><Icon name="flag" /> {t('g34.newFromPath')}</button>}
      </header>
      {doc.aviso_ia && <p className="gx-warn">{t('g34.aiWarn', { w: doc.aviso_ia })}</p>}
      {own.length === 0 && shown.length > 0 && <p className="gm-none">{t('g34.derived')}</p>}
      {shown.length === 0 && <p className="gm-none">{t('g34.none')}</p>}
      <ul className="gx-cards">
        {shown.map((e) => {
          const lit = onPath.has(e.id);
          return (
            <li key={e.id} className={`gx-card${lit ? ' lit' : ''}`}>
              <div className="gx-title">
                {editable && !e.derivada
                  ? <input className="gx-name" value={e.nome ?? ''} placeholder={t('g34.unnamed')} aria-label={t('g34.name')} onChange={(ev) => set(e.id, { nome: ev.target.value, nome_manual: true })} />
                  : <b>{(e.nome ?? '').replace(/\bo item (\d+)/g, (all, id) => itemName(Number(id)) || all) || t('g34.unnamed')}</b>}
                {lit && <span className="gx-now">{t('g34.now')}</span>}
              </div>
              <div className="gx-notes">
                <span title={t('g34.aiNoteHelp')}>{t('g34.ai')}: <b>{starsText(e.nota_ia)}</b>
                  {e.confianca && <small> ({t('g34.conf', { lo: n1(e.confianca.baixo), hi: n1(e.confianca.alto), n: e.confianca.n })})</small>}
                </span>
                {editable && !e.derivada
                  ? <StarInput key={e.id} label={t('g34.mine')} value={e.nota_usuario} onChange={(v) => set(e.id, { nota_usuario: v })} />
                  : <span>{t('g34.mine')}: {starsText(e.nota_usuario)}</span>}
              </div>
              <div className="gd-icons">{(e.itens ?? []).map((id, i) => <span key={`${id}-${i}`} title={itemName(id)}><ItemIcon id={id} size={28} /></span>)}</div>
              <small className="gx-style">
                {[e.runePage?.keystone, e.proposito && purposeName(e.proposito), e.plano && planName(e.plano)].filter(Boolean).join(' · ') || (e.caminho?.length ? e.caminho.join(' · ') : t('g34.noStyle'))}
              </small>
              {(e.regras ?? []).some((r) => r.plano !== e.plano || r.de_minuto != null || r.ate_minuto != null || r.nota) && <ul className="gx-rules">{e.regras.map((r, i) => <li key={i}>{ruleText(r)}</li>)}</ul>}
              {e.qualidades?.ganho && <small className="gx-gain">{t('g34.gain', { p: `${e.qualidades.ganho.pontos > 0 ? '+' : ''}${n1(e.qualidades.ganho.pontos)}`, e: n1(e.qualidades.ganho.erro), n: e.qualidades.ganho.lutas })}</small>}
              <Qualities q={e.qualidades} />
              <div className="gx-actions">
                <button type="button" className="gm-link" onClick={() => drawer.open({ title: t('g.path.play'), render: () => <HowToPlayCard unitCode={unit} keystone={e.runePage?.keystone} rules={e.regras} /> })}>{t('g.path.play')}</button>
                {editable && !e.derivada && <button type="button" className="gm-link danger" onClick={() => remove(e.id)}>{t('g34.remove')}</button>}
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

/** The tree without the leaves that point to an exit (when the exit is removed). */
function dropLeaves(nodes, id) {
  return (nodes ?? []).filter((n) => !(n.decision === 'saida' && n.exit === id)).map((n) => (n.kind === 'condicao'
    ? { ...n, then: dropLeaves(n.then, id), otherwise: dropLeaves(n.otherwise, id) }
    : n));
}
