import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { findRune, findSpell, runeCatalog, runeIcon, setRuneCatalog, spellIcon } from '../runes.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import ItemIcon from './ItemIcon.jsx';
import { OutOfNormal } from './WinFactorsPanel.jsx';

export const KEYS = ['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5'];
const SCALE5 = [1, 2, 3, 4, 5];
const IMPACT = [-2, -1, 0, 1, 2];
const KINDS = ['habilidade', 'item', 'runa', 'feitico'];
const PHASES = ['rota', 'objetivo', 'luta'];
const BUILD_CASES = ['vendeu_tudo', 'trocou', 'alternava'];
const SLOTS = { itens: 6, runas: 5, feiticos: 2 };
// the reader's distance past which an icon is worth a look (it was accepted only for being ahead of the second one)
const DOUBT = { itens: 0.55, runas: 0.5, feiticos: 0.5 };
/** '2026-11-30T23:51' -> '30/11/2026 23:51'. */
export const when = (d) => (d ? `${d.slice(8, 10)}/${d.slice(5, 7)}/${d.slice(0, 4)} ${d.slice(11, 16)}` : null);

/**
 * The shop's exclusive groups a player's items break: [{group, items}]. The reader never refuses what it read; the
 * screen only marks it (a misread icon, or the game's rule as the app knows it).
 */
export function exclusiveClashes(names, groups) {
  const by = {};
  for (const n of new Set((names ?? []).filter(Boolean))) {
    for (const g of groups?.[n] ?? []) (by[g] ??= []).push(n);
  }
  return Object.entries(by).filter(([, items]) => items.length > 1).map(([group, items]) => ({ group, items }));
}

// the catalogs the screen picks from, loaded once per page
let catalogs = null;
export function loadCatalogs() {
  if (!catalogs) {
    catalogs = Promise.all([api.get('/api/champions'), api.get('/api/items'), api.get('/api/runes')]).then(([champs, items, runes]) => {
      if (!runeCatalog()) setRuneCatalog(runes);
      const names = [...new Set(items.map((i) => i.name))].sort();
      return {
        champions: champs.map((c) => c.nome).sort(),
        abilities: Object.fromEntries(champs.map((c) => [c.nome, c.habilidades ?? []])),
        items: names,
        itens: names,   // the slots' kind names (itens / runas / feiticos)
        itemId: Object.fromEntries(items.map((i) => [i.name, i.id])),
        boots: new Set(items.filter((i) => (i.category ?? '').includes('Botas')).map((i) => i.name)),
        groups: Object.fromEntries(items.filter((i) => i.exclusiveGroups?.length).map((i) => [i.name, i.exclusiveGroups])),
        runas: [...new Set([...(runes.keystones ?? []), ...(runes.runes ?? [])].map((r) => r.name))].sort(),
        feiticos: (runes.spells ?? []).map((s) => s.name).sort(),
      };
    }).catch((e) => { catalogs = null; throw e; });
  }
  return catalogs;
}

/**
 * The six item slots as the game shows them: the boots always in the last one (whenever they were bought, so their place
 * says nothing about when), the other items in the first five in the order read. The reader leaves empty slots out.
 */
export const BOOT_SLOT = 5;
export function itemSlots(list, nameOf, boots) {
  const isBoot = (e) => !!boots?.has(nameOf(e));
  const rest = list.filter((e) => e != null && nameOf(e) && !isBoot(e));
  const boot = list.find((e) => e != null && isBoot(e));
  const out = rest.slice(0, BOOT_SLOT);
  while (out.length < BOOT_SLOT) out.push(null);
  out.push(boot ?? rest[BOOT_SLOT] ?? null);
  return out;
}

/** "a1 · Ornn" */
const who = (k, champs) => `${k}${champs[k] ? ` · ${champs[k]}` : ''}`;
const num = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR'));
const short = (v) => (v == null ? '—' : v >= 1000 ? `${(v / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} mil` : num(v));
const parse = (s) => { try { return JSON.parse(s ?? '{}'); } catch { return {}; } };

