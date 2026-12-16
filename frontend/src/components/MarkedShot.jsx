import { t } from '../i18n.js';

const ZOOM = 120;   // the enlarged crop's height, px
const MAX_W = 520;  // and its widest
const ASPECT = 2756 / 1268;   // the game's screens (the reader's coordinates)
const PAD = 0.6;    // the margin around a box in its enlarged crop, as a share of the box
const pct = (v) => `${(v * 100).toFixed(3)}%`;

/** One box enlarged: the screen as a background, cut to the box and a margin around it, the box outlined inside. */
function Zoom({ src, box, caption }) {
  const { x, y, w, h } = box;
  const padX = w * PAD;
  const padY = h * PAD;
  const z = { x: x - padX, y: y - padY, w: w + 2 * padX, h: h + 2 * padY };
  // ZOOM px tall, unless a wide box (a Dados cell) would pass MAX_W: then MAX_W wide
  const ratio = (z.w * ASPECT) / z.h;
  const width = Math.min(MAX_W, ZOOM * ratio);
  const hh = width / ratio;
  return (
    <div className="review-zoom-row">
      <span className="review-zoom" style={{ width, height: hh, backgroundImage: `url(${src})`,
        backgroundSize: `${width / z.w}px ${hh / z.h}px`, backgroundPosition: `${(-z.x * width) / z.w}px ${(-z.y * hh) / z.h}px` }}>
        <span className="review-box" style={{ left: pct(padX / z.w), top: pct(padY / z.h), width: pct(w / z.w), height: pct(h / z.h) }} />
      </span>
      {caption && <small className="muted">{caption}</small>}
    </div>
  );
}

/**
 * A game screen with the places the reader read outlined on it (boxes as fractions of the screen), and each place
 * enlarged below with its caption: what exactly was read. `link` opens the screen whole in a new tab.
 */
export default function MarkedShot({ src, boxes = [], link = false, onMissing }) {
  const img = <img className="review-print" src={src} alt="" loading="lazy" onError={onMissing} />;
  return (
    <div className="review-shot">
      <div className="review-print-wrap">
        {link ? <a href={src} target="_blank" rel="noreferrer">{img}</a> : img}
        {boxes.map((b, i) => (
          <span key={i} className="review-box" style={{ left: pct(b.box.x), top: pct(b.box.y), width: pct(b.box.w), height: pct(b.box.h) }} />
        ))}
      </div>
      {boxes.map((b, i) => <Zoom key={i} src={src} box={b.box} caption={b.caption ?? (b.label ? t('fix.regionOf', { what: b.label }) : null)} />)}
    </div>
  );
}
