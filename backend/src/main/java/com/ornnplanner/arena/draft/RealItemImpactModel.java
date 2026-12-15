package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Partidas › Relatórios, the items' impact (pure). From the match history: each item against the players of the same
 * class who did not buy it, overall and in each situation (the enemy's damage type, how much and which resistance the
 * enemy bought, the match's length, the item's place in the purchase order), on four measures (the part of the team's
 * damage to champions, the damage per gold, how much of the damage aimed at the player got through, victories). From the
 * simulations: the same situations over the paired difference of each real match fought with and without the item.
 * Association in the history, never cause; the simulation is a cause inside the model, as far as the calibration goes.
 */
public final class RealItemImpactModel {

    private RealItemImpactModel() {
    }

    public static final List<String> METRICS = List.of("dano", "dano_ouro", "passa", "vitoria");
    /** The situations, in the screen's order, and their values. */
    public static final Map<String, List<String>> DIMENSIONS = dims();

    private static Map<String, List<String>> dims() {
        Map<String, List<String>> d = new LinkedHashMap<>();
        d.put("composicao", RealMatchReportModel.COMPS);
        d.put("defesa_inimiga", List.of("baixa", "media", "alta"));
        d.put("resistencia_inimiga", List.of("armadura", "equilibrada", "magica"));
        d.put("duracao", List.of("curta", "media", "longa"));
        d.put("posicao", List.of("1-2", "3+"));
        return d;
    }

    /** The split of the enemy's resistance gold: armor part at or above {@code armorHeavy} = armadura, at or below {@code mrHeavy} = magica. */
    public static class Cuts {
        public double armorHeavy = 0.6;
        public double mrHeavy = 0.4;
        /** Terciles (filled from the data): the enemy team's armor + magic resistance gold, the match's length. */
        public double[] defense = {Double.NaN, Double.NaN};
        public double[] length = {Double.NaN, Double.NaN};
    }

    /** One player's reading: the measures (already against its class) and the situations that do not depend on the item. */
    static class Row {
        RealMatchReportModel.Match m;
        RealMatchReportModel.Player p;
        Map<String, Double> y = new LinkedHashMap<>();
        Map<String, Double> raw = new LinkedHashMap<>();
        Map<String, String> ctx = new LinkedHashMap<>();
    }

    static double enemyResist(RealMatchReportModel.Match m, RealMatchReportModel.Player p, boolean armorOnly) {
        double out = 0;
        for (RealMatchReportModel.Player e : m.players) {
            if (e.team != p.team) {
                out += e.armorGold + (armorOnly ? 0 : e.mrGold);
            }
        }
        return out;
    }

    /** The two cuts that split the values in thirds. */
    static double[] terciles(List<Double> xs) {
        List<Double> v = new ArrayList<>();
        xs.stream().filter(x -> !Double.isNaN(x)).forEach(v::add);
        if (v.size() < 3) {
            return new double[]{Double.NaN, Double.NaN};
        }
        v.sort(null);
        return new double[]{v.get(v.size() / 3), v.get(2 * v.size() / 3)};
    }

    static String third(double x, double[] cut, List<String> names) {
        if (Double.isNaN(x) || Double.isNaN(cut[0])) {
            return null;
        }
        return x < cut[0] ? names.get(0) : x < cut[1] ? names.get(1) : names.get(2);
    }

