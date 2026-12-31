import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { fullText } from '../guideWords.js';
import { asPlan, forDraft, isVariation, joinVariations, marked, newVariation, PLAN_GUIDE, planGuide, possibleSigns, trueSigns } from '../planVariations.js';
import { enemyOf, teamKey } from '../liveGame.js';
import { loadoutOn } from '../guideTree.js';
import { draftOf, useAnswers } from '../useAnswers.js';
import ItemIcon from './ItemIcon.jsx';
import RuneEditor from './RuneEditor.jsx';
import { Loadout } from './guide/GuideMenus.jsx';
import LooseBuilds from './guide/LooseBuilds.jsx';
import { useAnalysis } from './obs/Analysis.jsx';
import '../pages/guides.css';
import './livePlan.css';

const NONE = [];

/**
 * "Para a próxima vez", under the analysis of a match (docs/ao-vivo-obs.md): what the user would do differently, and against
 * which draft. Kept in the guide "Meus planos" of the champion; the ones a draft like this calls for are here too, to be
 * changed. Nothing of it goes to the stream.
 */
export default function PlanVariations({ data, byId, items, profiles }) {
  const a = useAnalysis(data, byId);
  const me = a?.m?.me;
  const code = profiles.find((p) => p.name === me?.player.champion)?.code;
  if (!code) return null;
  return <Editor key={`${data.jogo.id}${code}`} a={a} me={me} code={code} byId={byId} items={items} />;
}

