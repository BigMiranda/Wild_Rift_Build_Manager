/** Sparks thrown by a blow, shared by the purchase and the hammer that follows the mouse. */

/** `n` sparks from a point, `force` px a second. */
export function burst(sparks, n, x, y, force, up = true) {
  for (let i = 0; i < n; i++) {
    const a = up ? -Math.PI * (0.08 + 0.84 * Math.random()) : Math.random() * 2 * Math.PI;
    const v = force * (0.25 + Math.random());
    sparks.push({ x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v, life: 0.35 + Math.random() * 0.5, age: 0, size: 1 + Math.random() * 2 });
  }
}

/** Moves and draws them; true while any is alive. */
export function flySparks(g, sparks, dt, k = 1) {
  g.clearRect(0, 0, g.canvas.width, g.canvas.height);
  g.lineCap = 'round';
  for (let i = sparks.length - 1; i >= 0; i--) {
    const s = sparks[i];
    s.age += dt;
    if (s.age >= s.life) { sparks.splice(i, 1); continue; }
    s.vy += 900 * k * dt;
    s.x += s.vx * dt;
    s.y += s.vy * dt;
    const f = 1 - s.age / s.life;
    g.strokeStyle = f > 0.6 ? `rgba(255, 236, 190, ${f})` : `rgba(245, ${Math.round(90 + 130 * f)}, 50, ${f})`;
    g.lineWidth = s.size * k * (0.5 + f / 2);
    g.beginPath();
    g.moveTo(s.x, s.y);
    g.lineTo(s.x - s.vx * 0.03, s.y - s.vy * 0.03);
    g.stroke();
  }
  return sparks.length > 0;
}

const COOLS = 0.38;    // s until a drop of the trail is stone
const LONG = 90;       // px of it at most (in a scene 1920 wide), so that a fast move leaves no snake

/** The little lava behind the hammer: takes the point it is at now, cools what is behind and draws it over the sparks; true while any is hot. */
export function pourTrail(g, drops, x, y, dt, k = 1) {
  for (const d of drops) d.age += dt;
  const last = drops.at(-1);
  if (!last || Math.hypot(last.x - x, last.y - y) > 1.5) drops.push({ x, y, age: 0 });
  let far = 0;
  let from = drops.length - 1;
  while (from > 0 && drops[from].age < COOLS && far < LONG * k) { far += Math.hypot(drops[from].x - drops[from - 1].x, drops[from].y - drops[from - 1].y); from--; }
  drops.splice(0, from);
  if (far > LONG * k) {      // the oldest piece is cut where the length ends
    const [a, b] = drops;
    const cut = (far - LONG * k) / Math.hypot(b.x - a.x, b.y - a.y);
    drops[0] = { ...a, x: a.x + (b.x - a.x) * cut, y: a.y + (b.y - a.y) * cut };
  }
  g.lineCap = 'round';
  for (let i = 1; i < drops.length; i++) {
    const [a, b] = [drops[i - 1], drops[i]];
    const f = Math.min(1 - b.age / COOLS, (i + 1) / drops.length);     // thin and dark at its end, however fast it went
    if (f <= 0) continue;
    for (const [wide, light] of [[7, 0.28], [3.2, 0.95]]) {
      g.strokeStyle = f > 0.7 ? `rgba(255, 214, 120, ${light})` : `rgba(${Math.round(150 + 100 * f)}, ${Math.round(30 + 130 * f)}, 30, ${light * Math.min(1, f * 1.6)})`;
      g.lineWidth = wide * k * (0.25 + 0.75 * f);
      g.beginPath();
      g.moveTo(a.x, a.y);
      g.lineTo(b.x, b.y);
      g.stroke();
    }
  }
  return drops.length > 1;
}
