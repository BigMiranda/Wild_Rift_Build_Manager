/**
 * Rodada 28, part 7: the pure part of the profile tags (tested by `npm test`, no imports): each phase of a team's tags
 * in words ("rotas: 4 de 5 físicos · 2× iniciador") and the champion lists' filters by profile, style and plan.
 */

const PHYSICAL = /f[ií]sico|physical/i;
const MAGIC = /m[aá]gico|magic/i;

/**
 * A team's profile by phase: for each phase any tag has, the damage mix and the labels two or more share.
 * `tags` is a list (null for a champion without a profile); `names` maps a label key to its words.
 * Returns [{phase, name, n, physical, magic, labels: [{key, name, count}]}] in the phases' first order.
 */
export function teamSummary(tags, en = false) {
  const list = (tags ?? []).filter(Boolean);
  const order = [];
  const by = new Map();
  for (const tag of list) {
    const phases = [...(tag.lanes ? [tag.lanes] : []), ...(tag.phases ?? [])];
    const seen = new Set();
    for (const p of phases) {
      const key = p === tag.lanes ? 'rotas' : p.phase;
      if (seen.has(key)) continue;
      seen.add(key);
      if (!by.has(key)) {
        order.push(key);
        by.set(key, { phase: key, name: (en ? p.nameEn : p.name) ?? key, n: 0, physical: 0, magic: 0, labels: new Map() });
      }
      const s = by.get(key);
      s.n += 1;
      const dmg = p.damageType ?? '';
      if (PHYSICAL.test(dmg)) s.physical += 1;
      if (MAGIC.test(dmg)) s.magic += 1;
      for (const l of p.labels ?? []) {
        const cur = s.labels.get(l.key) ?? { key: l.key, name: (en ? l.nameEn : l.name) ?? l.key, count: 0 };
        cur.count += 1;
        s.labels.set(l.key, cur);
      }
    }
  }
  return order.map((k) => {
    const s = by.get(k);
    const labels = [...s.labels.values()].filter((l) => l.count >= 2).sort((a, b) => b.count - a.count || a.key.localeCompare(b.key));
    return { ...s, labels };
  });
}

/** The champions' styles, plans and labels for the pickers' filters: {labels, purposes, plans} as [key, name]. */
export function filterOptions(tags, en = false) {
  const labels = new Map();
  const purposes = new Map();
  const plans = new Map();
  for (const tag of Object.values(tags ?? {})) {
    for (const l of tag?.lanes?.labels ?? []) labels.set(l.key, (en ? l.nameEn : l.name) ?? l.key);
    for (const s of tag?.styles ?? []) {
      if (s.purpose) purposes.set(s.purpose, s.purposeName ?? s.purpose);
      if (s.plan) plans.set(s.plan, s.planName ?? s.plan);
    }
  }
  const sorted = (m) => [...m.entries()].sort((a, b) => String(a[1]).localeCompare(String(b[1])));
  return { labels: sorted(labels), purposes: sorted(purposes), plans: sorted(plans) };
}

/** Whether a champion's tag passes the filters ({label, purpose, plan}; empty = any). Styles: any viable one, else any. */
export function passes(tag, f) {
  if (!f?.label && !f?.purpose && !f?.plan) return true;
  if (!tag) return false;
  if (f.label && !(tag.lanes?.labels ?? []).some((l) => l.key === f.label)) return false;
  const styles = (tag.styles ?? []).some((s) => s.viable) ? tag.styles.filter((s) => s.viable) : (tag.styles ?? []);
  if (f.purpose && !styles.some((s) => s.purpose === f.purpose)) return false;
  if (f.plan && !styles.some((s) => s.plan === f.plan)) return false;
  return true;
}
