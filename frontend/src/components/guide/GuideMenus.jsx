import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../../api.js';
import { PUBLIC } from '../../publicMode.js';
import { t } from '../../i18n.js';
import { TABS, DEFAULT_TAB } from '../../shopModel.js';
import { ARCHETYPE_KEYS } from '../../archetypes.js';
import { findRune, findSpell, runeIcon, spellIcon } from '../../runes.js';
import { loadChampions } from '../../championList.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';
import Icon from './GuideIcons.jsx';
import { SUBJECTS } from '../../guideTree.js';
import {
  archName, CLASSES, damageName, fullText, groupName, LANES, LANE_STYLES, MANY, MECHANICS, mechName, PURPOSES, purposeName, setGroups,
  styleName, SUBCLASSES, valuesOf,
} from '../../guideWords.js';

// Rodada 34, part 2: the library of champion groups, asked once (and again after an edit: reloadGroups)
let groupsPromise = null;
const groupListeners = new Set();
export function reloadGroups() {
  groupsPromise = api.get('/api/guides/grupos').then((l) => { setGroups(l); return l; }).catch(() => []);
  groupsPromise.then((l) => groupListeners.forEach((f) => f(l)));
  return groupsPromise;
}
export function useGroups() {
  const [list, setList] = useState([]);
  useEffect(() => {
    let live = true;
    const f = (l) => live && setList(l);
    groupListeners.add(f);
    (groupsPromise ?? reloadGroups()).then(f);
    return () => { live = false; groupListeners.delete(f); };
  }, []);
  return list;
}

