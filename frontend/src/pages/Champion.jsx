import { useRef, useState } from 'react';
import { api } from '../api.js';
import { currentLang, t } from '../i18n.js';
import { mmss, n0 } from '../format.js';
import { PUBLIC } from '../publicMode.js';
import { useBuild } from '../buildContext.jsx';
import { loadLine, loadPage, setEnemies, useIndex, useLoaded } from '../campeoes.js';
import { loadNotes, touched } from '../patchNotes.js';
import { adaptPath, enemiesOf, holds, myMatches, withItems } from '../championPage.js';
import { navigate, navigateFrom } from '../router.js';
import { findSpell, pageSlots, runeIcon, spellIcon } from '../runes.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import ChampionTraits from '../components/ChampionTraits.jsx';
import { EnemyBar, EnemyNumbers, useEnemyRows } from '../components/Enemies.jsx';
import ItemIcon from '../components/ItemIcon.jsx';
import { SignatureBlock } from '../components/Signature.jsx';
import { pointAt } from '../components/MomentPanels.jsx';
import RouteLink from '../components/RouteLink.jsx';
import { StatIcon } from '../components/StatIcon.jsx';
import { statLabel, statValue } from '../format.js';

const MINUTES = [5, 10, 15, 20, 25];
const STATS = ['Max Health', 'Armor', 'Magic Resistance', 'Attack Damage', 'Ability Power', 'Ability Haste', '% Attack Speed', '% Critical Rate'];

/** Points of a rule's reading with too few builds say nothing. */
const MIN_POINT = 30;

/** The path as it is bought: each item with its minute, how often it shows up and what it replaces. */
function ItemOrder({ items, path, line, itemsById, readItem }) {
  const minuteOf = new Map((line?.steps ?? []).filter((s) => !s.implied).map((s) => [s.itemId, s.minute]));
  return (
    <ol className="cp-order">
      {items.map((i) => {
        const name = itemsById.get(i.id)?.name ?? '';
        const known = [...path.itens, ...path.alternativas].find((x) => x.id === i.id);
        return (
          <li key={i.id} className={i.from ? 'swapped' : ''}>
            <button type="button" onClick={() => readItem(i.id)}>
              <ItemIcon id={i.id} size={52} />
              <span className="cp-when">{minuteOf.has(i.id) ? mmss(minuteOf.get(i.id)) : '–'}</span>
              <span className="cp-item">{name}</span>
              <small>
                {i.from ? t('cp.instead', { name: itemsById.get(i.from)?.name ?? '' })
                  : !known ? '' : path.proprias > 0 ? t('cp.itemOwn', { n: known.proprias, all: path.proprias })
                    : t('cp.itemPeers', { pct: n0(100 * known.parte) })}
              </small>
            </button>
          </li>
        );
      })}
    </ol>
  );
}

function Loadout({ build, from }) {
  const { runesReady } = useBuild();
  if (!runesReady) return null;
  const runes = pageSlots(build.runePage ?? {}).filter((x) => x.rune);
  const spells = (build.spells ?? []).map(findSpell).filter(Boolean);
  if (!runes.length && !spells.length) return null;
  return (
    <div className="cp-loadout" title={from && from !== 'campeao' ? t('cp.runesOf') : undefined}>
      {runes.map((x, i) => <img key={x.key} src={runeIcon(x.rune)} alt={x.rune.name} title={x.rune.name} width={i ? 30 : 40} height={i ? 30 : 40} />)}
      <span className="cp-sep" />
      {spells.map((s) => <img key={s.name} className="spell" src={spellIcon(s)} alt={s.name} title={s.name} width={32} height={32} />)}
    </div>
  );
}

