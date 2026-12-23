import { t } from '../i18n.js';
import { useIndex } from '../campeoes.js';

const BLOCKS = [['data', 4], ['how', 3]];

/** The site's "Sobre": where the numbers come from, what is counted and what is simulated, what stays in the browser. */
export default function SiteAbout() {
  const { value } = useIndex();
  return (
    <div className="main site-about">
      <h2 className="home-title">{t('site.title')}</h2>
      <p>{t('site.lead')}</p>
      {BLOCKS.map(([key, n]) => (
        <section key={key}>
          <h3>{t(`site.${key}`)}</h3>
          <ul>
            {Array.from({ length: n }, (_, i) => (
              <li key={i}>{t(`site.${key}.${i + 1}`, { patch: value?.patch ?? '…', matches: value?.partidas ?? '…', builds: value?.builds ?? '…' })}</li>
            ))}
          </ul>
        </section>
      ))}
      <h3>{t('site.yours')}</h3>
      <p>{t('site.yoursText')}</p>
      <p className="muted">{t('site.legal')}</p>
    </div>
  );
}
