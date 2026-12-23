import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';

/** A link of the configuration's section (name: link, or name: {link_perfil: link}). */
export const linkIn = (section, name) => {
  const v = section?.[name];
  return ((v && typeof v === 'object' ? v.link_perfil : v) ?? '').trim();
};

/**
 * The colleagues who gave permission to collect their matches: their profile links (in the user's own configuration
 * file) and how many matches are here; one is added only with the permission ticked, and everything of one can be erased.
 */
export default function Colleagues({ config, onConfig, busy, onChanged }) {
  const [list, setList] = useState([]);
  const [form, setForm] = useState({ nome: '', link: '', permissao: false });
  const [message, setMessage] = useState(null);
  const [error, setError] = useState(null);
  const load = () => api.get('/api/partidas-importadas/colegas').then(setList).catch((e) => setError(e.message));
  useEffect(() => { load(); }, [config?.colegas]);
  const name = form.nome.trim();
  const taken = name && (name.toLowerCase() === 'principal'
    || [...Object.keys(config?.contas ?? {}), ...Object.keys(config?.colegas ?? {})].some((n) => n.toLowerCase() === name.toLowerCase()));
  const add = async () => {
    setError(null);
    setMessage(null);
    try {
      await onConfig({ colegas: { ...(config?.colegas ?? {}), [name]: form.link.trim() } });
      setForm({ nome: '', link: '', permissao: false });
    } catch (e) {
      setError(e.message);
    }
  };
  const forget = async (f) => {
    if (!window.confirm(t('col.forgetConfirm', { name: f.nome, n: f.partidas }))) return;
    setError(null);
    try {
      const r = await api.post('/api/partidas-importadas/colegas/esquecer', { nome: f.nome });
      setMessage(t('col.forgotten', { name: f.nome, n: r.partidas }));
      onChanged();
      load();
    } catch (e) {
      setError(e.message);
    }
  };
  return (
    <details className="small colleagues" open={list.length > 0 || undefined}>
      <summary>{t('col.title')}{list.length > 0 ? ` (${list.length})` : ''}</summary>
      <p className="muted">{t('col.help')}</p>
      {error && <div className="error">{error}</div>}
      {message && <p>{message}</p>}
      {!list.length && <p className="muted">{t('col.none')}</p>}
      {list.length > 0 && (
        <ul>
          {list.map((f) => (
            <li key={f.nome}>
              <b>{f.nome}</b> <span className="muted">{t('col.count', { n: f.partidas })}{f.configurado ? '' : ` · ${t('col.notConfigured')}`}</span>{' '}
              <button type="button" className="link danger" disabled={busy} title={t('col.forgetHelp')} onClick={() => forget(f)}>{t('col.forget')}</button>
            </li>
          ))}
        </ul>
      )}
      <div className="row">
        <label className="field">{t('col.name')}
          <input value={form.nome} maxLength={40} onChange={(e) => setForm({ ...form, nome: e.target.value })} style={{ width: 160 }} />
        </label>
        <label className="field">{t('col.link')}
          <input value={form.link} onChange={(e) => setForm({ ...form, link: e.target.value })} style={{ width: 360 }} />
        </label>
        <label className="check"><input type="checkbox" checked={form.permissao} onChange={(e) => setForm({ ...form, permissao: e.target.checked })} /> {t('col.permission')}</label>
        <button type="button" disabled={busy || !name || taken || !form.link.trim() || !form.permissao} onClick={add}>{t('col.add')}</button>
        {taken && <small className="error">{t('col.sameName')}</small>}
      </div>
    </details>
  );
}