    /** Every player with its measures against the mean of its class (and, for "passa", of its class in that composition). */
    static List<Row> rows(List<RealMatchReportModel.Match> matches, RealMatchReportModel.Settings s, Cuts cuts) {
        List<Double> defense = new ArrayList<>();
        List<Double> length = new ArrayList<>();
        for (RealMatchReportModel.Match m : matches) {
            length.add(m.minutes);
            for (RealMatchReportModel.Player p : m.players) {
                defense.add(enemyResist(m, p, false));
            }
        }
        cuts.defense = terciles(defense);
        cuts.length = terciles(length);
        Map<String, Double> through = new LinkedHashMap<>();
        for (RealMatchReportModel.Row r : RealMatchReportModel.rows(matches, s)) {
            if (!Double.isNaN(r.residual)) {
                through.put(r.m.id + "|" + r.p.key, r.residual);
            }
        }
        List<Row> out = new ArrayList<>();
        for (RealMatchReportModel.Match m : matches) {
            for (RealMatchReportModel.Player p : m.players) {
                if (p.cls == null || p.items.isEmpty()) {
                    continue;
                }
                Row r = new Row();
                r.m = m;
                r.p = p;
                double share = RealMatchReportModel.teamShare(m, p);
                double dealt = RealMatchReportModel.sum(p.dealtTo);
                if (!Double.isNaN(share)) {
                    r.raw.put("dano", share);
                }
                if (p.gold != null && p.gold > 0 && dealt > 0) {
                    r.raw.put("dano_ouro", Math.log(dealt / p.gold));
                }
                double th = RealMatchReportModel.through(p);
                if (!Double.isNaN(th)) {
                    r.raw.put("passa", th);
                }
                r.raw.put("vitoria", p.won ? 1.0 : 0.0);
                Double res = through.get(m.id + "|" + p.key);
                if (res != null) {
                    r.y.put("passa", res);
                }
                r.ctx.put("composicao", RealMatchReportModel.comp(m, p, s));
                double resist = enemyResist(m, p, false);
                r.ctx.put("defesa_inimiga", resist > 0 ? third(resist, cuts.defense, DIMENSIONS.get("defesa_inimiga")) : null);
                double armor = resist > 0 ? enemyResist(m, p, true) / resist : Double.NaN;
                r.ctx.put("resistencia_inimiga", Double.isNaN(armor) ? null
                        : armor >= cuts.armorHeavy ? "armadura" : armor <= cuts.mrHeavy ? "magica" : "equilibrada");
                r.ctx.put("duracao", third(m.minutes, cuts.length, DIMENSIONS.get("duracao")));
                out.add(r);
            }
        }
        // the class's mean of each measure (passa is already against the class in the same composition)
        for (String metric : List.of("dano", "dano_ouro", "vitoria")) {
            Map<String, List<Double>> byClass = new LinkedHashMap<>();
            for (Row r : out) {
                if (r.raw.containsKey(metric)) {
                    byClass.computeIfAbsent(r.p.cls, k -> new ArrayList<>()).add(r.raw.get(metric));
                }
            }
            for (Row r : out) {
                if (r.raw.containsKey(metric)) {
                    r.y.put(metric, r.raw.get(metric) - RealMatchReportModel.meanSe(byClass.get(r.p.cls))[0]);
                }
            }
        }
        return out;
    }

    /** The item's place in the purchase order as a situation ("1-2", "3+"); null for boots or when not known. */
    static String position(RealMatchReportModel.Player p, String item) {
        Integer pos = p.position.get(item);
        if (pos == null || pos <= 0) {
            return null;
        }
        return pos <= 2 ? "1-2" : "3+";
    }

    private static double sd(List<Double> xs) {
        return xs.size() < 2 ? 0 : RealMatchReportModel.meanSe(xs)[1] * Math.sqrt(xs.size());
    }

    /**
     * The holders against the non-holders of the same class: per class, the holders' mean minus the non-holders' mean,
     * weighted by the holders; its standard error from the spread of the measure over every player (so a class with
     * two players never looks certain). Null when fewer than {@code min} holders have someone to be compared with.
     */
    static Map<String, Object> compare(List<Row> holders, List<Row> others, String metric, double spread, int min) {
        Map<String, List<Double>> h = new TreeMap<>();
        Map<String, List<Double>> o = new TreeMap<>();
        for (Row r : holders) {
            if (r.y.containsKey(metric)) {
                h.computeIfAbsent(r.p.cls, k -> new ArrayList<>()).add(r.y.get(metric));
            }
        }
        for (Row r : others) {
            if (r.y.containsKey(metric)) {
                o.computeIfAbsent(r.p.cls, k -> new ArrayList<>()).add(r.y.get(metric));
            }
        }
        int n = 0;
        double effect = 0;
        double var = 0;
        List<Double> raw = new ArrayList<>();
        for (Map.Entry<String, List<Double>> e : h.entrySet()) {
            List<Double> other = o.get(e.getKey());
            if (other == null || other.isEmpty()) {
                continue;
            }
            int k = e.getValue().size();
            n += k;
            effect += k * (RealMatchReportModel.meanSe(e.getValue())[0] - RealMatchReportModel.meanSe(other)[0]);
            var += (double) k * k * spread * spread * (1.0 / k + 1.0 / other.size());
        }
        if (n < min) {
            return null;
        }
        java.util.Set<Long> ids = new LinkedHashSet<>();
        for (Row r : holders) {
            if (r.raw.containsKey(metric) && o.containsKey(r.p.cls)) {
                raw.add(r.raw.get(metric));
                ids.add(r.m.id);
            }
        }
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("n", n);
        c.put("efeito", RealMatchReportModel.round(new double[]{effect / n, Math.sqrt(var) / n}, 4));
        c.put("portadores", Math.round(RealMatchReportModel.meanSe(raw)[0] * 10000) / 10000.0);
        // the holders' matches (the newest first), to check them whole
        List<Long> list = new ArrayList<>(ids);
        java.util.Collections.reverse(list);
        c.put("partidas", list.size() > 20 ? new ArrayList<>(list.subList(0, 20)) : list);
        return c;
    }

