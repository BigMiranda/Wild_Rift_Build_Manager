package com.ornnplanner.arena.track;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The archetype's track (Rodada 33, part 2), pure: which archetypes a champion plays, from the real builds read (its
 * own, else its subclass's, else its class's), the items of each archetype (every champion's builds of it, the
 * champion's own weighing more), the core (the most frequent items, never the most winning) and the lock a published
 * build has to pass. The numbers live in {@code seed/trilho_<patch>.yml}; no rule names a champion or an item.
 */
public final class TrackModel {

    private TrackModel() {
    }

    public static final String FROM_REAL = "reais";
    public static final String FROM_SUBCLASS = "subclasse";
    public static final String FROM_CLASS = "classe";
    public static final String FROM_USER = "usuario";
    public static final String FROM_PC = "lol_pc";
    public static final String NONE = "sem";

    /** The seed's numbers. */
    public static class Settings {
        public int minBuilds = 8;
        public int maxArchetypes = 3;
        public double minShare = 0.15;
        public double ownWeight = 3;
        public double itemShare = 0.08;
        public int core = 2;
        public double lock = 0.70;
        public int minItems = 3;
        public int minSubclass = 8;
        /** A champion whose physical (or magic) part of the damage passes this is "fisico" (or "magico"); else "misto". */
        public double damageShare = 0.6;
        /** The trunk (part 4): finished items without the boots, and how many come before the boots. */
        public int trunkItems = 5;
        public int bootsAfter = 2;
        public double suggestMinute = 15;
        public int suggestCandidates = 3;
        public double suggestMargin = 2.0;
        /** Exclusive group of the shop -> the only first lane it is recommended to (see {@link Champion#barred}). */
        public Map<String, String> onlyInLane = new TreeMap<>();

        @SuppressWarnings("unchecked")
        public static Settings of(Map<String, Object> root) {
            Settings s = new Settings();
            if (root == null) {
                return s;
            }
            s.minBuilds = (int) num(root.get("minimo_builds"), s.minBuilds);
            s.maxArchetypes = (int) num(root.get("arquetipos_max"), s.maxArchetypes);
            s.minShare = num(root.get("parcela_minima"), s.minShare);
            s.ownWeight = num(root.get("peso_proprio"), s.ownWeight);
            s.itemShare = num(root.get("parcela_item"), s.itemShare);
            s.core = (int) num(root.get("nucleo"), s.core);
            s.lock = num(root.get("trava"), s.lock);
            s.minItems = (int) num(root.get("itens_minimos"), s.minItems);
            s.minSubclass = (int) num(root.get("minimo_subclasse"), s.minSubclass);
            s.damageShare = num(root.get("dano_dominante"), s.damageShare);
            ((Map<String, Object>) root.getOrDefault("so_na_rota", Map.of())).forEach((g, l) -> s.onlyInLane.put(g, String.valueOf(l)));
            Map<String, Object> trunk = (Map<String, Object>) root.getOrDefault("troncos", Map.of());
            s.trunkItems = (int) num(trunk.get("itens"), s.trunkItems);
            s.bootsAfter = (int) num(trunk.get("posicao_botas"), s.bootsAfter);
            Map<String, Object> sug = (Map<String, Object>) trunk.getOrDefault("sugestao", Map.of());
            s.suggestMinute = num(sug.get("minuto"), s.suggestMinute);
            s.suggestCandidates = (int) num(sug.get("candidatos"), s.suggestCandidates);
            s.suggestMargin = num(sug.get("margem"), s.suggestMargin);
            return s;
        }

        private static double num(Object o, double d) {
            return o instanceof Number ? ((Number) o).doubleValue() : d;
        }
    }

    /** One real build read at the end of a match. */
    public static class RealBuild {
        public String champion;
        public String cls;
        public String subclass;
        /** fisico | magico | misto: the champion's main damage (see {@link #damage}). */
        public String damage;
        public String archetype;
        /** Item names, boots included, in the order read. */
        public List<String> items = new ArrayList<>();
        /** The user's own build (the author), and the account it was played on ("principal" or another's name). */
        public boolean mine;
        public String account;
        /** The match and the side it was read from (the enemies are the other side's builds of the same match). */
        public long match;
        public String side;
    }

    /** A champion the track is asked for (it may have no real build). */
    public static class Champion {
        public String name;
        public String cls;
        public String subclass;
        public String damage;
        /** Items of another lane (a support's quest item): off the track, unless half of the champion's own builds have them. */
        public Set<String> barred = Set.of();
    }

    /** The main damage of a champion by its parts (null parts = unknown). */
    public static String damage(Double physical, Double magic, Settings s) {
        if (physical == null || magic == null || physical + magic <= 0) {
            return null;
        }
        double p = physical / (physical + magic);
        return p >= s.damageShare ? "fisico" : 1 - p >= s.damageShare ? "magico" : "misto";
    }

    public static class ItemShare {
        public String name;
        /** The weighted part of the archetype's builds holding it (0-1). */
        public double share;
        /** In how many of the champion's own builds of this archetype. */
        public int own;
        public boolean boots;
    }

    /** One archetype of a champion's track. */
    public static class Lane {
        public String archetype;
        /** Its part of the builds it was read from (the champion's, the subclass's or the class's). */
        public double share;
        public int ownBuilds;
        public int poolBuilds;
        public List<ItemShare> items = new ArrayList<>();
        public List<String> core = new ArrayList<>();
        public String boots;
    }

    public static class Track {
        public String champion;
        public String cls;
        public String subclass;
        public String damage;
        /** reais | subclasse | classe | usuario | sem (see the constants). */
        public String origin;
        public int builds;
        /** The author's builds per account (the user's main account and the others). */
        public Map<String, Integer> mine = new TreeMap<>();
        public List<Lane> lanes = new ArrayList<>();
    }

    /** A build against the track. */
    public static class Check {
        public boolean ok;
        public String archetype;
        public boolean archetypeOnTrack;
        public double onTrack;
        public List<String> offTrack = new ArrayList<>();
        public String reason;
    }

    /**
     * Every champion's track. {@code corrections}: champion -> the archetypes the user set (they win); {@code parts}: the
     * unfinished items (components), on the track but never in the core.
     */
    public static Map<String, Track> tracks(List<RealBuild> all, List<Champion> champions, Map<String, List<String>> corrections,
            Set<String> boots, Set<String> parts, Settings s) {
        List<RealBuild> builds = new ArrayList<>();
        for (RealBuild b : all) {
            if (b.items.size() >= s.minItems && b.archetype != null) {
                builds.add(b);
            }
        }
        // the peers share the champion's subclass (or class) and its main damage: an assassin of attacks is no mage
        Map<String, List<RealBuild>> byChampion = new HashMap<>();
        Map<String, List<RealBuild>> bySubclass = new HashMap<>();
        Map<String, List<RealBuild>> byClass = new HashMap<>();
        Map<String, List<RealBuild>> byArchetype = new HashMap<>();
        for (RealBuild b : builds) {
            byChampion.computeIfAbsent(b.champion, k -> new ArrayList<>()).add(b);
            if (b.subclass != null) {
                bySubclass.computeIfAbsent(b.subclass + "|" + b.damage, k -> new ArrayList<>()).add(b);
            }
            if (b.cls != null) {
                byClass.computeIfAbsent(b.cls + "|" + b.damage, k -> new ArrayList<>()).add(b);
            }
            byArchetype.computeIfAbsent(b.archetype, k -> new ArrayList<>()).add(b);
        }
        Map<String, Track> out = new TreeMap<>();
        for (Champion c : champions) {
            Track t = new Track();
            t.champion = c.name;
            t.cls = c.cls;
            t.subclass = c.subclass;
            t.damage = c.damage;
            List<RealBuild> own = byChampion.getOrDefault(c.name, List.of());
            t.builds = own.size();
            for (RealBuild b : own) {
                if (b.mine) {
                    t.mine.merge(b.account == null ? "principal" : b.account, 1, Integer::sum);
                }
            }
            List<RealBuild> pool;
            if (own.size() >= s.minBuilds) {
                pool = own;
                t.origin = FROM_REAL;
            } else if (c.subclass != null && bySubclass.getOrDefault(c.subclass + "|" + c.damage, List.of()).size() >= s.minSubclass) {
                pool = bySubclass.get(c.subclass + "|" + c.damage);
                t.origin = FROM_SUBCLASS;
            } else if (c.cls != null && byClass.getOrDefault(c.cls + "|" + c.damage, List.of()).size() >= s.minSubclass) {
                pool = byClass.get(c.cls + "|" + c.damage);
                t.origin = FROM_CLASS;
            } else {
                pool = List.of();
                t.origin = NONE;
            }
            // the champion's own few builds weigh more among its peers'
            Map<String, Double> kinds = new HashMap<>();
            double weightOfPool = 0;
            for (RealBuild b : pool) {
                double w = c.name.equals(b.champion) ? s.ownWeight : 1;
                kinds.merge(b.archetype, w, Double::sum);
                weightOfPool += w;
            }
            final double poolWeight = weightOfPool;
            List<String> chosen = new ArrayList<>();
            List<String> fixed = corrections == null ? null : corrections.get(c.name);
            if (fixed != null && !fixed.isEmpty()) {
                chosen.addAll(fixed);
                t.origin = FROM_USER;
            } else {
                kinds.entrySet().stream()
                        .filter(e -> e.getValue() >= s.minShare * poolWeight - 1e-9)
                        .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                        .limit(s.maxArchetypes)
                        .forEach(e -> chosen.add(e.getKey()));
                if (chosen.isEmpty() && !kinds.isEmpty()) {
                    chosen.add(kinds.entrySet().stream().max(Map.Entry.<String, Double>comparingByValue()
                            .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder()))).get().getKey());
                }
            }
            for (String a : chosen) {
                Lane l = new Lane();
                l.archetype = a;
                l.share = poolWeight <= 0 ? 0 : kinds.getOrDefault(a, 0.0) / poolWeight;
                List<RealBuild> mineOfA = new ArrayList<>();
                own.forEach(b -> {
                    if (a.equals(b.archetype)) {
                        mineOfA.add(b);
                    }
                });
                List<RealBuild> allOfA = byArchetype.getOrDefault(a, List.of());
                l.ownBuilds = mineOfA.size();
                l.poolBuilds = allOfA.size();
                fill(l, c, mineOfA, allOfA, boots, parts, s);
                t.lanes.add(l);
            }
            out.put(c.name, t);
        }
        return out;
    }

    private static void fill(Lane l, Champion c, List<RealBuild> own, List<RealBuild> all, Set<String> boots, Set<String> parts, Settings s) {
        String champion = c.name;
        Map<String, Double> weight = new LinkedHashMap<>();
        Map<String, Integer> ownCount = new HashMap<>();
        double total = 0;
        for (RealBuild b : all) {
            double w = champion.equals(b.champion) ? s.ownWeight : 1;
            total += w;
            for (String it : new LinkedHashSet<>(b.items)) {
                weight.merge(it, w, Double::sum);
                if (champion.equals(b.champion)) {
                    ownCount.merge(it, 1, Integer::sum);
                }
            }
        }
        c.barred.forEach(it -> {
            if (own.isEmpty() || 2 * ownCount.getOrDefault(it, 0) < own.size()) {
                weight.remove(it);
                ownCount.remove(it);
            }
        });
        final double sum = total;
        List<ItemShare> items = new ArrayList<>();
        weight.forEach((name, w) -> {
            if (sum > 0 && w / sum >= s.itemShare) {
                ItemShare i = new ItemShare();
                i.name = name;
                i.share = w / sum;
                i.own = ownCount.getOrDefault(name, 0);
                i.boots = boots.contains(name);
                items.add(i);
            }
        });
        items.sort(Comparator.comparingDouble((ItemShare i) -> -i.share).thenComparing(i -> i.name));
        l.items = items;
        // the core: the champion's own most frequent non-boots items when it has builds of the archetype, else the archetype's
        List<String> core = new ArrayList<>();
        if (!own.isEmpty()) {
            ownCount.entrySet().stream()
                    .filter(e -> !boots.contains(e.getKey()) && !parts.contains(e.getKey()))
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                    .limit(s.core)
                    .forEach(e -> core.add(e.getKey()));
        }
        for (ItemShare i : items) {
            if (core.size() >= s.core) {
                break;
            }
            if (!i.boots && !parts.contains(i.name) && !core.contains(i.name)) {
                core.add(i.name);
            }
        }
        l.core = core;
        for (ItemShare i : items) {
            if (i.boots) {
                l.boots = i.name;
                break;
            }
        }
    }

    /**
     * The trunk of a lane (part 4): the core, then the lane's finished items by share, never two of one exclusive group
     * ({@code groups}: item -> its groups), up to {@code s.trunkItems}; the lane's boots after {@code s.bootsAfter} items.
     * With {@code s.minBuilds} own builds of the archetype the champion's own frequency orders the items: every champion's
     * would put another lane's items in (docs/reconstrucao.md: 62.8% -> 71.5% of a held-out build's items).
     */
    public static List<String> trunk(Lane l, Set<String> boots, Set<String> parts, Map<String, List<String>> groups, Settings s) {
        List<String> items = new ArrayList<>();
        Set<String> taken = new LinkedHashSet<>();
        for (String c : l.core) {
            if (fits(c, items, taken, groups)) {
                items.add(c);
                taken.addAll(groups.getOrDefault(c, List.of()));
            }
        }
        List<ItemShare> order = new ArrayList<>(l.items);
        if (l.ownBuilds >= s.minBuilds) {
            order.sort(Comparator.comparingInt((ItemShare i) -> -i.own));   // stable: the share breaks the ties
        }
        for (ItemShare i : order) {
            if (items.size() >= s.trunkItems) {
                break;
            }
            if (!i.boots && !parts.contains(i.name) && fits(i.name, items, taken, groups)) {
                items.add(i.name);
                taken.addAll(groups.getOrDefault(i.name, List.of()));
            }
        }
        if (l.boots != null) {
            items.add(Math.min(s.bootsAfter, items.size()), l.boots);
        }
        return items;
    }

    /** The finished candidates a slot of the trunk may swap to: the lane's next items by share that fit the rest. */
    public static List<String> candidates(Lane l, List<String> trunk, int slot, Set<String> boots, Set<String> parts,
            Map<String, List<String>> groups, Settings s) {
        List<String> rest = new ArrayList<>(trunk);
        rest.remove(slot);
        Set<String> taken = new LinkedHashSet<>();
        rest.forEach(n -> taken.addAll(groups.getOrDefault(n, List.of())));
        List<String> out = new ArrayList<>();
        for (ItemShare i : l.items) {
            if (out.size() >= s.suggestCandidates) {
                break;
            }
            if (!i.boots && !parts.contains(i.name) && !trunk.contains(i.name) && fits(i.name, rest, taken, groups)) {
                out.add(i.name);
            }
        }
        return out;
    }

    private static boolean fits(String item, List<String> items, Set<String> taken, Map<String, List<String>> groups) {
        if (items.contains(item)) {
            return false;
        }
        for (String g : groups.getOrDefault(item, List.of())) {
            if (taken.contains(g)) {
                return false;
            }
        }
        return true;
    }

    /** The lock: the build's archetype is on the track and at least {@code s.lock} of its items are on that lane. */
    public static Check check(Track t, String archetype, List<String> items, Settings s) {
        Check c = new Check();
        c.archetype = archetype;
        if (t == null || t.lanes.isEmpty()) {
            c.reason = "sem trilho";
            return c;
        }
        Lane lane = null;
        for (Lane l : t.lanes) {
            if (l.archetype.equals(archetype)) {
                lane = l;
            }
        }
        c.archetypeOnTrack = lane != null;
        Set<String> on = new LinkedHashSet<>();
        if (lane != null) {
            lane.items.forEach(i -> on.add(i.name));
        }
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(items));
        int hit = 0;
        for (String it : distinct) {
            if (on.contains(it)) {
                hit++;
            } else {
                c.offTrack.add(it);
            }
        }
        c.onTrack = distinct.isEmpty() ? 0 : hit / (double) distinct.size();
        c.ok = c.archetypeOnTrack && c.onTrack >= s.lock - 1e-9;
        c.reason = !c.archetypeOnTrack ? "arquétipo fora do trilho" : c.ok ? "no trilho" : "itens fora do trilho";
        return c;
    }
}