/** One situation: when, what goes out and in, and the count that sustains it. */
function Change({ change, rule, on, itemsById }) {
  const points = rule.pontos.filter((p) => p.builds >= MIN_POINT);
  const [a, b] = [points[0], points[points.length - 1]];
  const name = (id) => itemsById.get(id)?.name ?? '';
  return (
    <li className={on ? 'on' : ''}>
      <p className="cp-if"><strong>{t(`cp.rule.${rule.chave}`, { n: rule.aPartirDe })}</strong>{on && <span className="cp-now">{t('cp.on')}</span>}</p>
      {change.trocas.map((s) => (
        <p key={s.sai} className="cp-swap">
          <span><ItemIcon id={s.sai} size={30} /><s>{name(s.sai)}</s></span>
          <span><span aria-hidden="true">→</span><ItemIcon id={s.entra} size={30} /><strong>{name(s.entra)}</strong></span>
        </p>
      ))}
      {change.trocas.length === 0 && <p className="cp-swap">{t('cp.has', { items: change.jaTem.map(name).join(', ') })}</p>}
      {a && b && a !== b && (
        <p className="muted small">
          {t(`cp.why.${rule.chave}`, { a: n0(100 * a.mean), x: a.enemies, b: n0(100 * b.mean), y: b.enemies })}{' '}{t('cp.whyBase', { n: n0(rule.builds) })}
        </p>
      )}
    </li>
  );
}

/** The newest patch touched this champion or an item of its build: said once, with the way to the change. */
function PatchLine({ name, items, itemsById }) {
  const { value } = useLoaded(loadNotes, 'notas-patch');
  const last = value?.[0];
  const names = last ? touched(last, name, items.map((i) => itemsById.get(i.id)?.name)) : [];
  if (!names.length) return null;
  return <p className="cp-patch"><RouteLink to="/laboratorio/patches" back={name}>{t('patch.changed', { patch: last.patch, names: names.join(', ') })}</RouteLink></p>;
}

function Numbers({ line, minute, setMinute, damage }) {
  const p = pointAt(line?.series, minute);
  if (!p) return <p className="muted">{t('app.loading')}</p>;
  const stats = STATS.filter((s) => (p.total[s] ?? 0) > 0.05);
  return (
    <section className="cp-block">
      <div className="spread">
        <h3>{t('cp.numbers')}</h3>
        <div className="seg" role="group" aria-label={t('cp.at')}>
          {MINUTES.map((m) => <button key={m} type="button" aria-pressed={minute === m} onClick={() => setMinute(m)}>{mmss(m)}</button>)}
        </div>
      </div>
      <dl className="cp-stats big">
        <div><dt>{t('cp.holdsPhysical')}</dt><dd>{n0(holds({}, p.total, 'fisico'))}</dd></div>
        <div><dt>{t('cp.holdsMagic')}</dt><dd>{n0(holds({}, p.total, 'magico'))}</dd></div>
      </dl>
      <dl className="cp-stats">
        {stats.map((s) => <div key={s}><dt><StatIcon stat={s} size={14} />{statLabel(s)}</dt><dd>{statValue(s, p.total[s])}</dd></div>)}
      </dl>
      <p className="muted small">{t('cp.level', { n: p.level })}. {t('cp.numbersHelp')}</p>
      <h4>{t('cp.vs', { time: mmss(minute) })}</h4>
      <EnemyNumbers total={p.total} damage={damage} minute={minute} />
    </section>
  );
}

