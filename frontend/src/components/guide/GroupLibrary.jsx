import { useState } from 'react';
import { api } from '../../api.js';
import { PUBLIC } from '../../publicMode.js';
import { t } from '../../i18n.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import Icon from './GuideIcons.jsx';
import { ChampionSearch, reloadGroups, Row, useGroups } from './GuideMenus.jsx';

const EMPTY = { id: null, nome: '', campeoes: [], motivo: '' };

/**
 * Rodada 34, part 2: the library of champion groups the guides' conditions point to ("curas fortes: Soraka, Aatrox… —
 * porque o corta-cura rende contra eles"). The user's carry their words; the AI's come from the threat profiles with the
 * measured reason. An AI group the user edits becomes theirs.
 */
export default function GroupLibrary() {
  const groups = useGroups();
  const [editing, setEditing] = useState(null);
  const [adding, setAdding] = useState(false);
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState(null);
  const run = async (f) => {
    setBusy(true);
    setMsg(null);
    try {
      await f();
      await reloadGroups();
    } catch (e) {
      setMsg(e.message);
    } finally {
      setBusy(false);
    }
  };
  const save = () => run(async () => {
    const g = editing;
    await (g.id ? api.put(`/api/guides/grupos/${g.id}`, g) : api.post('/api/guides/grupos', g));
    setEditing(null);
  });
  if (editing) {
    return (
      <div className="gg-edit">
        <button type="button" className="gm-link" onClick={() => setEditing(null)}><Icon name="back" /> {t('g.back')}</button>
        {adding
          ? <ChampionSearch taken={editing.campeoes} onPick={(n) => { setEditing({ ...editing, campeoes: [...editing.campeoes, n] }); setAdding(false); }} />
          : (
            <>
              <label className="gg-field">{t('g34.groupName')}
                <input value={editing.nome} onChange={(e) => setEditing({ ...editing, nome: e.target.value })} />
              </label>
              <div className="gm-chips">
                {editing.campeoes.map((n) => (
                  <button key={n} type="button" className="gm-chip on" title={t('g34.removeChampion')}
                    onClick={() => setEditing({ ...editing, campeoes: editing.campeoes.filter((x) => x !== n) })}>
                    <ChampionAvatar name={n} size={18} /> {n}
                  </button>
                ))}
                <button type="button" className="gm-chip" onClick={() => setAdding(true)}><Icon name="plus" size={12} /> {t('g34.addChampion')}</button>
              </div>
              <label className="gg-field">{t('g34.reason')}
                <textarea rows={2} value={editing.motivo ?? ''} placeholder={t('g34.reasonPh')} onChange={(e) => setEditing({ ...editing, motivo: e.target.value })} />
              </label>
              {editing.origem === 'ia' && <p className="gm-none">{t('g34.aiBecomesYours')}</p>}
              <div className="gx-actions">
                <button type="button" disabled={busy || !editing.nome.trim() || editing.campeoes.length === 0} onClick={save}>{t('g34.saveGroup')}</button>
                {editing.id && <button type="button" className="gm-link danger" disabled={busy} onClick={() => run(async () => { await api.del(`/api/guides/grupos/${editing.id}`); setEditing(null); })}>{t('g34.deleteGroup')}</button>}
              </div>
            </>
          )}
        {msg && <p className="gd-error">{msg}</p>}
      </div>
    );
  }
  return (
    <div className="gg">
      <p className="gm-none">{t('g34.groupsHelp')}</p>
      {groups.length === 0 && <p className="gm-none">{t('g34.noGroups')}</p>}
      <ul className="gg-list">
        {groups.map((g) => (
          <li key={g.chave}>
            <button type="button" disabled={PUBLIC} onClick={() => setEditing({ ...EMPTY, ...g })}>
              <b>{g.nome}</b> <span className={`gx-origin ${g.origem === 'ia' ? 'ia' : ''}`}>{g.origem === 'ia' ? t('g34.fromAi') : t('g34.fromUser')}</span>
              <span className="gg-champs">{g.campeoes.slice(0, 12).map((n) => <ChampionAvatar key={n} name={n} size={22} />)}{g.campeoes.length > 12 && <small> +{g.campeoes.length - 12}</small>}</span>
              {g.motivo && <small>{g.motivo}</small>}
            </button>
          </li>
        ))}
      </ul>
      {!PUBLIC && (
        <div className="gd-new">
          <Row icon={<Icon name="plus" />} label={t('g34.newGroup')} onClick={() => setEditing({ ...EMPTY })} />
          <Row icon={<Icon name="fork" />} label={busy ? t('compare.calculating') : t('g34.makeGroups')} help={t('g34.makeGroupsHelp')}
            onClick={() => !busy && run(async () => { const made = await api.post('/api/guides/grupos/gerar', {}); setMsg(t('g34.made', { n: made.length })); })} />
        </div>
      )}
      {msg && <p className="gm-none">{msg}</p>}
    </div>
  );
}
