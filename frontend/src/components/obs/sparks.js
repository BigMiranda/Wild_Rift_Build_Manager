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