/** One icon of the loadout: an item, a rune or a spell by its name ('?' when the reader was unsure). */
function GearIcon({ kind, name, size, cat }) {
  if (!name) return <span className={`real-slot empty ${kind}`} style={{ width: size, height: size }}>{kind === 'itens' ? '' : '?'}</span>;
  if (kind === 'itens') return cat?.itemId[name] != null ? <ItemIcon id={cat.itemId[name]} size={size} /> : <span className="real-slot unknown" style={{ width: size, height: size }}>?</span>;
  const src = kind === 'runas' ? runeIcon(findRune(name)) : spellIcon(findSpell(name));
  return src ? <img className={kind === 'runas' ? 'rune-img on' : 'spell-img'} src={src} alt="" width={size} height={size} />
    : <span className="real-slot unknown" style={{ width: size, height: size }}>?</span>;
}

/**
 * The slots of one kind (items, runes or spells) of a player: what the reader saw, or the user's correction. Each one
 * is a button: clicking it opens its correction below the player.
 */
function Slots({ kind, slots, cat, open, onOpen, sizes }) {
  return (
    <span className={`real-slots ${kind}`}>
      {slots.map((s, i) => (
        <button key={i} type="button" className={`real-icon${s.doubt ? ' doubt' : ''}${s.fixed ? ' fixed' : ''}${open === i ? ' open' : ''}`}
          title={`${s.name ?? t(kind === 'itens' ? 'real.sb.emptySlot' : 'real.sb.unknownSlot')}${s.doubt ? ` · ${t('real.sb.doubt')}` : ''}${s.fixed ? ` · ${t('real.sb.fixed')}` : ''}`}
          onClick={() => onOpen(i)}>
          <GearIcon kind={kind} name={s.name} size={sizes ? sizes[i] ?? sizes.at(-1) : 30} cat={cat} />
        </button>
      ))}
    </span>
  );
}

/** The correction of one slot: the name read, a search of the kind's catalog, empty, back to the reading. */
function SlotEditor({ kind, slot, slots, cat, onApply, onReset, onClose, fixed }) {
  const [value, setValue] = useState(slots[slot]?.name ?? '');
  // items: the last slot takes only boots, the other five never
  const list = kind !== 'itens' ? cat?.[kind] ?? [] : (cat?.items ?? []).filter((n) => (slot === BOOT_SLOT) === !!cat?.boots.has(n));
  const read = slots[slot]?.read;
  const apply = (name) => {
    const names = slots.map((s) => s.name ?? null);
    while (names.length <= slot) names.push(null);
    names[slot] = name || null;
    onApply(names);
  };
  return (
    <div className="real-strip">
      <span className="muted">{t(`real.sb.slot.${kind}`, { n: slot + 1 })}:</span>
      {read ? <> <GearIcon kind={kind} name={read.nome} size={22} cat={cat} /> {t('real.sb.read', { name: read.nome, d: read.distancia })}</> : <span className="muted"> {t('real.sb.readNone')}</span>}
      <datalist id={`real-${kind}-list-${slot}`}>{list.map((n) => <option key={n} value={n} />)}</datalist>
      <input list={`real-${kind}-list-${slot}`} value={value} autoFocus placeholder={t('real.sb.search')}
        onChange={(e) => setValue(e.target.value)} onKeyDown={(e) => e.key === 'Enter' && list.includes(value) && apply(value)} />
      <button type="button" className="primary" disabled={!list.includes(value)} onClick={() => apply(value)}>{t('real.sb.swap')}</button>
      <button type="button" onClick={() => apply(null)}>{t(kind === 'itens' ? 'real.sb.empty' : 'real.sb.unknown')}</button>
      {fixed && <button type="button" className="link" onClick={onReset}>{t('real.sb.backToRead')}</button>}
      <button type="button" className="link" onClick={onClose}>✕</button>
      {kind === 'itens' && slot === BOOT_SLOT && <small className="muted real-strip-help">{t('real.sb.bootSlot')}</small>}
    </div>
  );
}

