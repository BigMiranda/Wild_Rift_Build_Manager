import { useState } from 'react';
import { PUBLIC } from '../publicMode.js';
import { currentLang, t } from '../i18n.js';
import { n0 } from '../format.js';
import { useIndex, useLoaded } from '../campeoes.js';
import { useBuild } from '../buildContext.jsx';
import { inLang, loadNotes, ranked } from '../patchNotes.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import Fold from '../components/Fold.jsx';
import ItemIcon from '../components/ItemIcon.jsx';
import RouteLink from '../components/RouteLink.jsx';
import PatchImpact from './PatchImpact.jsx';

const PARTS = [['habilidades', '%'], ['indice_ofensivo', '%'], ['indice_defensivo', null], ['duelos', null]];
const MARK = { bom: '▲', ruim: '▼', misto: '◆' };

const locale = () => (currentLang() === 'en' ? 'en-US' : 'pt-BR');
const tone = (v) => (Math.abs(v) < 0.05 ? '' : v > 0 ? 'pt-up' : 'pt-down');
const signed = (v, unit) => `${Math.abs(v) < 0.05 ? '' : v > 0 ? '+' : '−'}${Math.abs(v).toLocaleString(locale(), { maximumFractionDigits: 1 })}${unit ?? ` ${t('patch.points')}`}`;

function Lines({ lines }) {
  const lang = currentLang();
  return (
    <ul className="pt-lines">
      {lines.map((l) => (
        <li key={inLang(l.o, 'pt')}>
          <span className={`pt-mark ${l.lado}`} title={t(`patch.side.${l.lado}`)}><span aria-hidden="true">{MARK[l.lado]}</span><span className="sr">{t(`patch.side.${l.lado}`)}</span></span>
          <div>
            <span>{inLang(l.o, lang)}</span>
            <s>{inLang(l.de, lang)}</s> <span className="sr" style={{ display: 'inline' }}>{t('patch.arrow')}</span><b aria-hidden="true" className="muted">→</b> <strong>{inLang(l.para, lang)}</strong>
            {l.nao_medido && <small className="muted"> · {t('patch.notMeasured')}</small>}
          </div>
        </li>
      ))}
    </ul>
  );
}

function ChampionCard({ c, code }) {
  const face = <><ChampionAvatar name={c.nome} size={44} />{c.nome}</>;
  return (
    <li className="pt-card">
      <div className="pt-top">
        {code ? <RouteLink to={`/campeoes/${code}`} back={t('sub.laboratorio.patches')}>{face}</RouteLink> : face}
        {c.verdict && <span className={`pt-verdict ${c.verdict}`}>{t(`patch.${c.verdict}`)}</span>}
      </div>
      <Lines lines={c.linhas} />
      {c.parts && (
        <dl className="pt-parts">
          {PARTS.filter(([p]) => c.parts[p] != null).map(([p, unit]) => (
            <div key={p}><dt>{t(`patch.p.${p}`)}</dt><dd className={p === 'duelos' && Math.abs(c.parts[p]) < c.margin ? '' : tone(c.parts[p])}>{signed(c.parts[p], unit)}{p === 'duelos' && c.margin >= 0.05 && <small className="muted"> ± {c.margin.toLocaleString(locale(), { maximumFractionDigits: 1 })}</small>}</dd></div>
          ))}
        </dl>
      )}
    </li>
  );
}

function ItemCard({ item, id, measured, champions, onReadItem }) {
  const users = champions.filter((c) => c.itens.includes(id));
  return (
    <li className="pt-card">
      <div className="pt-top"><button type="button" disabled={id == null} onClick={() => onReadItem(id)}><ItemIcon id={id} size={44} />{item.nome}</button></div>
      <Lines lines={item.linhas} />
      {measured && Math.round(measured.ouro[0]) !== Math.round(measured.ouro[1]) && (
        <p className="small">{t('patch.worth', { a: n0(measured.ouro[1]), b: n0(measured.ouro[0]), c: n0(measured.custo[1]) })}</p>
      )}
      {users.length === 0 ? <p className="muted small">{t('patch.noUsers')}</p> : (
        <div className="pt-users small" style={{ marginTop: 10 }}><span className="muted">{t('patch.users')}</span>
          {users.map((c) => <RouteLink key={c.codigo} to={`/campeoes/${c.codigo}`} back={t('sub.laboratorio.patches')} title={c.nome}><ChampionAvatar name={c.nome} size={32} /></RouteLink>)}
        </div>
      )}
    </li>
  );
}

function Note({ note, onReadItem }) {
  const { value: index } = useIndex();
  const { itemsById } = useBuild();
  const champions = index?.campeoes ?? [];
  const codes = new Map(champions.map((c) => [c.nome, c.codigo]));
  const ids = new Map([...itemsById.values()].map((i) => [i.name, i.id]));
  return (
    <>
      {!note.medido && <p className="muted">{t('patch.noImpact')}</p>}
      <h3>{t('patch.champions')}</h3>
      <ul className="pt-grid">{ranked(note).map((c) => <ChampionCard key={c.nome} c={c} code={codes.get(c.nome)} />)}</ul>
      <h3>{t('patch.items')}</h3>
      <ul className="pt-grid">
        {note.itens.map((i) => <ItemCard key={i.nome} item={i} id={ids.get(i.nome)} measured={note.medido?.itens?.[i.nome]} champions={champions} onReadItem={onReadItem} />)}
      </ul>
      {note.medido && (
        <Fold title={t('patch.how')}>
          <p>{t('patch.how.1', { from: note.anterior, to: note.patch })}</p>
          <p>{t('patch.how.2')}</p>
          <p>{t('patch.how.3')}</p>
        </Fold>
      )}
    </>
  );
}

/** What each patch changed, in words, and who came out stronger or weaker; the local app also measures it here. */
export default function Patches({ onReadItem }) {
  const { value: notes } = useLoaded(loadNotes, 'notas-patch');
  const [picked, setPicked] = useState(null);
  const note = notes?.find((n) => n.patch === picked) ?? notes?.[0];
  return (
    <div className="main pt">
      {!notes && <p className="muted" role="status">{t('app.loading')}</p>}
      {note && (
        <>
          <div className="pt-head">
            <h2 className="home-title">{t('patch.title', { patch: note.patch })}</h2>
            {notes.length > 1 && (
              <div className="seg" role="group" aria-label={t('patch.pick')}>
                {notes.map((n) => <button key={n.patch} type="button" aria-pressed={n === note} onClick={() => setPicked(n.patch)}>{n.patch}</button>)}
              </div>
            )}
          </div>
          <p className="muted">
            {t('patch.lead', { date: new Date(`${note.data}T12:00:00`).toLocaleDateString(locale(), { day: 'numeric', month: 'long', year: 'numeric' }), champions: note.campeoes.length, items: note.itens.length })}
            {' '}<a href={inLang(note.fonte, currentLang())} target="_blank" rel="noreferrer">{t('patch.source')}</a>
          </p>
          <Note note={note} onReadItem={onReadItem} />
        </>
      )}
      {!PUBLIC && <Fold title={t('patch.tool')} note={t('patch.toolNote')}><PatchImpact /></Fold>}
    </div>
  );
}