function Editor({ a, me, code, byId, items }) {
  const { game } = a;
  const [guide, setGuide] = useState(undefined);      // undefined = being read, null = the champion has none yet
  const [touched, setTouched] = useState(NONE);       // the ones written or changed here, as they are now
  const [gone, setGone] = useState(NONE);
  const [msg, setMsg] = useState(null);
  const [runes, setRunes] = useState(null);           // the one whose page is being changed
  useEffect(() => {
    let live = true;
    api.get(`/api/guides?unit=${encodeURIComponent(code)}`).then((g) => live && setGuide(planGuide(g))).catch((e) => live && setMsg(e.message));
    return () => { live = false; };
  }, [code]);

  const kept = useMemo(() => (guide?.hipoteses ?? NONE).filter(isVariation), [guide]);
  const draft = draftOf(game, me, game[teamKey(me.side)], game[teamKey(enemyOf(me.side))]);
  const possible = useMemo(() => possibleSigns({ opponent: draft.adversario, enemies: draft.inimigos }), [game]); // eslint-disable-line react-hooks/exhaustive-deps
  const answers = useAnswers([...possible, ...kept.flatMap((x) => x.contra.sinais ?? [])], draft);
  const signs = answers ? trueSigns(possible, answers) : NONE;

  const all = joinVariations(kept, touched, gone);
  const here = (x) => x.contra.jogo === game.id;
  const like = answers ? forDraft(all.filter((x) => !here(x)), answers).map((r) => r.x) : NONE;
  const shown = all.filter((x) => here(x) || like.includes(x) || touched.includes(x));

  // saved a moment after the last change, over the guide as it is then: the plan may have been kept meanwhile
  const work = useRef(null);
  const timer = useRef(null);
  const save = async () => {
    clearTimeout(timer.current);
    const w = work.current;
    work.current = null;
    if (!w) return;
    try {
      const mine = planGuide(await api.get(`/api/guides?unit=${encodeURIComponent(code)}`));
      const hipoteses = joinVariations(mine?.hipoteses, w.touched.filter((x) => x.nodes.length || x.nota.trim()), w.gone);
      if (mine) await api.put(`/api/guides/${mine.id}`, { ...mine, hipoteses });
      else if (hipoteses.length) await api.post('/api/guides', { unitCode: code, name: PLAN_GUIDE, nodes: [], hipoteses, publico: false });
      setMsg(t('plan.kept', { name: PLAN_GUIDE }));
    } catch (e) {
      work.current ??= w;       // tried again with the next change, or when the screen is left
      setMsg(e.message);
    }
  };
  useEffect(() => () => { save(); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const put = (nextTouched, nextGone = gone) => {
    setTouched(nextTouched);
    setGone(nextGone);
    setMsg(null);
    work.current = { touched: nextTouched, gone: nextGone };
    clearTimeout(timer.current);
    timer.current = setTimeout(save, 800);
  };
  const change = (list) => {
    const old = new Map(shown.map((x) => [x.id, x]));
    const changed = list.filter((x) => old.get(x.id) !== x);
    const lost = shown.filter((x) => !list.some((y) => y.id === x.id)).map((x) => x.id);
    put([...touched.filter((x) => !lost.includes(x.id) && !changed.some((y) => y.id === x.id)), ...changed], [...gone, ...lost]);
  };
  const one = (x, patch) => change(shown.map((y) => (y === x ? { ...x, ...patch } : y)));

  const add = (from) => change([...shown, newVariation(t('var.name', { name: draft.adversario ?? me.player.champion, n: shown.length + 1 }), from, {
    jogo: game.id, em: new Date().toISOString(), venceu: a.won, adversario: draft.adversario, inimigos: draft.inimigos, sinais: marked(signs),
  })]);
  const load = { page: a.m.load.page, spells: a.m.load.spells };
  const planned = a.m.read.items.map((x) => x.itemId);
  const ready = guide !== undefined && answers != null;

  const editing = runes && shown.find((x) => x.id === runes);
  if (editing) {
    const page = loadoutOn(editing.nodes).page ?? load.page;
    const setPage = (p) => one(editing, { nodes: [{ id: `r${editing.id}`, kind: 'decisao', decision: 'runas', itemId: null, runePage: p }, ...editing.nodes.filter((n) => n.decision !== 'runas')] });
    return <RuneEditor page={page} onChange={setPage} onClose={() => setRunes(null)} />;
  }
  const words = { title: t('var.title'), help: t('var.help') };
  const starts = (
    <>
      <button type="button" disabled={!ready || !a.made.length} onClick={() => add({ items: a.made, ...load })}>+ {t('var.fromMade')}</button>
      <button type="button" disabled={!ready || !planned.length} onClick={() => add({ items: planned, ...load })}>+ {t('var.fromPlan')}</button>
      {msg && <span className="small muted" role="status">{msg}</span>}
    </>
  );
  return (
    <LooseBuilds list={shown} items={items} byId={byId} unitCode={code} onChange={change} words={words} starts={starts}
      extra={(x) => <About {...{ x, signs: here(x) ? signs : NONE, byId }} onChange={(patch) => one(x, patch)} onRunes={() => setRunes(x.id)} />} />
  );
}

/** A variation's page, the user's words about it and which signs of the draft bring it back. */
function About({ x, signs, byId, onChange, onRunes }) {
  const { page, spells } = loadoutOn(x.nodes);
  const own = x.contra.sinais ?? [];
  const choices = [...signs, ...own.filter((s) => !signs.some((y) => y.id === s.id))];
  const has = (s) => own.some((y) => y.id === s.id);
  const flip = (s) => onChange({ contra: { ...x.contra, sinais: has(s) ? own.filter((y) => y.id !== s.id) : [...own, s] } });
  return (
    <div className="lb-about">
      <button type="button" className="lp-load" title={t('var.runes')} aria-label={t('var.runes')} onClick={onRunes}>{page ? <Loadout page={page} spells={spells} size={26} all /> : t('var.runes')}</button>
      <textarea rows={2} value={x.nota ?? ''} maxLength={400} placeholder={t('var.notePh')} aria-label={t('var.note')} onChange={(e) => onChange({ nota: e.target.value })} />
      <div className="lb-signs" role="group" aria-label={t('var.when')}>
        <span className="small muted">{t('var.when')}</span>
        {choices.map((s) => <button key={s.id} type="button" className={has(s) ? 'on' : ''} aria-pressed={has(s)} onClick={() => flip(s)}>{fullText(s, (id) => byId.get(id)?.name ?? '')}</button>)}
      </div>
      <p className={`small ${own.length ? 'muted' : 'se-warn'}`}>{t(own.length ? 'var.whenHelp' : 'var.never')}</p>
    </div>
  );
}

/** In the plan of the match being followed: what the user wrote for a draft like this one. */
export function Remembered({ guides, game, me, nodes, byId, onWay, onPlan }) {
  const list = useMemo(() => (planGuide(guides)?.hipoteses ?? NONE).filter(isVariation), [guides]);
  const draft = draftOf(game, me, game[teamKey(me.side)], game[teamKey(enemyOf(me.side))]);
  const answers = useAnswers(useMemo(() => list.flatMap((x) => x.contra.sinais ?? []), [list]), list.length ? draft : null);
  const found = answers ? forDraft(list, answers) : NONE;
  const [all, setAll] = useState(false);
  if (!found.length) return null;
  const inPlan = JSON.stringify(nodes);
  return (
    <section className="lp-back" aria-label={t('var.found')}>
      <h5>{t('var.found')}</h5>
      {found.slice(0, all ? found.length : 2).map(({ x, hit }) => {
        const { page, spells } = loadoutOn(x.nodes);
        const used = inPlan.includes(JSON.stringify(x.nome));
        return (
          <div key={x.id} className="lp-back-one">
            <strong>{x.nome}</strong>
            <span className="lp-back-items"><Loadout page={page} spells={spells} size={24} />{x.nodes.filter((n) => n.itemId != null).map((n) => <ItemIcon key={n.id} id={n.itemId} size={30} />)}</span>
            {x.nota && <p>{x.nota}</p>}
            <small className="muted">{t('var.because', { v: hit.map((s) => fullText(s, (id) => byId.get(id)?.name ?? '')).join(' · ') })}{x.contra.venceu != null && ` ${t(x.contra.venceu ? 'var.afterWin' : 'var.afterLoss')}`}</small>
            <span className="lp-back-do">
              <button type="button" className="primary" title={t('var.useHelp')} onClick={() => onPlan(asPlan(nodes, x))}>{t('var.use')}</button>
              <button type="button" disabled={used} title={t('loose.toWayHelp')} onClick={() => onWay(x)}>{t(used ? 'var.inPlan' : 'loose.toWay')}</button>
            </span>
          </div>
        );
      })}
      {found.length > 2 && !all && <button type="button" className="link" onClick={() => setAll(true)}>{t('var.more', { n: found.length - 2 })}</button>}
    </section>
  );
}