const plain = (s) => String(s ?? '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** One row of a menu: an icon, what it does and (small) what that means. */
export function Row({ icon, label, help, onClick, danger, on }) {
  return (
    <button type="button" className={`gm-row${danger ? ' danger' : ''}${on ? ' on' : ''}`} onClick={onClick}>
      <span className="gm-icon" aria-hidden="true">{icon}</span>
      <span className="gm-label">{label}{help && <small>{help}</small>}</span>
    </button>
  );
}

const Chip = ({ on, onClick, children }) => (
  <button type="button" className={`gm-chip${on ? ' on' : ''}`} aria-pressed={!!on} onClick={onClick}>{children}</button>
);

/** The search field of a menu, focused when it opens (not on a touch screen: the keyboard would cover the menu). */
function Search({ value, onChange, placeholder }) {
  const ref = useRef(null);
  useEffect(() => { if (window.matchMedia('(hover: hover)').matches) ref.current?.focus({ preventScroll: true }); }, []);
  return <input ref={ref} className="gm-search" type="search" value={value} placeholder={placeholder} aria-label={placeholder} onChange={(e) => onChange(e.target.value)} />;
}

const sellable = (i) => i.section !== 'evolucao';
const whole = (i) => i.section === 'aprimorado';

/** The items of a query (rows with the name) or of a shop tab (a grid of icons). */
function ItemList({ items, query, onPick }) {
  const [tab, setTab] = useState(DEFAULT_TAB);
  const [parts, setParts] = useState(false);
  const q = plain(query).trim();
  const shown = useMemo(() => {
    const list = q ? items.filter((i) => sellable(i) && plain(i.name).includes(q))
      : items.filter((i) => sellable(i) && (i.tabs ?? []).includes(tab) && (parts ? !whole(i) : whole(i)));
    return [...list].sort((a, b) => Number(whole(b)) - Number(whole(a)) || a.name.localeCompare(b.name));
  }, [items, q, tab, parts]);
  if (q) {
    return shown.length === 0 ? null : (
      <div className="gm-list">
        {shown.slice(0, 12).map((i) => <Row key={i.id} icon={<ItemIcon id={i.id} size={26} />} label={i.name} help={whole(i) ? `${i.cost}` : `${i.cost} · ${t('g.components')}`} onClick={() => onPick(i)} />)}
      </div>
    );
  }
  return (
    <>
      <div className="gm-tabs">
        {TABS.map((x) => <button key={x} type="button" className={tab === x ? 'on' : ''} onClick={() => setTab(x)}>{x}</button>)}
      </div>
      <div className="gm-grid">
        {shown.map((i) => (
          <button key={i.id} type="button" title={`${i.name} · ${i.cost}`} aria-label={i.name} onClick={() => onPick(i)}><ItemIcon id={i.id} size={36} /></button>
        ))}
      </div>
      <button type="button" className="gm-link" aria-pressed={parts} onClick={() => setParts(!parts)}>{parts ? t('g.items') : t('g.components')}</button>
    </>
  );
}

export function ItemPicker({ items, onPick }) {
  const [query, setQuery] = useState('');
  return (
    <>
      <Search value={query} onChange={setQuery} placeholder={t('g.searchItem')} />
      <ItemList items={items} query={query} onPick={onPick} />
    </>
  );
}

const SUBJECT_KEYS = Object.keys(SUBJECTS);

/** The subjects a guide varies by ("Meu propósito", "Adversário de rota"...). */
export function SubjectList({ query = '', onPick }) {
  const q = plain(query).trim();
  return SUBJECT_KEYS.filter((k) => !q || plain(`${t(`g.subj.${k}`)} ${t(`g.subj.${k}.help`)}`).includes(q))
    .map((k) => <Row key={k} icon={<span className={`gm-dot s-${k}`} />} label={t(`g.subj.${k}`)} help={t(`g.subj.${k}.help`)} onClick={() => onPick(k)} />);
}

/** The "+" between two steps: a search over items, decisions and the rest, as one list. */
export function InsertMenu({ items, draft, builds, onItem, onSubject, onStep }) {
  const [query, setQuery] = useState('');
  const q = plain(query).trim();
  const keystone = draft?.runePage?.keystone;
  const others = [
    keystone && { key: 'runes', icon: <Icon name="rune" />, label: t('g.addRunes'), help: t('g.addRunesHelp', { name: keystone }), step: { decision: 'runas', runePage: draft.runePage } },
    { key: 'tip', icon: <Icon name="text" />, label: t('g.addTip'), help: t('g.addTipHelp'), step: { decision: 'estilo', note: '' } },
    ...builds.map((b) => ({ key: `b${b.id}`, icon: <Icon name="build" />, label: t('g.callBuild', { name: b.name }), help: t('g.callBuildHelp'), step: { decision: 'build', buildId: b.id, buildName: b.name } })),
  ].filter((x) => x && (!q || plain(`${x.label} ${x.help}`).includes(q)));
  const decisions = !q || SUBJECT_KEYS.some((k) => plain(`${t(`g.subj.${k}`)} ${t(`g.subj.${k}.help`)}`).includes(q));
  const found = !q || items.some((i) => sellable(i) && plain(i.name).includes(q));
  return (
    <>
      <Search value={query} onChange={setQuery} placeholder={t('g.search')} />
      {found && <section><h6>{t('g.items')}</h6><ItemList items={items} query={query} onPick={onItem} /></section>}
      {decisions && <section><h6>{t('g.vary')}</h6><SubjectList query={query} onPick={onSubject} /></section>}
      {others.length > 0 && (
        <section><h6>{t('g.others')}</h6>
          {others.slice(0, q ? 12 : 6).map((x) => <Row key={x.key} icon={x.icon} label={x.label} help={x.help} onClick={() => onStep(x.step)} />)}
        </section>
      )}
      {!found && !decisions && others.length === 0 && <p className="gm-none">{t('g.nothing')}</p>}
    </>
  );
}

/** A champion by its name or portrait. */
export function ChampionSearch({ onPick, taken = [] }) {
  const [list, setList] = useState([]);
  const [query, setQuery] = useState('');
  useEffect(() => { let live = true; loadChampions().then((l) => live && setList(l)).catch(() => {}); return () => { live = false; }; }, []);
  const q = plain(query).trim();
  const shown = list.filter((c) => !taken.includes(c.nome) && (!q || plain(c.nome).includes(q)));
  return (
    <>
      <Search value={query} onChange={setQuery} placeholder={t('g.searchChamp')} />
      <div className="gm-grid champs">
        {shown.map((c) => <button key={c.code} type="button" title={c.nome} aria-label={c.nome} onClick={() => onPick(c.nome)}><ChampionAvatar name={c.nome} size={36} /></button>)}
      </div>
    </>
  );
}

// the threat profiles' names (the seed's labels and damage types), asked once; the public version has none
let profilesPromise = null;
function useProfiles() {
  const [p, setP] = useState({});
  useEffect(() => {
    if (PUBLIC) return undefined;
    profilesPromise ??= api.get('/api/perfis-ameaca/seed')
      .then((seed) => Object.fromEntries(Object.entries(seed.rotulos ?? {}).map(([k, v]) => [k, v?.nome ?? k])))
      .catch(() => ({}));
    let live = true;
    profilesPromise.then((x) => live && setP(x));
    return () => { live = false; };
  }, []);
  return p;
}

/**
 * What a way asks, as choices to click: no field is empty and nothing has to be filled in. `cond` is the one being
 * edited (null = a new one: the first click makes it); kinds, mechanics and profiles take several, any of them.
 */
export function ConditionPicker({ subject, cond, items, onChange }) {
  const profiles = useProfiles();
  const groups = useGroups();
  const [picking, setPicking] = useState(null);   // 'champion' | 'item' | { type } (a champion for a list of champions)
  const [minute, setMinute] = useState(cond?.type === 'minuto' ? cond.number ?? 10 : 10);
  const [own, setOwn] = useState(cond?.type === 'proposito' && !PURPOSES.includes(cond.value) ? cond.value ?? '' : '');
  const [count, setCount] = useState(cond?.count ?? 1);
  const team = subject === 'inimigos' || subject === 'aliados';

  const pick = (type, value, extra = {}) => {
    const base = { type, value, op: '>=', ...(team ? { count } : {}), ...extra };
    if (cond?.type === type && MANY.test(type)) {
      const now = valuesOf(cond);
      const next = now.includes(value) ? now.filter((x) => x !== value) : [...now, value];
      if (next.length) onChange({ ...cond, value: next.join(',') });
      return;
    }
    onChange(base);
  };
  const on = (type, value) => cond?.type === type && (MANY.test(type) ? valuesOf(cond).includes(value) : cond.value === value);
  const group = (title, type, values, label = (x) => x) => (
    <section key={type}><h6>{title}</h6>
      <div className="gm-chips">{values.map((v) => <Chip key={v} on={on(type, v)} onClick={() => pick(type, v)}>{label(v)}</Chip>)}</div>
    </section>
  );
  const howMany = (n) => {
    setCount(n);
    if (cond && cond.type !== 'item_adversario') onChange({ ...cond, count: n });
  };

  if (picking) {
    return (
      <>
        <button type="button" className="gm-link" onClick={() => setPicking(null)}><Icon name="back" /> {t('g.back')}</button>
        {picking?.type ? <ChampionSearch taken={cond?.type === picking.type ? valuesOf(cond) : []} onPick={(n) => { setPicking(null); pick(picking.type, n); }} />
          : picking === 'champion' ? <ChampionSearch onPick={(n) => { setPicking(null); pick('adversario_rota', n); }} />
          : <ItemPicker items={items} onPick={(i) => { setPicking(null); onChange({ type: 'item_adversario', itemId: i.id, op: '>=' }); }} />}
      </>
    );
  }
  switch (subject) {
    case 'proposito':
      return (
        <>
          {PURPOSES.map((p) => <Row key={p} on={on('proposito', p)} icon={<span className="gm-dot s-proposito" />} label={purposeName(p)} help={t(`g.purp.${p}.help`)} onClick={() => pick('proposito', p)} />)}
          <section><h6>{t('g.ownWords')}</h6>
            <form className="gm-inline" onSubmit={(e) => { e.preventDefault(); if (own.trim()) pick('proposito', own.trim()); }}>
              <input value={own} placeholder={t('g.ownWordsPh')} aria-label={t('g.ownWords')} onChange={(e) => setOwn(e.target.value)} />
              <button type="submit" disabled={!own.trim()}>{t('g.use')}</button>
            </form>
            <p className="gm-none">{t('g.ownWordsHelp')}</p>
          </section>
        </>
      );
    case 'estilo': return group(t('g.subj.estilo'), 'estilo', LANE_STYLES, styleName);
    case 'rota': return group(t('g.subj.rota'), 'rota', LANES);
    case 'momento':
      return (
        <>
          <section><h6>{t('g.gold')}</h6>
            <div className="gm-chips">
              <Chip on={on('ouro', 'frente')} onClick={() => pick('ouro', 'frente')}>{t('g.w.ahead')}</Chip>
              <Chip on={on('ouro', 'atras')} onClick={() => pick('ouro', 'atras')}>{t('g.w.behind')}</Chip>
            </div>
          </section>
          <section><h6>{t('g.minute')}</h6>
            <input className="gm-range" type="range" min="1" max="30" value={minute} aria-label={t('g.minute')}
              onChange={(e) => { const m = Number(e.target.value); setMinute(m); if (cond?.type === 'minuto') onChange({ ...cond, number: m }); }} />
            <div className="gm-chips">
              {[['>=', 'g.minuteFrom'], ['<', 'g.minuteBefore']].map(([op, k]) => (
                <Chip key={op} on={cond?.type === 'minuto' && cond.op === op} onClick={() => onChange({ type: 'minuto', op, number: minute })}>{t(k)} {minute} min</Chip>
              ))}
            </div>
          </section>
        </>
      );
    case 'adversario':
      return (
        <>
          {group(t('g.class'), 'adversario_rota', CLASSES)}
          {group(t('g.type'), 'adversario_subclasse', SUBCLASSES)}
          {group(t('g.has'), 'adversario_mecanica', MECHANICS, mechName)}
          {Object.keys(profiles).length > 0 && group(t('g.profile'), 'adversario_perfil', Object.keys(profiles), (k) => profiles[k])}
          {groups.length > 0 && group(t('g34.groups'), 'grupo', groups.map((g) => g.chave), groupName)}
          <ChampionList type="adversario_campeao" cond={cond} pick={pick} onAdd={() => setPicking({ type: 'adversario_campeao' })} />
        </>
      );
    default: {
      const p = subject === 'aliados' ? 'aliados' : 'inimigos';
      return (
        <>
          <section><h6>{t('g.howMany')}</h6>
            <div className="gm-chips">{[1, 2, 3, 4].map((n) => <Chip key={n} on={count === n} onClick={() => howMany(n)}>{n}+</Chip>)}</div>
          </section>
          {group(t('g.damage'), `${p}_dano`, ['fisico', 'magico'], damageName)}
          {group(t('g.class'), `${p}_classe`, CLASSES)}
          {group(t('g.type'), `${p}_subclasse`, SUBCLASSES)}
          {group(t('g.has'), `${p}_mecanica`, MECHANICS, mechName)}
          {p === 'inimigos' && (
            <>
              {Object.keys(profiles).length > 0 && group(t('g.profile'), 'inimigos_perfil', Object.keys(profiles), (k) => profiles[k])}
              {group(t('g.archetype'), 'inimigos_arquetipo', ARCHETYPE_KEYS, archName)}
              <Row icon={<Icon name="search" />} label={t('g.enemyItem')} on={cond?.type === 'item_adversario'} onClick={() => setPicking('item')} />
            </>
          )}
          {groups.length > 0 && group(t('g34.groups'), `${p}_grupo`, groups.map((g) => g.chave), groupName)}
          <ChampionList type={p === 'aliados' ? 'aliado_campeao' : 'inimigos_campeao'} cond={cond} pick={pick}
            onAdd={() => setPicking({ type: p === 'aliados' ? 'aliado_campeao' : 'inimigos_campeao' })} />
        </>
      );
    }
  }
}

/** Rodada 34, part 2: the champions of a condition by name (any of them): the ones chosen and a "+" to add one. */
function ChampionList({ type, cond, pick, onAdd }) {
  const chosen = cond?.type === type ? valuesOf(cond) : [];
  return (
    <section><h6>{t('g34.champions')}</h6>
      <div className="gm-chips">
        {chosen.map((n) => <Chip key={n} on onClick={() => pick(type, n)}><ChampionAvatar name={n} size={18} /> {n}</Chip>)}
        <Chip onClick={onAdd}><Icon name="plus" size={12} /> {t('g34.addChampion')}</Chip>
      </div>
    </section>
  );
}

/** A text kept while it is written and given once it is left (or after a pause), so one sentence is one change. */
export function NoteField({ value, placeholder, label, onChange }) {
  const [text, setText] = useState(value ?? '');
  const last = useRef(value ?? '');
  const give = useRef(onChange);
  give.current = onChange;
  useEffect(() => {
    if (text === last.current) return undefined;
    const timer = setTimeout(() => { last.current = text; give.current(text); }, 500);
    return () => clearTimeout(timer);
  }, [text]);
  const now = useRef(text);
  now.current = text;
  useEffect(() => () => { if (now.current !== last.current) give.current(now.current); }, []);
  return (
    <textarea className="gm-note" rows={2} value={text} placeholder={placeholder} aria-label={label} onChange={(e) => setText(e.target.value)}
      onBlur={() => { if (text !== last.current) { last.current = text; give.current(text); } }} />
  );
}

/** How often a way happens, when the user knows it (the measure weighs the paths by it). */
export function Frequency({ value, onChange }) {
  const known = value != null;
  return (
    <section>
      <label className="gm-freq">
        <input type="checkbox" checked={known} onChange={(e) => onChange(e.target.checked ? 0.5 : null)} />
        {known ? t('g.frequency', { n: Math.round(value * 100) }) : t('g.frequencyNone')}
      </label>
      {known && <input className="gm-range" type="range" min="5" max="95" step="5" value={Math.round(value * 100)} aria-label={t('g.frequency', { n: Math.round(value * 100) })} onChange={(e) => onChange(Number(e.target.value) / 100)} />}
    </section>
  );
}

/** A page's keystone and spells as icons. */
export function Loadout({ page, spells, size = 26 }) {
  const key = findRune(page?.keystone);
  return (
    <span className="gm-loadout">
      {key && <img src={runeIcon(key)} alt={key.name} title={key.name} width={size} height={size} />}
      {(spells ?? []).map((s) => { const x = findSpell(s); return x ? <img key={s} className="spell" src={spellIcon(x)} alt={s} title={s} width={size} height={size} /> : null; })}
    </span>
  );
}

/** Rodada 28's pre-match block, as lines read in order: the runes and spells the guide starts with. */
export function PreMatchEditor({ lines, draft, items, itemName, onChange, readOnly }) {
  const [edit, setEdit] = useState(null);       // { index, subject }
  const set = (i, patch) => onChange(lines.map((p, k) => (k === i ? { ...p, ...patch } : p)));
  const take = () => ({ runePage: draft.runePage, spells: draft.spells ?? [] });
  if (edit) {
    return (
      <>
        <button type="button" className="gm-link" onClick={() => setEdit(edit.subject && !lines[edit.index]?.cond ? { index: edit.index } : null)}><Icon name="back" /> {t('g.back')}</button>
        {edit.subject
          ? <ConditionPicker subject={edit.subject} cond={lines[edit.index]?.cond} items={items} onChange={(cond) => set(edit.index, { cond })} />
          : <SubjectList onPick={(subject) => setEdit({ ...edit, subject })} />}
      </>
    );
  }
  return (
    <>
      <p className="gm-none">{lines.length ? t('g.pre.help') : t('g.pre.none')}</p>
      {lines.map((p, i) => (
        <div key={i} className="gm-pre">
          <div className="gm-pre-head">
            <Loadout page={p.runePage} spells={p.spells} />
            <span><b>{p.cond ? fullText(p.cond, itemName) : t('g.pre.always')}</b><small>{[p.runePage?.keystone, ...(p.spells ?? [])].filter(Boolean).join(' · ')}</small>{p.note && <small>{p.note}</small>}</span>
          </div>
          {!readOnly && (
            <div className="gm-actions">
              <button type="button" onClick={() => setEdit({ index: i })}>{t('g.pre.change')}</button>
              {p.cond && <button type="button" onClick={() => set(i, { cond: null })}>{t('g.pre.makeAlways')}</button>}
              <button type="button" onClick={() => set(i, take())}>{t('g.pre.take')}</button>
              {i > 0 && <button type="button" onClick={() => { const l = [...lines]; [l[i - 1], l[i]] = [l[i], l[i - 1]]; onChange(l); }}>{t('g.up')}</button>}
              <button type="button" onClick={() => onChange(lines.filter((_, k) => k !== i))}>{t('g.remove')}</button>
            </div>
          )}
        </div>
      ))}
      {!readOnly && <Row icon={<Icon name="plus" />} label={t('g.pre.add')} help={draft?.runePage?.keystone ?? undefined} onClick={() => onChange([...lines, { cond: null, ...take() }])} />}
    </>
  );
}
