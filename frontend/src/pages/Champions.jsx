import { t } from '../i18n.js';
import { useIndex } from '../campeoes.js';
import { useBuild } from '../buildContext.jsx';
import { navigate } from '../router.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import { ChampionSearch } from '../components/ChampionBrowser.jsx';
import ItemIcon from '../components/ItemIcon.jsx';
import RouteLink from '../components/RouteLink.jsx';
import { n0 } from '../format.js';

/** How many builds of the user make a champion one of "yours", and how many of those are shown. */
const MINE = 3;
const MINE_SHOWN = 6;

function Tile({ c, itemsById }) {
  const items = c.itens.filter((id) => !itemsById.get(id)?.tabs?.includes('Botas')).slice(0, 3);
  return (
    <li>
      <RouteLink to={`/campeoes/${c.codigo}`} className="cb-tile">
        <ChampionAvatar name={c.nome} size={64} />
        <span className="cb-text">
          <span className="cb-name">{c.nome}</span>
          <span className="cb-items" aria-hidden="true">{items.map((id) => <ItemIcon key={id} id={id} size={22} />)}</span>
          <small className="muted">{c.origem === 'reais' ? t('home.own', { n: c.builds }) : t('home.peers')}</small>
        </span>
      </RouteLink>
    </li>
  );
}

/** The app's front door: a champion, and its page answers what to build and when it changes. */
export default function Champions() {
  const { value, error } = useIndex();
  const { itemsById } = useBuild();
  if (error) return <div className="main"><p className="notice error">{error.message}</p></div>;
  if (!value) return <div className="main home"><h2 className="home-title">{t('home.title')}</h2><p className="muted" role="status">{t('app.loading')}</p></div>;
  const mine = value.campeoes.filter((c) => (c.minhas ?? 0) >= MINE).sort((a, b) => b.minhas - a.minhas).slice(0, MINE_SHOWN);
  const grid = (list) => <ul className="cb-grid">{list.map((c) => <Tile key={c.codigo} c={c} itemsById={itemsById} />)}</ul>;
  return (
    <div className="main home">
      <h2 className="home-title">{t('home.title')}</h2>
      <ChampionSearch list={value.campeoes} autoFocus={window.matchMedia('(hover: hover)').matches} onEnter={(c) => navigate(`/campeoes/${c.codigo}`)}>
        {(list, searching) => (
          <>
            {!searching && mine.length > 0 && <><h3>{t('home.mine')}</h3>{grid(mine)}<h3>{t('home.all')}</h3></>}
            {searching && <p className="muted small" role="status">{t('home.found', { n: list.length })}</p>}
            {grid(list)}
          </>
        )}
      </ChampionSearch>
      <p className="muted small">{t('home.base', { patch: value.patch, builds: n0(value.builds), matches: n0(value.partidas) })}</p>
    </div>
  );
}
