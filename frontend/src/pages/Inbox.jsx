import { useCallback, useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import GuideFlow from '../components/GuideFlow.jsx';
import RouteLink from '../components/RouteLink.jsx';
import { fixTrait } from '../components/ChampionTraits.jsx';
import { changeOf, traitName } from '../conditionHelp.js';

const STATES = ['novo', 'aprovado', 'recusado'];
const when = (d) => { const x = new Date(d); return Number.isNaN(x.getTime()) ? String(d ?? '') : x.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }); };

/** One item open: the message, the guide drawn (as this app would save it) and the decision. All of it is text. */
function Item({ id, items, onDone }) {
  const [got, setGot] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(null);
  useEffect(() => {
    let live = true;
    api.get(`/api/recebidos/${encodeURIComponent(id)}`).then((r) => live && setGot(r)).catch((e) => live && setError(e.message));
    return () => { live = false; };
  }, [id]);
  const names = useMemo(() => new Map((items ?? []).map((i) => [i.id, i.name])), [items]);
  const act = async (call) => {
    setBusy(true);
    setError(null);
    try {
      const r = await call();
      setDone(r?.guia ? r : {});
      onDone();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  if (!got) return error ? <p className="error">{error}</p> : <p className="muted">{t('rec.opening')}</p>;
  const { item, guia, problema } = got;
  const guide = item.tipo === 'guia';
  const wrong = changeOf(item.dados);
  const approve = () => api.post(`/api/recebidos/${encodeURIComponent(id)}/aprovar`);
  const mark = (estado) => act(() => api.post(`/api/recebidos/${encodeURIComponent(id)}/estado?estado=${estado}`));
  return (
    <div className="rec-item">
      <p className="rec-text">{item.mensagem || <span className="muted">{t('rec.noText')}</span>}</p>
      {guia && <><h4>{guia.name} <small className="muted">{guia.unitCode}</small></h4><GuideFlow nodes={guia.nodes} itemName={(x) => names.get(x) ?? `item ${x}`} />
        {guia.saidas?.length > 0 && <p className="small muted">{t('rec.exits', { n: guia.saidas.length })}</p>}</>}
      {wrong && <p><b>{item.dados.campeao}</b> · {t(`cl.${wrong.campo}`)}: {t(`cl.ask.${wrong.acao}`, { v: traitName(wrong.campo, wrong.valor) })}</p>}
      {problema && <p className="error">{t('rec.cannot', { why: problema })}</p>}
      <details><summary>{t('rec.raw')}</summary><pre className="rec-json">{JSON.stringify(item.dados, null, 2)}</pre></details>
      {error && <p className="error" role="alert">{error}</p>}
      {done?.guia && <p role="status">{t('rec.saved', { name: done.guia.name })} <RouteLink to="/build/guias" back={t('sub.admin.recebidos')}>{t('rec.seeGuides')}</RouteLink>{done.aviso && <span className="error"> {done.aviso}</span>}</p>}
      {!done && (
        <div className="row">
          {item.estado !== 'aprovado' && wrong && <button type="button" disabled={busy} onClick={() => act(async () => { await fixTrait(item.dados.campeao, wrong); return approve(); })}>{t('cl.accept')}</button>}
          {item.estado !== 'aprovado' && <button type="button" disabled={busy || (guide && !guia)} className={wrong ? 'secondary' : undefined} onClick={() => act(approve)}>{t(guide ? 'rec.approveGuide' : wrong ? 'cl.acceptOnly' : 'rec.approveReport')}</button>}
          {item.estado !== 'recusado' && <button type="button" className="secondary" disabled={busy} onClick={() => mark('recusado')}>{t('rec.refuse')}</button>}
          {item.estado !== 'novo' && <button type="button" className="secondary" disabled={busy} onClick={() => mark('novo')}>{t('rec.reopen')}</button>}
        </div>
      )}
    </div>
  );
}

/** Admin › Recebidos (Rodada 39, local only): the guides and reports sent from the site, approved or refused by hand. */
export default function Inbox({ items }) {
  const [state, setState] = useState(null);
  const [filter, setFilter] = useState('novo');
  const [list, setList] = useState(null);
  const [open, setOpen] = useState(null);
  const [error, setError] = useState(null);
  const load = useCallback(() => {
    setError(null);
    api.get(`/api/recebidos?estado=${filter}`).then((r) => setList(r.itens ?? [])).catch((e) => { setList([]); setError(e.message); });
  }, [filter]);
  const check = useCallback(() => api.get('/api/recebidos/estado').then(setState).catch((e) => setError(e.message)), []);
  useEffect(() => { check(); }, [check]);
  useEffect(() => { if (state?.configurado) { setList(null); setOpen(null); load(); } }, [state?.configurado, load]);
  return (
    <div className="main"><section className="panel">
      <h2>{t('sub.admin.recebidos')}</h2>
      <p className="muted">{t('rec.intro')}</p>
      {state && !state.configurado && (
        <div><p>{t('rec.noKey')}</p><p><code>{state.arquivo}</code></p><button type="button" onClick={check}>{t('rec.checkKey')}</button></div>
      )}
      {error && <p className="error" role="alert">{error}</p>}
      {state?.configurado && (
        <>
          <div className="row chips">
            {STATES.map((s) => <button key={s} type="button" className={s === filter ? 'active' : ''} aria-pressed={s === filter} onClick={() => setFilter(s)}>{t(`rec.state.${s}`)}</button>)}
            <button type="button" className="link" onClick={load}>{t('rec.refresh')}</button>
          </div>
          {list == null ? <p className="muted">{t('rec.loading')}</p> : list.length === 0 ? !error && <p className="muted">{t('rec.empty')}</p> : (
            <ul className="rec-list">
              {list.map((x) => (
                <li key={x.id}>
                  <button type="button" className="rec-row" aria-expanded={open === x.id} onClick={() => setOpen(open === x.id ? null : x.id)}>
                    <span className="tag">{t(x.tipo === 'guia' ? 'rec.guide' : 'rec.report')}</span> <b>{x.titulo || t('rec.noTitle')}</b> <small className="muted">{when(x.data)}</small>
                  </button>
                  {open === x.id && <Item id={x.id} items={items} onDone={() => {}} />}
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </section></div>
  );
}
