import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { CAIXA, PUBLIC } from '../publicMode.js';
import { askedChange, explain, FIXABLE, reasons, takenOut, traitName, traitOptions, traitRows, typeOf } from '../conditionHelp.js';
import { forgetExamples, lastExamples, loadExamples } from '../guideExamples.js';
import { forgetChampions } from '../campeoes.js';
import { useDrawer } from './Drawer.jsx';
import ItemIcon from './ItemIcon.jsx';
import SendInbox from './SendInbox.jsx';
import { useProfiles } from './guide/GuideMenus.jsx';

/** Asks the app for one change ({ campo, valor, acao }) and forgets what was read before it. */
export async function fixTrait(champion, change) {
  await api.put(`/api/classificacoes/${encodeURIComponent(champion)}`, change);
  forgetExamples();
  forgetChampions();
}

/** The site's visitor writes why; the user's own app changes it here. `value` null = something the app does not say. */
function Ask({ x, campo, value, onChanged }) {
  const swap = campo === 'classe' || campo === 'dano';
  const gone = campo === 'tem' && value != null && !x.tem?.includes(value);
  const [field, setField] = useState(campo ?? 'tem');
  const [to, setTo] = useState('');
  const [state, setState] = useState({});
  const picks = traitOptions(field, x);
  const pick = swap || value == null;
  const change = askedChange(field, value, to);
  const fix = async (c) => {
    setState({ busy: true });
    try {
      await fixTrait(x.campeao, c);
      setState({ done: true });
      onChanged?.();
    } catch (e) {
      setState({ error: e.message });
    }
  };
  if (state.done) return <p role="status">{t('cl.fixed')}</p>;
  const what = value == null ? t('cl.missing') : traitName(field, value);
  return (
    <div className="cl-ask">
      <h4>{t(CAIXA ? 'cl.report' : 'cl.fix')}</h4>
      {campo == null && (
        <label>{t('cl.kind')}
          <select value={field} onChange={(e) => { setField(e.target.value); setTo(''); }}>{['tem', 'subclasse'].map((f) => <option key={f} value={f}>{t(`cl.${f}`)}</option>)}</select>
        </label>
      )}
      {pick && (
        <label>{t(swap ? 'cl.shouldBe' : 'cl.what')}
          <select value={to} onChange={(e) => setTo(e.target.value)}><option value="">{t('cl.choose')}</option>{picks.map((v) => <option key={v} value={v}>{traitName(field, v)}</option>)}</select>
        </label>
      )}
      {CAIXA ? (!pick || to) && (
        <SendInbox key={`${field}:${to}`} kind="denuncia" title={t('cl.title', { champion: x.campeao, v: to && !swap ? traitName(field, to) : what })}
          about={`${x.campeao} · ${t(`cl.${field}`)}: ${value == null ? t('cl.has', { v: traitName(field, to) }) : swap ? t('cl.from', { a: what, b: traitName(field, to) }) : t('cl.hasNot', { v: what })}`}
          data={() => ({ alvo: 'classificacao', campeao: x.campeao, campo: field, atual: value, pedido: FIXABLE.includes(field) ? change : null, motivos: x.motivos?.[value] ?? null })} />
      ) : (
        <div className="row">
          {!gone && <button type="button" disabled={state.busy || !change} onClick={() => fix(change)}>{t(pick ? (swap ? 'cl.swap' : 'cl.put') : 'cl.take')}</button>}
          {x.corrigido?.includes(field === 'tem' ? `tem.${value}` : field) && <button type="button" className="secondary" disabled={state.busy} onClick={() => fix({ campo: field, valor: value, acao: 'voltar' })}>{t('cl.back')}</button>}
        </div>
      )}
      {!CAIXA && <p className="muted small">{t('cl.reach')}</p>}
      {state.error && <p className="error" role="alert">{state.error}</p>}
    </div>
  );
}