/** The champion of a player: the reader's options, any champion, and "this is me" for an ally. */
function ChampionEditor({ k, m, champ, cat, me, onPick, onMe, onClose }) {
  const [value, setValue] = useState(champ ?? '');
  const sug = m.sugestoes?.[k];
  const ok = cat?.champions.includes(value);
  return (
    <div className="real-strip">
      {m.retratos?.[k] && <img className="real-portrait" src={m.retratos[k]} alt="" width={48} height={48} />}
      {(sug?.opcoes ?? []).map((o) => (
        <button key={o.campeao} type="button" className={`chip real-option ${champ === o.campeao ? 'on' : ''}`}
          title={t('real.distance', { d: o.distancia, src: t(`real.src.${o.fonte}`) })} onClick={() => onPick(o.campeao)}>
          <ChampionAvatar name={o.campeao} size={20} /> {o.campeao} <small className="muted">{o.distancia}</small>
        </button>
      ))}
      <datalist id="real-champions">{(cat?.champions ?? []).map((c) => <option key={c} value={c} />)}</datalist>
      <input list="real-champions" value={value} autoFocus placeholder={t('end.confirm')}
        onChange={(e) => setValue(e.target.value)} onKeyDown={(e) => e.key === 'Enter' && ok && onPick(value)} />
      <button type="button" className="primary" disabled={!ok} onClick={() => onPick(value)}>{t('real.sb.confirmChamp')}</button>
      {k[0] === 'a' && <button type="button" disabled={me === k} onClick={onMe}>{t('real.sb.thisIsMe')}</button>}
      <button type="button" className="link" onClick={onClose}>✕</button>
    </div>
  );
}