function MyMatches({ name, index }) {
  const { value } = useLoaded(() => api.get('/api/partidas-reais'), 'partidas');
  if (!value) return null;
  const m = myMatches(value, name);
  const codes = new Map((index?.campeoes ?? []).map((c) => [c.nome, c.codigo]));
  return (
    <section className="cp-block">
      <div className="spread">
        <h3>{t('cp.matches')}</h3>
        {m.all > 0 && <span className="muted">{t('cp.matchesSum', { w: m.wins, l: m.losses })}</span>}
      </div>
      {m.all === 0 && <p className="muted">{t('cp.matchesNone')}</p>}
      <ul className="cp-matches">
        {m.last.map((x) => {
          const foes = enemiesOf(x);
          return (
            <li key={x.id}>
              <RouteLink to={`/partidas/${x.id}`} back={name} className="cp-match">
                <strong className={x.resultado === 'vitoria' ? 'win' : 'loss'}>{t(x.resultado === 'vitoria' ? 'cp.win' : 'cp.loss')}</strong>
                <small className="muted">{x.data_hora ? new Date(x.data_hora).toLocaleDateString(currentLang() === 'en' ? 'en-US' : 'pt-BR', { day: 'numeric', month: 'short' }) : ''}</small>
              </RouteLink>
              <button type="button" className="cp-foes" title={t('cp.matchUse')} aria-label={`${t('cp.matchUse')}: ${foes.join(', ')}`}
                onClick={() => { setEnemies(foes.map((f) => codes.get(f)).filter(Boolean)); window.scrollTo({ top: 0, behavior: 'smooth' }); }}>
                {foes.map((f) => <ChampionAvatar key={f} name={f} size={28} />)}
              </button>
            </li>
          );
        })}
      </ul>
      {m.all > 0 && <RouteLink to="/partidas/lista" back={name}>{t('cp.matchesAll')}</RouteLink>}
    </section>
  );
}

function Guides({ page, onOpen, onMake }) {
  const { value } = useLoaded(() => api.get(`/api/guides?unit=${page.codigo}`), `g${page.codigo}`);
  const list = value ?? [];
  return (
    <section className="cp-block">
      <h3>{t('cp.guides')}</h3>
      {list.length === 0 ? <p className="muted">{t('cp.guidesNone')}</p>
        : <ul className="cp-guides">{list.map((g) => <li key={g.id}>{g.name}</li>)}</ul>}
      <button type="button" onClick={list.length ? onOpen : onMake}>{t(list.length ? 'cp.guidesOpen' : 'cp.guidesMake')}</button>
    </section>
  );
}

/**
 * A champion's page (docs/reconstrucao.md): the build of the real matches, adapted to the enemies chosen, what sustains
 * each swap, the numbers against each one, its guides and the user's matches with it.
 */