/** One classification open: what it means, why the app thinks so, and how to say it is wrong. */
function Trait({ x, campo, value, itemName, onChanged }) {
  const profiles = useProfiles();
  const cond = { type: typeOf(campo), value };
  const e = explain(cond.type, value, profiles);
  const own = x.corrigido?.includes(campo === 'tem' ? `tem.${value}` : campo);
  const gone = campo === 'tem' && !x.tem?.includes(value);
  const why = campo === 'tem' || campo === 'dano' || campo === 'poder' ? reasons(cond, x, profiles).filter((r) => r.where || r.text) : [];
  const fixable = FIXABLE.includes(campo);
  return (
    <div className="gh">
      {e.text && <p>{e.text}</p>}
      <h4>{t(gone ? 'cl.now' : 'cl.why')}</h4>
      {own ? <p>{t(gone ? 'cl.gone' : 'cl.byHand')}</p> : why.length > 0 ? (
        <ul className="gh-why">
          {why.map((r, i) => (
            <li key={i}>{r.itemId != null && <ItemIcon id={r.itemId} size={20} />}<span><b>{r.itemId != null ? itemName(r.itemId) : r.name ?? r.label}</b>{r.text && `: ${r.text}`}{r.where === 'item' && ` · ${t('cl.usualBuild')}`}</span></li>
          ))}
        </ul>
      ) : <p>{t(`cl.source.${campo}`)}</p>}
      {(CAIXA || fixable) ? <Ask x={x} campo={campo} value={value} onChanged={onChanged} /> : <p className="muted small">{t('cl.measured')}</p>}
    </div>
  );
}

/**
 * What the app takes a champion for, on its page: the class, the kind, the damage, what it has, its threat profile, its
 * purposes and its power timing, the same words the guides' conditions read. A click says why; on the site it can be
 * reported, in the user's app it is corrected (arena/guide/ClassificationService).
 */
export default function ChampionTraits({ name, itemName, onChanged }) {
  const drawer = useDrawer();
  const profiles = useProfiles();
  const [rev, setRev] = useState(0);
  const [state, setState] = useState({ list: lastExamples() });
  useEffect(() => {
    let live = true;
    loadExamples().then((list) => live && setState({ list })).catch((e) => live && setState((s) => (s.list ? s : { error: e.message })));
    return () => { live = false; };
  }, [rev]);
  if (PUBLIC && !CAIXA) return null;
  const x = state.list?.find((c) => c.campeao === name);
  const open = (campo, v) => drawer.open({ title: `${name}: ${traitName(campo, v, profiles)}`, render: () => <Trait x={x} campo={campo} value={v} itemName={itemName} onChanged={changed} /> });
  const changed = () => { setRev((n) => n + 1); onChanged?.(); };
  return (
    <section className="cp-block cl">
      <h3>{t('cl.head')}</h3>
      <p className="muted small">{t(CAIXA ? 'cl.introSite' : 'cl.intro')}</p>
      {state.error && <p className="error">{state.error}</p>}
      {!x && !state.error && <p className="muted" role="status">{t(state.list ? 'cl.none' : 'app.loading')}</p>}
      {x && (
        <>
          <dl>
            {traitRows(x).map(({ campo, values }) => (
              <div key={campo}>
                <dt>{t(`cl.${campo}`)}</dt>
                <dd>
                  {values.length === 0 && <span className="muted">{t('cl.nothing')}</span>}
                  {values.map((v) => {
                    const text = traitName(campo, v, profiles);
                    const own = x.corrigido?.includes(campo === 'tem' ? `tem.${v}` : campo);
                    return <button key={v} type="button" className={`cl-chip${own ? ' own' : ''}`} title={own ? t('cl.byHand') : t('cl.open')} onClick={() => open(campo, v)}>{text}</button>;
                  })}
                  {!CAIXA && campo === 'tem' && takenOut(x).map((v) => <button key={v} type="button" className="cl-chip own gone" title={t('cl.gone')} onClick={() => open(campo, v)}><s>{traitName(campo, v)}</s></button>)}
                </dd>
              </div>
            ))}
          </dl>
          <button type="button" className="link" onClick={() => drawer.open({ title: `${name}: ${t('cl.missing')}`, render: () => <div className="gh"><Ask x={x} campo={null} value={null} onChanged={changed} /></div> })}>{t('cl.missing')}</button>
        </>
      )}
    </section>
  );
}
