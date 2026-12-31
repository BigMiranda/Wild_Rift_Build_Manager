import { t } from '../../i18n.js';
import { cameraUrl } from '../../obsScene.js';

/**
 * The cameras the app draws by itself (an area with a link, e.g. VDO.Ninja's): each one's page stays loaded while the scene
 * is up and only changes place, for loading it again would drop the picture. `live` = the page on air; the editor's preview
 * draws a placeholder, not a second connection. `closed`: nobody sees nor hears them (one that gives sound is let go of).
 */
export default function Cameras({ scene, areas, live, closed = false }) {
  return scene.livres.filter((a) => a.on).map((a) => {
    const src = cameraUrl(a.link, a.som);
    if (!src || (closed && a.som)) return null;
    const b = !closed && areas.find((x) => x.id === a.id);
    const place = b ? { left: b.x, top: b.y, width: b.w, height: b.h } : { left: 0, top: 0, width: 320, height: 180, visibility: 'hidden' };
    return live
      ? <iframe key={a.id} className={`ob-camera${a.recorte ? ' recorte' : ''}`} style={place} src={src} title={a.nome} allow="autoplay" />
      : <div key={a.id} className="ob-camera longe" style={place}><span style={{ fontSize: Math.min(place.width / 14, 40) }}>{a.nome || t('cam.name')}</span></div>;
  });
}

/** Green out, whatever is on air under it: what is greener than it is red or blue gets see-through. */
export const GreenKey = () => (
  <svg width="0" height="0" aria-hidden="true" style={{ position: 'absolute' }}>
    <filter id="ob-verde" colorInterpolationFilters="sRGB">
      <feColorMatrix type="matrix" values="1 0 0 0 0  0.35 0.3 0.35 0 0  0 0 1 0 0  2.2 -4.4 2.2 0 1.9" />
    </filter>
  </svg>
);
