package com.ornnplanner.arena.page;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * When a build changes, pure (docs/reconstrucao.md): whether good players change what they buy with the enemy team. A
 * hypothesis is one slope, "how much the measure moves per enemy of a kind", read inside each archetype (its mean is
 * taken out), with the standard error by a bootstrap over teams. No rule names a champion or an item.
 */
public final class SituationModel {

    private SituationModel() {
    }

    /** One player's build: the team it is from, its archetype, how many enemies are of the kind and the measure. */
    public static class Obs {
        public final String team;
        public final String archetype;
        public final int enemies;
        public final double value;

        public Obs(String team, String archetype, int enemies, double value) {
            this.team = team;
            this.archetype = archetype;
            this.enemies = enemies;
            this.value = value;
        }
    }

    /** The measure's mean among the players who faced this many enemies of the kind. */
    public static class Point {
        public int enemies;
        public int builds;
        public double mean;
    }

    public static class Reading {
        public String key;
        public int builds;
        /** The change of the measure per enemy, inside the archetype. */
        public double slope;
        public double z;
        public boolean holds;
        public List<Point> points = new ArrayList<>();
    }

    public static Reading read(String key, List<Obs> all, int draws, double minZ, int minBuilds) {
        Reading r = new Reading();
        r.key = key;
        r.builds = all.size();
        r.slope = slope(all);
        Map<Integer, double[]> by = new TreeMap<>();
        Map<String, List<Obs>> teams = new LinkedHashMap<>();
        for (Obs o : all) {
            double[] s = by.computeIfAbsent(o.enemies, k -> new double[2]);
            s[0]++;
            s[1] += o.value;
            teams.computeIfAbsent(o.team, k -> new ArrayList<>()).add(o);
        }
        by.forEach((k, s) -> {
            Point p = new Point();
            p.enemies = k;
            p.builds = (int) s[0];
            p.mean = s[1] / s[0];
            r.points.add(p);
        });
        if (all.size() < minBuilds || teams.size() < 2) {
            return r;
        }
        List<List<Obs>> list = new ArrayList<>(teams.values());
        Random random = new Random(1);   // the same matches always give the same reading
        double sum = 0;
        for (int d = 0; d < draws; d++) {
            List<Obs> sample = new ArrayList<>(all.size());
            for (int i = 0; i < list.size(); i++) {
                sample.addAll(list.get(random.nextInt(list.size())));
            }
            double e = slope(sample) - r.slope;
            sum += e * e;
        }
        double se = Math.sqrt(sum / draws);
        r.z = se < 1e-12 ? 0 : r.slope / se;
        r.holds = r.z >= minZ;
        return r;
    }

    /** The least-squares slope with one mean per archetype. */
    static double slope(List<Obs> all) {
        Map<String, double[]> groups = new HashMap<>();
        for (Obs o : all) {
            double[] g = groups.computeIfAbsent(o.archetype, k -> new double[5]);
            g[0]++;
            g[1] += o.enemies;
            g[2] += o.value;
            g[3] += (double) o.enemies * o.enemies;
            g[4] += o.enemies * o.value;
        }
        double xy = 0;
        double xx = 0;
        for (double[] g : new TreeMap<>(groups).values()) {
            xy += g[4] - g[1] * g[2] / g[0];
            xx += g[3] - g[1] * g[1] / g[0];
        }
        return xx < 1e-12 ? 0 : xy / xx;
    }

    /** One item out, one in. */
    public static class Swap {
        public String out;
        public String in;

        public Swap(String out, String in) {
            this.out = out;
            this.in = in;
        }
    }

    /**
     * What a trunk swaps when a situation asks for items that {@code gives}: its boots, when they {@code yields} (the
     * property that matters less now) and the lane has boots that give it; and its last item outside the core that yields,
     * for the lane's most used item that gives it. Nothing when the lane has none: the page never invents an item.
     *
     * @param order the lane's items, the most used first
     */
    public static List<Swap> swaps(List<String> trunk, List<String> core, List<String> order, Predicate<String> gives, Predicate<String> yields,
                                   Set<String> boots, Set<String> parts, Map<String, List<String>> groups) {
        List<Swap> out = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            boolean isBoots = pass == 0;
            String leaves = null;
            for (String i : trunk) {
                if (boots.contains(i) == isBoots && !gives.test(i) && yields.test(i) && (isBoots || !core.contains(i))) {
                    leaves = i;   // the last one: the trunk is in buying order
                }
            }
            if (leaves == null) {
                continue;
            }
            Set<String> taken = new HashSet<>();
            for (String i : trunk) {
                if (!i.equals(leaves)) {
                    taken.addAll(groups.getOrDefault(i, List.of()));
                }
            }
            for (String i : order) {
                if (boots.contains(i) == isBoots && !parts.contains(i) && !trunk.contains(i) && gives.test(i)
                        && groups.getOrDefault(i, List.of()).stream().noneMatch(taken::contains)) {
                    out.add(new Swap(leaves, i));
                    break;
                }
            }
        }
        return out;
    }
}
