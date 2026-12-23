import { t } from '../i18n.js';
import { LAB_GROUPS } from '../routes.js';
import { ROUTES, navigate } from '../router.js';
import { CAIXA } from '../publicMode.js';
import RouteLink from '../components/RouteLink.jsx';

const groups = () => LAB_GROUPS.map(([key, subs]) => [key, subs.filter((s) => ROUTES.laboratorio.includes(s))]).filter(([, subs]) => subs.length);

/** The laboratory's first page: every tool that is not part of choosing a build, by what it is for. */
export default function Lab() {
  return (
    <div className="main lab">
      <h2 className="home-title">{t(CAIXA ? 'lab.titleMais' : 'lab.title')}</h2>
      {!CAIXA && <p className="muted">{t('lab.lead')}</p>}
      {groups().map(([key, subs]) => (
        <section key={key}>
          {!CAIXA && <h3>{t(`lab.group.${key}`)}</h3>}
          <ul className="lab-list">
            {subs.map((s) => (
              <li key={s}>
                <RouteLink to={`/laboratorio/${s}`} className="lab-item"><strong>{t(`sub.laboratorio.${s}`)}</strong><span>{t(`lab.${s}`)}</span></RouteLink>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}

/** Inside a tool: the way back to the list and the straight way to another one. */
export function LabBar({ sub }) {
  return (
    <>
      <RouteLink to="/laboratorio/inicio">‹ {t(CAIXA ? 'super.mais' : 'lab.all')}</RouteLink>
      <label className="lab-go">
        <span className="sr">{t('lab.go')}</span>
        <select value={sub} onChange={(e) => navigate(`/laboratorio/${e.target.value}`)}>
          {groups().map(([key, subs]) => (
            <optgroup key={key} label={t(`lab.group.${key}`)}>{subs.map((s) => <option key={s} value={s}>{t(`sub.laboratorio.${s}`)}</option>)}</optgroup>
          ))}
        </select>
      </label>
    </>
  );
}
