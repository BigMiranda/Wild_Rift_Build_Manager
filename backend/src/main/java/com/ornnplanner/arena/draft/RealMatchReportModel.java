package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The real matches read together (Partidas › Relatórios), pure: who weighed against whom (each attacker's part of each
 * victim's damage taken from champions, before and after mitigation, against the even part) and the builds against the
 * enemy compositions (the enemy's damage by type: how much of the damage got through each build, who won). Everything
 * comes from the Dados screen's tooltips; it is association, never cause.
 */
public final class RealMatchReportModel {

    private RealMatchReportModel() {
    }

    /** A player of a match as the report reads it. */
    public static class Player {
        public String key;
        public int team;
        public String champion;
        public String cls;
        public boolean won;
        public boolean me;
        public String archetype;
        public List<String> items = new ArrayList<>();
        /** Gold of the items' armor and magic resistance, by the stat prices. */
        public double armorGold;
        public double mrGold;
        /** Gold of the items' health. */
        public double healthGold;
        /** Damage it dealt to each enemy (after mitigation), from its "Dano causado" tooltip. */
        public Map<String, Double> dealtTo = new LinkedHashMap<>();
        /** Its damage dealt by type (fisico, magico, verdadeiro). */
        public Map<String, Double> dealtTypes = new LinkedHashMap<>();
        /** Damage it took from each enemy: after mitigation ("Total de dano sofrido") and before ("Dano pré-mitigação sofrido"). */
        public Map<String, Double> takenFrom = new LinkedHashMap<>();
        public Map<String, Double> preFrom = new LinkedHashMap<>();
        /** Its kills of each enemy ("Abates de Campeões"). */
        public Map<String, Double> killsOf = new LinkedHashMap<>();
        /** Whether its kills tooltip was read and is plausible (an enemy missing from it then means no kill). */
        public boolean killsRead = true;
        /** Its total gold (Dados), null when not read. */
        public Double gold;
        /** Each item's place in the purchase order among the non-boots (1 = first); boots are 0. */
        public Map<String, Integer> position = new LinkedHashMap<>();
        /** Each item's kind by the gold of its stats: dano_fisico, dano_magico, defesa or outros. */
        public Map<String, String> kind = new LinkedHashMap<>();
        /** Its lane (estimated by the meta, as the match screen's) and its lane opponent's key (the user's form wins for the user). */
        public String lane;
        public String laneOpponent;
        /** Its rune page as read: the keystone, the primary tree's runes, the secondary rune (nulls = not read). */
        public List<String> runes = new ArrayList<>();
        public String runeTree;
        public String secondaryTree;
        /** Its two summoner spells as read. */
        public List<String> spells = new ArrayList<>();
    }

    public static class Match {
        public long id;
        /** The match's length in minutes (NaN when not known). */
        public double minutes = Double.NaN;
        public List<Player> players = new ArrayList<>();
    }

    /** The seed's settings (relatorio_partidas.yml). */
    public static class Settings {
        public double physicalMin = 0.6;
        public double magicMin = 0.45;
        public double resistMinGold = 600;
        public int minPair = 2;
        public int minArchetype = 3;
        public int minItem = 4;
        public int pairLimit = 300;
        public int itemLimit = 120;
        /** Item impact: the fewest holders for an item's overall reading and for one situation's cell. */
        public int minImpact = 5;
        public int minImpactCell = 3;
        /** Lane duels: the fewest duels for a matchup row, and the most rows per kind of matchup. */
        public int minDuel = 2;
        public int duelLimit = 300;
        /** Builds: the fewest players for a build row of every player's, and the most rows per grouping. */
        public int minBuild = 2;
        public int buildLimit = 200;
    }

    public static final List<String> COMPS = List.of("fisica", "mista", "magica");

    // ------------------------------------------------------------------ small statistics

    /** Mean and standard error of the mean ({@code [mean, se]}; se 0 with one value). */
    static double[] meanSe(List<Double> xs) {
        int n = xs.size();
        if (n == 0) {
            return new double[]{Double.NaN, Double.NaN};
        }
        double m = 0;
        for (double x : xs) {
            m += x;
        }
        m /= n;
        if (n < 2) {
            return new double[]{m, 0};
        }
        double v = 0;
        for (double x : xs) {
            v += (x - m) * (x - m);
        }
        return new double[]{m, Math.sqrt(v / (n - 1) / n)};
    }

    /** A rate and its standard error (binomial). */
    static double[] rate(int yes, int n) {
        if (n == 0) {
            return new double[]{Double.NaN, Double.NaN};
        }
        double p = (double) yes / n;
        return new double[]{p, Math.sqrt(p * (1 - p) / n)};
    }

    static double sum(Map<String, Double> m) {
        return m.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    static double[] round(double[] x, int digits) {
        double f = Math.pow(10, digits);
        return new double[]{Math.round(x[0] * f) / f, Math.round(x[1] * f) / f};
    }

    // ------------------------------------------------------------------ who weighed against whom

    /** One match's reading of a pair attacker -> victim. */
    static class PairHit {
        long match;
        double real = Double.NaN;
        double pre = Double.NaN;
        double even;
        double kills;
        boolean won;
        boolean meVictim;
        boolean meAttacker;
    }

    /** Every pair attacker -> victim of opposite teams in every match where the victim's tooltips were read. */
    static List<Object[]> hits(List<Match> matches) {
        List<Object[]> out = new ArrayList<>();
        for (Match m : matches) {
            for (Player b : m.players) {
                double taken = sum(b.takenFrom);
                double pre = sum(b.preFrom);
                if (taken <= 0 && pre <= 0) {
                    continue;
                }
                int enemies = 0;
                for (Player a : m.players) {
                    if (a.team != b.team) {
                        enemies++;
                    }
                }
                for (Player a : m.players) {
                    if (a.team == b.team) {
                        continue;
                    }
                    PairHit h = new PairHit();
                    h.match = m.id;
                    h.real = taken > 0 ? b.takenFrom.getOrDefault(a.key, 0.0) / taken : Double.NaN;
                    h.pre = pre > 0 ? b.preFrom.getOrDefault(a.key, 0.0) / pre : Double.NaN;
                    h.even = enemies == 0 ? 0 : 1.0 / enemies;
                    h.kills = a.killsOf.getOrDefault(b.key, 0.0);
                    h.won = a.won;
                    h.meVictim = b.me;
                    h.meAttacker = a.me;
                    out.add(new Object[]{a, b, h});
                }
            }
        }
        return out;
    }

    /**
     * The pairs by champion (attacker -> victim), each with its number of matches, its part of the victim's damage taken
     * after and before mitigation, the even part (1 / enemies), the impact (part after mitigation minus the even part),
     * the attacker's kills of the victim and its team's victories; strongest first (impact minus its standard error).
     */
    public static List<Map<String, Object>> pairs(List<Match> matches, Settings s) {
        return aggregate(hits(matches), x -> true, x -> ((Player) x[0]).champion + "|" + ((Player) x[1]).champion, s.minPair, s.pairLimit);
    }

    /** The user as the victim, by the attacker's champion (whatever the user played: {@link #ME} as the victim). */
    public static List<Map<String, Object>> againstMe(List<Match> matches, Settings s) {
        return aggregate(hits(matches), x -> ((PairHit) x[2]).meVictim, x -> ((Player) x[0]).champion + "|" + ME, 1, s.pairLimit);
    }

    /** The user as the attacker, by the victim's champion. */
    public static List<Map<String, Object>> byMe(List<Match> matches, Settings s) {
        return aggregate(hits(matches), x -> ((PairHit) x[2]).meAttacker, x -> ME + "|" + ((Player) x[1]).champion, 1, s.pairLimit);
    }

    /** The user's place in {@link #againstMe} and {@link #byMe}. */
    public static final String ME = "*";

    private static List<Map<String, Object>> aggregate(List<Object[]> hits, java.util.function.Predicate<Object[]> keep,
                                                       java.util.function.Function<Object[], String> key, int min, int limit) {
        Map<String, List<Object[]>> groups = new TreeMap<>();
        List<Double> every = new ArrayList<>();
        for (Object[] x : hits) {
            if (keep.test(x)) {
                groups.computeIfAbsent(key.apply(x), k -> new ArrayList<>()).add(x);
                PairHit h = (PairHit) x[2];
                if (!Double.isNaN(h.real)) {
                    every.add(h.real - h.even);
                }
            }
        }
        // the spread of one match's impact over every pair: a group's standard error is never below spread / sqrt(n)
        // (two matches that agree by chance would otherwise come first with an error near zero)
        double spread = every.size() < 2 ? 0 : meanSe(every)[1] * Math.sqrt(every.size());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, List<Object[]>> g : groups.entrySet()) {
            List<Double> real = new ArrayList<>();
            List<Double> pre = new ArrayList<>();
            List<Double> impact = new ArrayList<>();
            List<Double> even = new ArrayList<>();
            List<Double> kills = new ArrayList<>();
            Set<Long> ids = new LinkedHashSet<>();
            int won = 0;
            for (Object[] x : g.getValue()) {
                PairHit h = (PairHit) x[2];
                ids.add(h.match);
                if (!Double.isNaN(h.real)) {
                    real.add(h.real);
                    impact.add(h.real - h.even);
                }
                if (!Double.isNaN(h.pre)) {
                    pre.add(h.pre);
                }
                even.add(h.even);
                kills.add(h.kills);
                won += h.won ? 1 : 0;
            }
            int n = g.getValue().size();
            if (n < min || impact.isEmpty()) {
                continue;
            }
            String[] k = g.getKey().split("\\|", 2);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("atacante", k[0]);
            row.put("alvo", k[1]);
            row.put("n", n);
            row.put("parte_real", round(meanSe(real), 4));
            row.put("parte_pre", pre.isEmpty() ? null : round(meanSe(pre), 4));
            row.put("esperado", Math.round(meanSe(even)[0] * 10000) / 10000.0);
            double[] im = meanSe(impact);
            im[1] = Math.max(im[1], spread / Math.sqrt(impact.size()));
            row.put("impacto", round(im, 4));
            row.put("abates", round(meanSe(kills), 2));
            row.put("vitoria", round(rate(won, n), 3));
            row.put("partidas", new ArrayList<>(ids));
            out.add(row);
        }
        out.sort(Comparator.comparingDouble((Map<String, Object> r) -> {
            double[] i = (double[]) r.get("impacto");
            return -(i[0] - i[1]);
        }).thenComparing(r -> (String) r.get("atacante")).thenComparing(r -> (String) r.get("alvo")));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    // ------------------------------------------------------------------ builds against compositions

    /** The composition the player faced, by the enemy team's damage dealt by type; null when it was not read. */
    static String comp(Match m, Player p, Settings s) {
        double phys = 0;
        double magic = 0;
        double all = 0;
        for (Player e : m.players) {
            if (e.team != p.team) {
                phys += e.dealtTypes.getOrDefault("fisico", 0.0);
                magic += e.dealtTypes.getOrDefault("magico", 0.0);
                all += sum(e.dealtTypes);
            }
        }
        if (all <= 0) {
            return null;
        }
        return phys / all >= s.physicalMin ? "fisica" : magic / all >= s.magicMin ? "magica" : "mista";
    }

    /** The enemy's physical part of its physical + magic damage (true damage left out); NaN when not read. */
    static double enemyPhysical(Match m, Player p) {
        double phys = 0;
        double magic = 0;
        for (Player e : m.players) {
            if (e.team != p.team) {
                phys += e.dealtTypes.getOrDefault("fisico", 0.0);
                magic += e.dealtTypes.getOrDefault("magico", 0.0);
            }
        }
        return phys + magic > 0 ? phys / (phys + magic) : Double.NaN;
    }

    /** How much of the damage aimed at the player got through: after mitigation / before; NaN when not read. */
    static double through(Player p) {
        double pre = sum(p.preFrom);
        double taken = sum(p.takenFrom);
        return pre > 0 && taken > 0 ? taken / pre : Double.NaN;
    }

    /** The player's part of its team's damage dealt to champions; NaN when not read. */
    static double teamShare(Match m, Player p) {
        double team = 0;
        for (Player a : m.players) {
            if (a.team == p.team) {
                team += sum(a.dealtTo);
            }
        }
        double mine = sum(p.dealtTo);
        return team > 0 ? mine / team : Double.NaN;
    }

    /** One player's reading for the builds' tables. */
    static class Row {
        Match m;
        Player p;
        String comp;
        double through;
        double share;
        /** {@link #through} minus the mean of the same class against the same composition (the class's own armor and health). */
        double residual = Double.NaN;
    }

    static List<Row> rows(List<Match> matches, Settings s) {
        List<Row> out = new ArrayList<>();
        for (Match m : matches) {
            for (Player p : m.players) {
                Row r = new Row();
                r.m = m;
                r.p = p;
                r.comp = comp(m, p, s);
                r.through = through(p);
                r.share = teamShare(m, p);
                if (r.comp != null) {
                    out.add(r);
                }
            }
        }
        Map<String, List<Double>> byClass = new LinkedHashMap<>();
        for (Row r : out) {
            if (!Double.isNaN(r.through)) {
                byClass.computeIfAbsent(r.p.cls + "|" + r.comp, k -> new ArrayList<>()).add(r.through);
            }
        }
        for (Row r : out) {
            if (!Double.isNaN(r.through)) {
                r.residual = r.through - meanSe(byClass.get(r.p.cls + "|" + r.comp))[0];
            }
        }
        return out;
    }

    private static Map<String, Object> cell(List<Row> rows) {
        List<Double> through = new ArrayList<>();
        List<Double> residual = new ArrayList<>();
        List<Double> share = new ArrayList<>();
        int won = 0;
        for (Row r : rows) {
            if (!Double.isNaN(r.through)) {
                through.add(r.through);
                residual.add(r.residual);
            }
            if (!Double.isNaN(r.share)) {
                share.add(r.share);
            }
            won += r.p.won ? 1 : 0;
        }
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("n", rows.size());
        c.put("vitoria", round(rate(won, rows.size()), 3));
        c.put("passa", through.isEmpty() ? null : round(meanSe(through), 4));
        c.put("passa_vs_classe", residual.isEmpty() ? null : round(meanSe(residual), 4));
        c.put("parte_dano", share.isEmpty() ? null : round(meanSe(share), 4));
        return c;
    }

    /**
     * The build archetypes against each composition: per archetype, every composition with enough players (how many,
     * victories, how much of the damage got through, the same against the class's mean, its part of the team's damage)
     * and the archetype over all compositions.
     */
    public static List<Map<String, Object>> archetypes(List<Match> matches, Settings s) {
        Map<String, List<Row>> by = new TreeMap<>();
        for (Row r : rows(matches, s)) {
            if (r.p.archetype != null) {
                by.computeIfAbsent(r.p.archetype, k -> new ArrayList<>()).add(r);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, List<Row>> e : by.entrySet()) {
            if (e.getValue().size() < s.minArchetype) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("arquetipo", e.getKey());
            row.put("todas", cell(e.getValue()));
            Map<String, Object> comps = new LinkedHashMap<>();
            for (String c : COMPS) {
                List<Row> in = new ArrayList<>();
                e.getValue().stream().filter(r -> c.equals(r.comp)).forEach(in::add);
                if (in.size() >= s.minArchetype) {
                    comps.put(c, cell(in));
                }
            }
            row.put("composicoes", comps);
            out.add(row);
        }
        out.sort(Comparator.comparingInt((Map<String, Object> r) -> -(int) ((Map<String, Object>) r.get("todas")).get("n")));
        return out;
    }

    /**
     * The items against each composition: who held the item (once per player), how much of the damage got through
     * against its class's mean in the same composition, victories; the furthest from the class first.
     */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> items(List<Match> matches, Settings s) {
        Map<String, List<Row>> by = new TreeMap<>();
        for (Row r : rows(matches, s)) {
            for (String it : new LinkedHashSet<>(r.p.items)) {
                by.computeIfAbsent(it + "|" + r.comp, k -> new ArrayList<>()).add(r);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, List<Row>> e : by.entrySet()) {
            if (e.getValue().size() < s.minItem) {
                continue;
            }
            String[] k = e.getKey().split("\\|", 2);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("item", k[0]);
            row.put("composicao", k[1]);
            row.putAll(cell(e.getValue()));
            if (row.get("passa_vs_classe") == null) {
                continue;
            }
            out.add(row);
        }
        out.sort(Comparator.comparingDouble((Map<String, Object> r) -> {
            double[] x = (double[]) r.get("passa_vs_classe");
            return -(x[1] > 0 ? Math.abs(x[0]) / x[1] : 0);
        }).thenComparing(r -> (String) r.get("item")).thenComparing(r -> (String) r.get("composicao")));
        return out.size() > s.itemLimit ? new ArrayList<>(out.subList(0, s.itemLimit)) : out;
    }

    /**
     * Did the defense follow the enemy's damage? Among players with enough armor + magic resistance gold: the
     * correlation between the armor part of that gold and the enemy's physical part, and the players split by how far
     * the two are (the closer half "acompanhou"): how much got through against the class and victories in each half.
     */
    public static Map<String, Object> response(List<Match> matches, Settings s) {
        List<double[]> xs = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (Row r : rows(matches, s)) {
            double resist = r.p.armorGold + r.p.mrGold;
            double phys = enemyPhysical(r.m, r.p);
            if (resist >= s.resistMinGold && !Double.isNaN(phys)) {
                xs.add(new double[]{r.p.armorGold / resist, phys});
                rows.add(r);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("n", rows.size());
        if (rows.size() < 4) {
            return out;
        }
        out.put("correlacao", Math.round(pearson(xs) * 1000) / 1000.0);
        List<Double> gaps = new ArrayList<>();
        xs.forEach(x -> gaps.add(Math.abs(x[0] - x[1])));
        List<Double> sorted = new ArrayList<>(gaps);
        sorted.sort(null);
        double median = sorted.get(sorted.size() / 2);
        List<Row> close = new ArrayList<>();
        List<Row> far = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            (gaps.get(i) < median || gaps.get(i) == median && close.size() <= far.size() ? close : far).add(rows.get(i));
        }
        out.put("distancia_mediana", Math.round(median * 1000) / 1000.0);
        out.put("acompanhou", cell(close));
        out.put("nao_acompanhou", cell(far));
        return out;
    }

    static double pearson(List<double[]> xs) {
        double mx = 0;
        double my = 0;
        for (double[] x : xs) {
            mx += x[0];
            my += x[1];
        }
        mx /= xs.size();
        my /= xs.size();
        double sxy = 0;
        double sxx = 0;
        double syy = 0;
        for (double[] x : xs) {
            sxy += (x[0] - mx) * (x[1] - my);
            sxx += (x[0] - mx) * (x[0] - mx);
            syy += (x[1] - my) * (x[1] - my);
        }
        return sxx > 0 && syy > 0 ? sxy / Math.sqrt(sxx * syy) : 0;
    }
}