    /**
     * Each item held by enough players: per measure, overall and in each situation, the effect against the class
     * (holders minus non-holders of the same class in the same situation). The item's place in the order compares the
     * holders who bought it there with every non-holder of the class.
     */
    public static Map<String, Object> history(List<RealMatchReportModel.Match> matches, RealMatchReportModel.Settings s, Cuts cuts) {
        List<Row> rows = rows(matches, s, cuts);
        Map<String, Double> spread = new LinkedHashMap<>();
        for (String metric : METRICS) {
            List<Double> all = new ArrayList<>();
            rows.forEach(r -> {
                if (r.y.containsKey(metric)) {
                    all.add(r.y.get(metric));
                }
            });
            spread.put(metric, sd(all));
        }
        Map<String, List<Row>> byItem = new TreeMap<>();
        Map<String, String> kinds = new LinkedHashMap<>();
        for (Row r : rows) {
            for (String it : new LinkedHashSet<>(r.p.items)) {
                byItem.computeIfAbsent(it, k -> new ArrayList<>()).add(r);
                if (r.p.kind.containsKey(it)) {
                    kinds.putIfAbsent(it, r.p.kind.get(it));
                }
            }
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map.Entry<String, List<Row>> e : byItem.entrySet()) {
            String item = e.getKey();
            List<Row> holders = e.getValue();
            if (holders.size() < s.minImpact) {
                continue;
            }
            List<Row> others = new ArrayList<>();
            for (Row r : rows) {
                if (!r.p.items.contains(item)) {
                    others.add(r);
                }
            }
            Map<String, Object> metrics = new LinkedHashMap<>();
            for (String metric : METRICS) {
                Map<String, Object> m = new LinkedHashMap<>();
                Map<String, Object> all = compare(holders, others, metric, spread.get(metric), s.minImpact);
                if (all == null) {
                    continue;
                }
                m.put("geral", all);
                for (Map.Entry<String, List<String>> d : DIMENSIONS.entrySet()) {
                    Map<String, Object> cells = new LinkedHashMap<>();
                    for (String v : d.getValue()) {
                        Function<Row, Boolean> in = "posicao".equals(d.getKey())
                                ? r -> v.equals(position(r.p, item)) : r -> v.equals(r.ctx.get(d.getKey()));
                        List<Row> h = new ArrayList<>();
                        holders.stream().filter(in::apply).forEach(h::add);
                        List<Row> o = new ArrayList<>();
                        if ("posicao".equals(d.getKey())) {
                            o.addAll(others);
                        } else {
                            others.stream().filter(in::apply).forEach(o::add);
                        }
                        Map<String, Object> c = compare(h, o, metric, spread.get(metric), s.minImpactCell);
                        if (c != null) {
                            cells.put(v, c);
                        }
                    }
                    if (!cells.isEmpty()) {
                        m.put(d.getKey(), cells);
                    }
                }
                metrics.put(metric, m);
            }
            if (metrics.isEmpty()) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("item", item);
            row.put("tipo", kinds.getOrDefault(item, "outros"));
            row.put("n", holders.size());
            row.put("metricas", metrics);
            items.add(row);
        }
        items.sort(Comparator.comparingDouble((Map<String, Object> r) -> -effectOf(r, "dano")).thenComparing(r -> (String) r.get("item")));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jogadores", rows.size());
        out.put("cortes", cutsOf(cuts));
        out.put("itens", items);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static double effectOf(Map<String, Object> row, String metric) {
        Map<String, Object> m = (Map<String, Object>) ((Map<String, Object>) row.get("metricas")).get(metric);
        if (m == null || m.get("geral") == null) {
            return Double.NEGATIVE_INFINITY;
        }
        return ((double[]) ((Map<String, Object>) m.get("geral")).get("efeito"))[0];
    }

    static Map<String, Object> cutsOf(Cuts c) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("defesa_inimiga", round0(c.defense));
        out.put("duracao", new double[]{Math.round(c.length[0] * 10) / 10.0, Math.round(c.length[1] * 10) / 10.0});
        out.put("armadura_min", c.armorHeavy);
        out.put("magica_max", c.mrHeavy);
        return out;
    }