export default function Champion({ code, onReadItem }) {
  const { itemsById, meta, folders, openDraft } = useBuild();
  const index = useIndex().value;
  // a classification corrected asks the page again; until it comes, the one before stays on the screen
  const [rev, setRev] = useState(0);
  const { value: fresh, error } = useLoaded(() => loadPage(code), `${code}#${rev}`);
  const shown = useRef(null);
  if (fresh) shown.current = fresh;
  const page = fresh ?? (shown.current?.codigo === code ? shown.current : null);
  const enemies = useEnemyRows();
  const [which, setWhich] = useState({});
  const [minute, setMinute] = useState(15);
  const path = page?.caminhos[Math.min(which[code] ?? 0, page.caminhos.length - 1)];
  const rules = index?.regras ?? [];
  const adapted = path ? adaptPath(path, rules, enemies) : null;
  const build = path ? withItems(path.build, adapted.items) : null;
  const { value: line } = useLoaded(() => loadLine(build), build ? JSON.stringify(build) : null);

  if (error) return <div className="main"><p className="notice error">{error.message}</p></div>;
  if (!page) return <div className="main"><p className="muted" role="status">{t('app.loading')}</p></div>;

  const folderId = (folders.find((f) => !f.readOnly) ?? folders[0])?.id;
  const go = (to) => {
    if (openDraft({ ...(build ?? { name: page.nome, unitCode: page.codigo, goldPerMin: 700, xpPerMin: 700, steps: [] }), folderId })) navigateFrom(to, null, page.nome);
  };
  const changes = (path?.muda ?? []).map((m) => ({ m, rule: rules.find((r) => r.chave === m.regra) })).filter((x) => x.rule);
  const swapped = adapted?.items.some((i) => i.from);
  const traits = <ChampionTraits key={page.codigo} name={page.nome} itemName={(id) => itemsById.get(id)?.name ?? ''} onChanged={() => setRev((n) => n + 1)} />;
  return (
    <div className="main cp">
      <button type="button" className="link cp-back" onClick={() => navigate('/campeoes/lista')}>‹ {t('cp.back')}</button>
      <header className="cp-head">
        <ChampionAvatar name={page.nome} size={88} />
        <div>
          <h2>{page.nome}</h2>
          <p className="cp-tags">
            <span>{t(`class.${page.classe}`)}</span>
            {page.rotas.map((r) => <span key={r}>{t(`lane.${r}`)}</span>)}
            {page.dano && <span className={`dmg dmg-${page.dano}`}>{t(`cp.damage.${page.dano}`)}</span>}
          </p>
          <p className="muted">{t(`cp.origin.${page.origem}`, { n: page.builds })}</p>
          <PatchLine name={page.nome} items={path?.itens ?? []} itemsById={itemsById} />
        </div>
      </header>

      {!path && <section className="cp-block"><p>{t('cp.empty')}</p><button type="button" className="primary" onClick={() => go('/build/compras')}>{t('cp.newBuild')}</button></section>}
      {!path && traits}
      {path && (
        <>
          {page.caminhos.length > 1 && (
            <div className="seg cp-paths" role="group" aria-label={t('cp.path')}>
              {page.caminhos.map((c, i) => (
                <button key={c.arquetipo} type="button" aria-pressed={c === path} onClick={() => setWhich((w) => ({ ...w, [code]: i }))}>
                  {c.nome}<small>{n0(100 * c.parte)}%</small>
                </button>
              ))}
            </div>
          )}
          <section className="cp-block cp-main">
            <EnemyBar />
            <h3>{t(swapped ? 'cp.buildFor' : 'cp.build')}</h3>
            <ItemOrder items={adapted.items} path={path} line={line} itemsById={itemsById} readItem={onReadItem} />
            <div className="cp-foot">
              <Loadout build={build} from={page.runasDe} />
              <button type="button" className="primary" onClick={() => go('/build/compras')}>{t('cp.open')}</button>
            </div>
            <p className="muted small">{t('cp.timing', { gold: meta.startingGold })}</p>
          </section>

          <div className="cp-cols">
            <div>
              <section className="cp-block">
                <h3>{t('cp.changes')}</h3>
                {changes.length === 0 && <p className="muted">{t('cp.changesNone')}</p>}
                <ul className="cp-changes">
                  {changes.map(({ m, rule }) => <Change key={rule.chave} change={m} rule={rule} itemsById={itemsById} on={adapted.active.some((a) => a.rule === rule.chave)} />)}
                </ul>
              </section>
              <SignatureBlock key={page.codigo} code={page.codigo} minute={minute} itemsById={itemsById} readItem={onReadItem}
                ids={[...path.itens, ...path.alternativas].filter((i) => !i.bota).map((i) => i.id)} />
              <Numbers line={line} minute={minute} setMinute={setMinute} damage={page.dano} />
            </div>
            <aside>
              {!PUBLIC && <MyMatches name={page.nome} index={index} />}
              <Guides page={page} onOpen={() => go('/build/guias')} onMake={() => go('/build/guias')} />
              {traits}
              {path.alternativas.length > 0 && (
                <section className="cp-block">
                  <h3>{t('cp.alternatives')}</h3>
                  <ul className="cp-alts">
                    {path.alternativas.map((i) => (
                      <li key={i.id}>
                        <button type="button" onClick={() => onReadItem(i.id)}>
                          <ItemIcon id={i.id} size={32} /><span>{itemsById.get(i.id)?.name}</span>
                          <small className="muted">{path.proprias > 0 ? t('cp.itemOwn', { n: i.proprias, all: path.proprias }) : t('cp.itemPeers', { pct: n0(100 * i.parte) })}</small>
                        </button>
                      </li>
                    ))}
                  </ul>
                </section>
              )}
            </aside>
          </div>
        </>
      )}
    </div>
  );
}