/** A player's end build that misleads (sold, swapped, alternated) and the real one. */
function BuildEditor({ build, cat, onSave, onClose }) {
  const [b, setB] = useState(build ?? { caso: 'vendeu_tudo', itens: [] });
  const [add, setAdd] = useState('');
  const items = b.itens ?? [];
  const push = () => {
    if (cat?.items.includes(add) && items.length < 6) {
      setB({ ...b, itens: [...items, add] });
      setAdd('');
    }
  };
  return (
    <div className="real-strip real-build-strip">
      <select value={b.caso ?? ''} onChange={(e) => setB({ ...b, caso: e.target.value })}>
        {BUILD_CASES.map((c) => <option key={c} value={c}>{t(`real.build.${c}`)}</option>)}
      </select>
      <span className="muted">{t('real.sb.realBuild')}</span>
      {items.map((n, i) => (
        <button key={i} type="button" className="real-icon" title={`${n} · ${t('real.sb.remove')}`}
          onClick={() => setB({ ...b, itens: items.filter((_, j) => j !== i) })}><GearIcon kind="itens" name={n} size={26} cat={cat} /></button>
      ))}
      <datalist id="real-itens-list">{(cat?.items ?? []).map((n) => <option key={n} value={n} />)}</datalist>
      {items.length < 6 && (
        <>
          <input list="real-itens-list" value={add} placeholder={t('real.sb.addItem')} onChange={(e) => setAdd(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && push()} />
          <button type="button" disabled={!cat?.items.includes(add)} onClick={push}>+</button>
        </>
      )}
      {b.caso === 'alternava' && (
        <>
          <input list="real-itens-list" value={b.entrava ?? ''} placeholder={t('real.build.in')} onChange={(e) => setB({ ...b, entrava: e.target.value })} />
          <input list="real-itens-list" value={b.no_lugar_de ?? ''} placeholder={t('real.build.instead')} onChange={(e) => setB({ ...b, no_lugar_de: e.target.value })} />
        </>
      )}
      <button type="button" className="primary" onClick={() => onSave(b)}>{t('real.sb.save')}</button>
      {build && <button type="button" onClick={() => onSave(null)}>{t('real.build.none')}</button>}
      <button type="button" className="link" onClick={onClose}>✕</button>
      <small className="muted real-strip-help">{t('real.build.itemsHelp')}</small>
    </div>
  );
}

/**
 * Rodada 24 (review): the user's own reading of the match (lane opponent, lane phase, team fight impact, key moments).
 * Saves only its parts of the form: the scoreboard saves the builds and the corrections apart.
 */
export function MatchForm({ id, form, champs, cat, onSaved, open = false }) {
  const pick = (x) => ({ oponente_rota: x?.oponente_rota, fase_rotas: x?.fase_rotas, impacto: x?.impacto, momentos: x?.momentos });
  const [f, setF] = useState(pick(form));
  const [saved, setSaved] = useState(true);
  const [error, setError] = useState(null);
  useEffect(() => { setF(pick(form)); setSaved(true); }, [id]); // eslint-disable-line react-hooks/exhaustive-deps
  const set = (patch) => { setF({ ...f, ...patch }); setSaved(false); };
  const moments = f.momentos ?? [];
  const setMoment = (i, patch) => set({ momentos: moments.map((m, k) => (k === i ? { ...m, ...patch } : m)) });
  const namesOf = (m) => {
    if (m.tipo === 'habilidade') return cat?.abilities[champs[m.quem]] ?? [];
    if (m.tipo === 'item') return cat?.items ?? [];
    if (m.tipo === 'runa') return cat?.runas ?? [];
    if (m.tipo === 'feitico') return cat?.feiticos ?? [];
    return [];
  };
  const save = async () => {
    try {
      setError(null);
      await api.put(`/api/partidas-importadas/${id}/anotacao`, {
        oponente_rota: f.oponente_rota ?? null, fase_rotas: f.fase_rotas ?? null, impacto: f.impacto ?? null, momentos: f.momentos ?? null,
      });
      setSaved(true);
      onSaved?.();
    } catch (e) {
      setError(e.message);
    }
  };
  const opp = f.oponente_rota ?? {};
  const lane = f.fase_rotas ?? {};
  return (
    <details className="real-form" open={open || !!form?.oponente_rota || !!form?.momentos?.length || undefined}>
      <summary><b>{t('real.form')}</b> <small className="muted">{t('real.formHelp')}</small></summary>
      <div className="row small">
        <label className="field">{t('real.laneOpp')}
          <select value={opp.jogador ?? ''} onChange={(e) => set({ oponente_rota: { ...opp, jogador: e.target.value || null } })}>
            <option value="">—</option>
            {KEYS.filter((k) => k[0] === 'i').map((k) => <option key={k} value={k}>{who(k, champs)}</option>)}
          </select>
        </label>
        <label className="field">{t('real.skill')}
          <select value={opp.habilidade ?? ''} onChange={(e) => set({ oponente_rota: { ...opp, habilidade: e.target.value ? Number(e.target.value) : null } })}>
            <option value="">—</option>{SCALE5.map((n) => <option key={n} value={n}>{n}</option>)}
          </select>
        </label>
        <label className="field">{t('real.laneHard')}
          <select value={lane.dificuldade ?? ''} onChange={(e) => set({ fase_rotas: { ...lane, dificuldade: e.target.value ? Number(e.target.value) : null } })}>
            <option value="">—</option>{SCALE5.map((n) => <option key={n} value={n}>{n}</option>)}
          </select>
        </label>
        <label className="field grow">{t('real.laneNote')}
          <input value={lane.nota ?? ''} onChange={(e) => set({ fase_rotas: { ...lane, nota: e.target.value } })} />
        </label>
      </div>

      <h5>{t('real.impact')} <small className="muted">{t('real.impactHelp')}</small></h5>
      <div className="real-impact small">
        {KEYS.map((k) => (
          <label key={k} className="field">{who(k, champs)}
            <select value={f.impacto?.[k] ?? ''} onChange={(e) => set({ impacto: { ...(f.impacto ?? {}), [k]: e.target.value === '' ? undefined : Number(e.target.value) } })}>
              <option value="">—</option>{IMPACT.map((n) => <option key={n} value={n}>{n > 0 ? `+${n}` : n}</option>)}
            </select>
          </label>
        ))}
      </div>

      <h5>{t('real.moments')} <small className="muted">{t('real.momentsHelp')}</small></h5>
      {moments.map((m, i) => {
        const list = `real-names-${id}-${i}`;
        return (
          <div key={i} className="row small real-moment">
            <select value={m.quem ?? ''} onChange={(e) => setMoment(i, { quem: e.target.value || null })} aria-label={t('real.who')}>
              <option value="">{t('real.who')}</option>{KEYS.map((k) => <option key={k} value={k}>{who(k, champs)}</option>)}
            </select>
            <select value={m.tipo ?? ''} onChange={(e) => setMoment(i, { tipo: e.target.value || null, nome: '' })} aria-label={t('real.kind')}>
              <option value="">{t('real.kind')}</option>{KINDS.map((k) => <option key={k} value={k}>{t(`real.kind.${k}`)}</option>)}
            </select>
            <datalist id={list}>{namesOf(m).map((n) => <option key={n} value={n} />)}</datalist>
            <input list={list} value={m.nome ?? ''} placeholder={t('real.what')} onChange={(e) => setMoment(i, { nome: e.target.value })} />
            <select multiple value={m.alvos ?? []} title={t('real.targets')} className="real-targets"
              onChange={(e) => setMoment(i, { alvos: [...e.target.selectedOptions].map((o) => o.value) })}>
              {KEYS.map((k) => <option key={k} value={k}>{who(k, champs)}</option>)}
            </select>
            <input value={m.impediu ?? ''} placeholder={t('real.prevented')} onChange={(e) => setMoment(i, { impediu: e.target.value })} />
            <select value={m.fase ?? ''} onChange={(e) => setMoment(i, { fase: e.target.value || null })} aria-label={t('real.phase')}>
              <option value="">{t('real.phase')}</option>{PHASES.map((k) => <option key={k} value={k}>{t(`real.phase.${k}`)}</option>)}
            </select>
            <input value={m.nota ?? ''} placeholder={t('real.note')} onChange={(e) => setMoment(i, { nota: e.target.value })} />
            <button type="button" className="link" onClick={() => set({ momentos: moments.filter((_, k) => k !== i) })}>✕</button>
          </div>
        );
      })}
      <button type="button" onClick={() => set({ momentos: [...moments, { fase: 'luta' }] })}>+ {t('real.addMoment')}</button>
      <div className="row">
        <button className="primary" disabled={saved} onClick={save}>{t('real.saveForm')}</button>
        {!saved && <small className="muted">{t('end.unsaved2')}</small>}
        {error && <span className="error">{error}</span>}
      </div>
    </details>
  );
}

// the bars of each player: the Dados screen's general view
/** The tooltip's total over the champions it lists (when the Dados cell itself was not read). */
const tipTotal = (x, view) => {
  const lines = x.dicas?.geral?.[view]?.linhas;
  return lines?.length ? lines.reduce((n, l) => n + (l.valor ?? 0), 0) : undefined;
};
const BARS = [
  { key: 'dano', label: 'real.sb.dealt', get: (x) => x.geral?.['Dano causado']?.valor ?? tipTotal(x, 'Dano causado'), tip: 'Dano causado' },
  { key: 'sofrido', label: 'real.sb.taken', get: (x) => x.geral?.['Total de dano sofrido']?.valor ?? tipTotal(x, 'Total de dano sofrido'), tip: 'Total de dano sofrido' },
  { key: 'cura', label: 'real.sb.healed', get: (x) => x.geral?.['Total de cura e Escudo']?.valor },
  { key: 'ouro', label: 'real.sb.gold', get: (x) => x.geral?.['Total de ouro']?.valor },
];
const DAMAGE_TYPES = ['fisico', 'magico', 'verdadeiro'];

/**
 * The bar's split by damage type, from the tooltip read over the Dados cell (Rodada 23, part 4.c): the champions it lists,
 * each with its physical / magic / true lengths. What the Dados total has beyond them (towers, minions, monsters) is "rest".
 */
const typesOf = (x, b, total) => {
  const lines = b.tip && x.dicas?.geral?.[b.tip]?.linhas;
  if (!lines?.length || total == null) return null;
  const sum = Object.fromEntries(DAMAGE_TYPES.map((k) => [k, lines.reduce((n, l) => n + (l.dano?.[k] ?? 0), 0)]));
  const typed = DAMAGE_TYPES.reduce((n, k) => n + sum[k], 0);
  if (!typed) return null;
  const rest = total - typed;
  return { ...sum, resto: rest > 0.02 * total ? rest : 0 };
};

/**
 * Rodada 24 (review): an imported match as the game's end screen: the result, the two teams side by side, each player
 * with the portrait cropped from the Dados view, the champion, the spells, the runes, the end items and the Dados
 * screen's bars. Everything the reader read is a button: the champion opens its confirmation (the reader's options,
 * any champion, "this is me"), an icon its correction; the build button marks an end build that misleads (sold or
 * swapped items) with the real one. The champions of many matches at once are confirmed in ChampionGroups.
 */
/**
 * The match as the game's end screen, with the reading's fixes. `embedded` (Rodada 29, the match screen's Equipamento
 * tab): no close button and no form below (the screen has its own tab for it); `onOpenScreen` adds the link to it.
 */
export default function RealMatchEditor({ id, onClose, onSaved, games = [], embedded = false, onOpenScreen }) {
  const [m, setM] = useState(null);
  const [cat, setCat] = useState(null);
  const [error, setError] = useState(null);
  const [edit, setEdit] = useState(null);   // {k, what: 'champ' | 'build' | 'itens' | 'runas' | 'feiticos', slot}
  const [note, setNote] = useState('');

  const take = (x) => { setM(x); setNote(x.nota ?? ''); };
  const load = async () => take(await api.get(`/api/partidas-importadas/${id}`));
  useEffect(() => {
    setError(null);
    setEdit(null);
    load().catch((e) => setError(e.message));
    loadCatalogs().then(setCat).catch(() => {});
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);

  const players = useMemo(() => Object.fromEntries((m?.jogadores ?? []).map((p) => [`${p.lado}${p.n}`, { ...p, x: parse(p.medidas) }])), [m]);
  const max = useMemo(() => Object.fromEntries(BARS.map((b) => [b.key, Math.max(1, ...Object.values(players).map((p) => b.get(p.x) ?? 0))])), [players]);
  if (error && !m) return <div className="error">{error}</div>;
  if (!m) return <p className="muted">{t('end.reading')}</p>;

  const form = m.anotacao ?? {};
  const champs = Object.fromEntries(KEYS.map((k) => [k, players[k]?.campeao ?? '']));
  const me = m.meu_indice ? `${m.meu_lado ?? 'a'}${m.meu_indice}` : null;
  const unconfirmed = KEYS.filter((k) => players[k]?.confirmado !== 1);
  const allFilled = KEYS.every((k) => champs[k]);

  const act = async (fn) => {
    setError(null);
    try {
      const x = await fn();
      if (x?.jogadores) take(x); else await load();
      onSaved?.();
    } catch (e) {
      setError(e.message);
    }
  };
  const summary = (body) => act(() => api.put(`/api/partidas-importadas/${id}/resumo`, body));
  const saveParts = (parts) => act(async () => { await api.put(`/api/partidas-importadas/${id}/anotacao`, parts); });
  const pickChampion = (k, c) => { setEdit(null); act(() => api.put(`/api/partidas-importadas/${id}/jogador/${k}`, { campeao: c })); };
  const link = (value) => act(async () => { await api.put(`/api/partidas-importadas/${id}/vinculo`, { liveGameId: value ? Number(value) : null }); });

  /** A player's slots of a kind: the correction if any, else the reading (with its doubts). */
  const slotsOf = (k, kind) => {
    let read = players[k]?.x.equipamento?.[kind] ?? [];
    let fix = form.correcoes?.[k]?.[kind];
    if (kind === 'itens') {
      read = itemSlots(read, (e) => e?.nome, cat?.boots);
      fix = fix && itemSlots(fix, (n) => n, cat?.boots);
    }
    const n = SLOTS[kind];
    const out = [];
    for (let i = 0; i < n; i++) {
      const r = read[i] ?? null;
      if (fix) out.push({ name: fix[i] ?? null, fixed: (fix[i] ?? null) !== (r?.nome ?? null), read: r });
      else out.push({ name: r?.nome ?? null, doubt: r?.distancia > DOUBT[kind], read: r });
    }
    return out;
  };
  const setFix = (k, kind, names) => {
    const mine = { ...(form.correcoes?.[k] ?? {}) };
    if (names == null) delete mine[kind]; else mine[kind] = names;
    const all = { ...(form.correcoes ?? {}) };
    if (Object.keys(mine).length) all[k] = mine; else delete all[k];
    setEdit(null);
    saveParts({ correcoes: Object.keys(all).length ? all : null });
  };
  const setBuild = (k, b) => {
    const all = { ...(form.builds ?? {}) };
    if (b) all[k] = b; else delete all[k];
    setEdit(null);
    saveParts({ builds: Object.keys(all).length ? all : null });
  };
  const toggle = (k, what, slot) => setEdit(edit && edit.k === k && edit.what === what && edit.slot === slot ? null : { k, what, slot });

  const player = (k) => {
    const p = players[k];
    if (!p) return null;
    const confirmed = p.confirmado === 1;
    const build = form.builds?.[k];
    const kills = p.x.dano_causado?.['Abates de Campeões']?.valor;
    const part = p.x.geral?.['Participação em confrontos de equipe']?.pct;
    const open = edit?.k === k ? edit : null;
    const clashes = exclusiveClashes(slotsOf(k, 'itens').map((s) => s.name), cat?.groups);
    return (
      <div key={k} className={`real-player${k === me ? ' me' : ''}${open ? ' editing' : ''}`}>
        <div className="real-player-row">
          {m.retratos?.[k] ? <img className="real-portrait" src={m.retratos[k]} alt="" width={52} height={52} /> : <ChampionAvatar name={champs[k]} size={52} />}
          <div className="real-player-main">
            <div className="real-player-top">
              <button type="button" className={`real-champ${confirmed ? '' : champs[k] ? ' guess' : ' missing'}`}
                title={confirmed ? t('real.sb.champConfirmed') : t('real.sb.champGuess')} onClick={() => toggle(k, 'champ')}>
                {champs[k] || t('real.sb.whoIs')}{!confirmed && <span className="real-q">?</span>}
              </button>
              {k === me && <span className="real-you">{t('calib.you')}</span>}
              <span className="real-kda muted">{kills != null ? t('real.sb.kills', { n: kills }) : ''}{part != null ? ` · ${part}% ${t('real.sb.part')}` : ''}</span>
            </div>
            <div className="real-player-gear">
              <Slots kind="feiticos" slots={slotsOf(k, 'feiticos')} cat={cat} sizes={[22]} open={open?.what === 'feiticos' ? open.slot : null} onOpen={(i) => toggle(k, 'feiticos', i)} />
              <Slots kind="runas" slots={slotsOf(k, 'runas')} cat={cat} sizes={[26, 18]} open={open?.what === 'runas' ? open.slot : null} onOpen={(i) => toggle(k, 'runas', i)} />
              <Slots kind="itens" slots={slotsOf(k, 'itens')} cat={cat} sizes={[28]} open={open?.what === 'itens' ? open.slot : null} onOpen={(i) => toggle(k, 'itens', i)} />
              <button type="button" className={`real-build-btn${build ? ' on' : ''}`} title={t('real.sb.buildHelp')} onClick={() => toggle(k, 'build')}>
                {build ? t(`real.sb.case.${build.caso}`) : t('real.sb.buildChanged')}
              </button>
              {clashes.length > 0 && (
                <span className="real-clash" title={clashes.map((c) => t('rule.exclusive', { group: c.group, items: c.items.join(', ') })).join('\n')}>
                  ⚠ {t('real.sb.clash')}
                </span>
              )}
            </div>
            {build?.itens?.length > 0 && (
              <div className="real-true-build small"><span className="muted">{t('real.sb.realBuild')}</span>
                {build.itens.map((n, i) => <span key={i} title={n}><GearIcon kind="itens" name={n} size={20} cat={cat} /></span>)}</div>
            )}
          </div>
        </div>
        <div className="real-bars">
          {BARS.map((b) => {
            const v = b.get(p.x);
            const split = typesOf(p.x, b, v);
            const parts = split ? [...DAMAGE_TYPES, 'resto'].filter((k) => split[k] > 0) : [];
            const lines = parts.map((k) => `${t(`real.sb.dmg.${k}`)}: ${num(split[k])} (${Math.round((100 * split[k]) / v)}%)`);
            const title = [`${t(b.label)}: ${num(v)}`, ...lines].join('\n');
            return (
              <div key={b.key} className={`real-bar ${b.key}`} title={title}>
                <span className="real-bar-label">{t(b.label)}</span>
                <span className="real-bar-track">
                  {split
                    ? parts.map((k) => <span key={k} className={`dmg-${k}`} style={{ width: `${(100 * split[k]) / max[b.key]}%` }} />)
                    : <span style={{ width: `${v == null ? 0 : (100 * v) / max[b.key]}%` }} />}
                </span>
                <span className="real-bar-value">{short(v)}</span>
              </div>
            );
          })}
        </div>
        {open?.what === 'champ' && (
          <ChampionEditor k={k} m={m} champ={champs[k]} cat={cat} me={me} onPick={(c) => pickChampion(k, c)}
            onMe={() => { setEdit(null); summary({ meu: k }); }} onClose={() => setEdit(null)} />
        )}
        {open && SLOTS[open.what] && (
          <SlotEditor key={`${open.what}${open.slot}`} kind={open.what} slot={open.slot} slots={slotsOf(k, open.what)} cat={cat}
            fixed={!!form.correcoes?.[k]?.[open.what]} onApply={(names) => setFix(k, open.what, names)}
            onReset={() => setFix(k, open.what, null)} onClose={() => setEdit(null)} />
        )}
        {open?.what === 'build' && <BuildEditor build={build} cat={cat} onSave={(b) => setBuild(k, b)} onClose={() => setEdit(null)} />}
      </div>
    );
  };

  const result = m.resultado;
  const enemyResult = result === 'vitoria' ? 'derrota' : result === 'derrota' ? 'vitoria' : null;
  return (
    <div className="real-match real-board">
      <div className="real-board-head">
        <button type="button" className={`real-result ${result ?? 'none'}`} title={t('real.sb.resultHelp')}
          onClick={() => summary({ resultado: result === 'vitoria' ? 'derrota' : 'vitoria' })}>
          {result ? t(`real.sb.${result}`) : t('real.sb.noResult')}
        </button>
        <div className="real-board-info">
          <div><strong>{when(m.data_hora) ?? m.pasta}</strong> <span className="muted">{m.tipo ?? ''}</span>{' '}
            <span className={`real-state ${m.estado}`}>{t(`real.state.${m.estado ?? 'confirmada'}`)}</span></div>
          <div className="row small">
            <label className="field-inline">{t('real.patch')}{' '}
              <select value={m.patch_manual ? m.patch ?? '' : ''} onChange={(e) => summary({ patch: e.target.value })}>
                <option value="">{m.patch_calendario ?? '—'} ({t('real.byDate')})</option>
                {(m.patches ?? []).map((p) => <option key={p} value={p}>{p}</option>)}
              </select>
            </label>
            <label className="field-inline">{t('real.followed')}{' '}
              <select value={m.live_game_id ?? ''} onChange={(e) => link(e.target.value)}>
                <option value="">{t('real.noFollowed')}</option>
                {games.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
              </select>
            </label>
            <input className="real-note" value={note} placeholder={t('real.note')} onChange={(e) => setNote(e.target.value)}
              onBlur={() => note !== (m.nota ?? '') && summary({ nota: note })} />
          </div>
        </div>
        <div className="real-board-actions">
          {unconfirmed.length > 0 && allFilled && (
            <button type="button" className="primary" title={t('real.sb.acceptHelp')}
              onClick={() => act(() => api.post(`/api/partidas-importadas/${id}/confirmar-campeoes`))}>{t('real.sb.accept', { n: unconfirmed.length })}</button>
          )}
          {unconfirmed.length > 0 && !allFilled && <span className="muted small">{t('real.sb.missing', { n: KEYS.filter((k) => !champs[k]).length })}</span>}
          {onOpenScreen && <button type="button" onClick={() => onOpenScreen(id)} title={t('rm.openScreenHelp')}>{t('rm.openScreen')}</button>}
          {!embedded && <button type="button" className="link" onClick={onClose}>{t('real.close')}</button>}
        </div>
      </div>
      <p className="muted small">{t('real.sb.help')}</p>
      <div className="real-dmg-legend">
        {[...DAMAGE_TYPES, 'resto'].map((k) => <span key={k} title={t(`real.sb.dmg.${k}`)}><i className={`dmg-${k}`} />{t(k === 'resto' ? 'real.sb.dmg.restoShort' : `real.sb.dmg.${k}`)}</span>)}
      </div>
      {error && <div className="error">{error}</div>}
      <div className="real-teams">
        <div className="real-team ally">
          <div className={`real-team-head ${result ?? ''}`}>{t('real.sb.allies')}{result ? ` · ${t(`real.sb.${result}`)}` : ''}</div>
          {KEYS.slice(0, 5).map(player)}
        </div>
        <div className="real-team enemy">
          <div className={`real-team-head ${enemyResult ?? ''}`}>{t('real.sb.enemies')}{enemyResult ? ` · ${t(`real.sb.${enemyResult}`)}` : ''}</div>
          {KEYS.slice(5).map(player)}
        </div>
      </div>
      {!embedded && <OutOfNormal id={id} />}
      {!embedded && <MatchForm id={id} form={m.anotacao} champs={champs} cat={cat} onSaved={onSaved} />}
    </div>
  );
}