    private static double[] round0(double[] x) {
        return new double[]{Math.round(x[0]), Math.round(x[1])};
    }

    // ------------------------------------------------------------------ from the simulations

    /** One item of one player of one real match, fought with and without it (the simulation's paired difference). */
    public static class SimItem {
        public long match;
        public String player;
        public String item;
        /** With minus without: the player's damage dealt (in % of its damage with the item), its damage taken (same), and its side's advantage. */
        public double damage;
        public double taken;
        public double advantage;
    }

    public static final List<String> SIM_METRICS = List.of("dano", "sofrido", "vantagem");

    /**
     * The simulated items in the same situations as the history: the mean paired difference of every (match, player)
     * that holds the item, and its standard error (the spread of those differences; the seeds are already averaged).
     */
    public static Map<String, Object> simulated(List<RealMatchReportModel.Match> matches, List<SimItem> sims,
                                                RealMatchReportModel.Settings s, Cuts cuts) {
        List<Row> rows = rows(matches, s, cuts);
        Map<String, Row> byKey = new LinkedHashMap<>();
        rows.forEach(r -> byKey.put(r.m.id + "|" + r.p.key, r));
        Map<String, List<Object[]>> byItem = new TreeMap<>();
        Map<String, String> kinds = new LinkedHashMap<>();
        for (SimItem x : sims) {
            Row r = byKey.get(x.match + "|" + x.player);
            if (r == null) {
                continue;
            }
            byItem.computeIfAbsent(x.item, k -> new ArrayList<>()).add(new Object[]{r, x});
            if (r.p.kind.containsKey(x.item)) {
                kinds.putIfAbsent(x.item, r.p.kind.get(x.item));
            }
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map.Entry<String, List<Object[]>> e : byItem.entrySet()) {
            String item = e.getKey();
            if (e.getValue().size() < s.minImpactCell) {
                continue;
            }
            Map<String, Object> metrics = new LinkedHashMap<>();
            for (String metric : SIM_METRICS) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("geral", simCell(e.getValue(), metric));
                for (Map.Entry<String, List<String>> d : DIMENSIONS.entrySet()) {
                    Map<String, Object> cells = new LinkedHashMap<>();
                    for (String v : d.getValue()) {
                        List<Object[]> in = new ArrayList<>();
                        for (Object[] x : e.getValue()) {
                            Row r = (Row) x[0];
                            String c = "posicao".equals(d.getKey()) ? position(r.p, item) : r.ctx.get(d.getKey());
                            if (v.equals(c)) {
                                in.add(x);
                            }
                        }
                        if (in.size() >= s.minImpactCell) {
                            cells.put(v, simCell(in, metric));
                        }
                    }
                    if (!cells.isEmpty()) {
                        m.put(d.getKey(), cells);
                    }
                }
                metrics.put(metric, m);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("item", item);
            row.put("tipo", kinds.getOrDefault(item, "outros"));
            row.put("n", e.getValue().size());
            row.put("metricas", metrics);
            items.add(row);
        }
        items.sort(Comparator.comparingDouble((Map<String, Object> r) -> -effectOf(r, "vantagem")).thenComparing(r -> (String) r.get("item")));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("cortes", cutsOf(cuts));
        out.put("itens", items);
        return out;
    }

    private static Map<String, Object> simCell(List<Object[]> xs, String metric) {
        List<Double> v = new ArrayList<>();
        for (Object[] x : xs) {
            SimItem si = (SimItem) x[1];
            v.add("dano".equals(metric) ? si.damage : "sofrido".equals(metric) ? si.taken : si.advantage);
        }
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("n", v.size());
        c.put("efeito", RealMatchReportModel.round(RealMatchReportModel.meanSe(v), 4));
        return c;
    }
}
