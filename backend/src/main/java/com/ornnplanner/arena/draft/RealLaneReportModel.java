package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Partidas › Relatórios, the lane duels (pure): every player against its lane opponent (the estimated lanes, the user's
 * form for the user), read from the Dados tooltips. Four measures from the player's side: its part of the damage the
 * two traded (even = 50%), its kills of the opponent minus the opponent's of it, its gold minus the opponent's at the
 * end, and victories. Grouped by what the player brought (champion, class, build archetype, each item) against what the
 * opponent brought (champion, class, archetype). A duel is symmetric, so a champion's or class's value is read against
 * the even value; an item's against the players of the same class without it, facing the same kind of opponent.
 * Association, never cause.
 */
public final class RealLaneReportModel {

    private RealLaneReportModel() {
    }

    public static final List<String> MEASURES = List.of("troca", "abates", "ouro", "vitoria");
    /** What the player brought, and what the opponent brought. */
    public static final List<String> MINE = List.of("campeao", "classe", "arquetipo", "item");
    public static final List<String> THEIRS = List.of("campeao", "classe", "arquetipo");
    /** The value of an even duel. */
    public static final Map<String, Double> EVEN = Map.of("troca", 0.5, "abates", 0.0, "ouro", 0.0, "vitoria", 0.5);

    /** One player against its lane opponent in one match. */
    static class Duel {
        RealMatchReportModel.Match m;
        RealMatchReportModel.Player p;
        RealMatchReportModel.Player o;
        Map<String, Double> y = new LinkedHashMap<>();
    }

    /** Every player that has a lane opponent on the other team, with the measures that were read. */
    static List<Duel> duels(List<RealMatchReportModel.Match> matches) {
        List<Duel> out = new ArrayList<>();
        for (RealMatchReportModel.Match m : matches) {
            Map<String, RealMatchReportModel.Player> byKey = new LinkedHashMap<>();
            m.players.forEach(p -> byKey.put(p.key, p));
            for (RealMatchReportModel.Player p : m.players) {
                RealMatchReportModel.Player o = p.laneOpponent == null ? null : byKey.get(p.laneOpponent);
                if (o == null || o.team == p.team || p.champion == null || o.champion == null) {
                    continue;
                }
                Duel d = new Duel();
                d.m = m;
                d.p = p;
                d.o = o;
                if (!p.dealtTo.isEmpty() && !o.dealtTo.isEmpty()) {
                    double a = p.dealtTo.getOrDefault(o.key, 0.0);
                    double b = o.dealtTo.getOrDefault(p.key, 0.0);
                    if (a + b > 0) {
                        d.y.put("troca", a / (a + b));
                    }
                }
                if (p.killsRead && o.killsRead) {
                    d.y.put("abates", p.killsOf.getOrDefault(o.key, 0.0) - o.killsOf.getOrDefault(p.key, 0.0));
                }
                if (p.gold != null && o.gold != null) {
                    d.y.put("ouro", p.gold - o.gold);
                }
                d.y.put("vitoria", p.won ? 1.0 : 0.0);
                out.add(d);
            }
        }
        return out;
    }

    static List<String> mine(Duel d, String kind) {
        switch (kind) {
            case "campeao":
                return one(d.p.champion);
            case "classe":
                return one(d.p.cls);
            case "arquetipo":
                return one(d.p.archetype);
            default:
                return new ArrayList<>(new LinkedHashSet<>(d.p.items));
        }
    }

    static String theirs(Duel d, String kind) {
        return "campeao".equals(kind) ? d.o.champion : "classe".equals(kind) ? d.o.cls : d.o.archetype;
    }

    private static List<String> one(String s) {
        return s == null ? List.of() : List.of(s);
    }

    /** The standard deviation of a measure over every duel (the floor of a small group's error). */
    static Map<String, Double> spreads(List<Duel> duels) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String k : MEASURES) {
            List<Double> v = new ArrayList<>();
            duels.forEach(d -> {
                if (d.y.containsKey(k)) {
                    v.add(d.y.get(k));
                }
            });
            out.put(k, v.size() < 2 ? 0 : RealMatchReportModel.meanSe(v)[1] * Math.sqrt(v.size()));
        }
        return out;
    }

    /** Mean and its standard error, never below the measure's spread over every duel / sqrt(n). */
    static double[] meanSe(List<Duel> ds, String k, double spread) {
        List<Double> v = new ArrayList<>();
        ds.forEach(d -> {
            if (d.y.containsKey(k)) {
                v.add(d.y.get(k));
            }
        });
        if (v.isEmpty()) {
            return null;
        }
        double[] ms = RealMatchReportModel.meanSe(v);
        return new double[]{ms[0], Math.max(ms[1], spread / Math.sqrt(v.size())), v.size()};
    }

    /**
     * The report: how many duels, and for each kind of matchup ("campeao|classe": the player's champion against the
     * opponent's class...) its rows, the most seen first. Each row: what each side brought, the duels, the matches,
     * and per measure the value [mean, se], the effect [against even or against the class without the item, se] and,
     * for items, the class without the item [mean, n]. "voce" is the same over the user's own duels only.
     */
    public static Map<String, Object> report(List<RealMatchReportModel.Match> matches, int min, int limit) {
        List<Duel> all = duels(matches);
        Map<String, Double> spread = spreads(all);
        List<Duel> mine = new ArrayList<>();
        all.forEach(d -> {
            if (d.p.me) {
                mine.add(d);
            }
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("duelos", all.size());
        out.put("seus_duelos", mine.size());
        out.put("normal", EVEN);
        out.put("todos", combos(all, all, spread, min, limit));
        out.put("voce", combos(mine, all, spread, 1, limit));
        return out;
    }

    static Map<String, Object> combos(List<Duel> duels, List<Duel> pool, Map<String, Double> spread, int min, int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String mk : MINE) {
            for (String tk : THEIRS) {
                out.put(mk + "|" + tk, rows(duels, pool, mk, tk, spread, min, limit));
            }
        }
        return out;
    }

    static List<Map<String, Object>> rows(List<Duel> duels, List<Duel> pool, String mk, String tk, Map<String, Double> spread,
                                          int min, int limit) {
        Map<String, List<Duel>> groups = new TreeMap<>();
        for (Duel d : duels) {
            String them = theirs(d, tk);
            if (them == null) {
                continue;
            }
            for (String me : mine(d, mk)) {
                groups.computeIfAbsent(me + "\u0000" + them, k -> new ArrayList<>()).add(d);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, List<Duel>> e : groups.entrySet()) {
            List<Duel> g = e.getValue();
            if (g.size() < min) {
                continue;
            }
            String[] k = e.getKey().split("\u0000", 2);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("meu", k[0]);
            row.put("deles", k[1]);
            row.put("n", g.size());
            List<Long> ids = new ArrayList<>();
            g.forEach(d -> {
                if (!ids.contains(d.m.id)) {
                    ids.add(d.m.id);
                }
            });
            row.put("partidas", ids.size() > 12 ? ids.subList(0, 12) : ids);
            Map<String, Object> measures = new LinkedHashMap<>();
            for (String m : MEASURES) {
                double[] v = meanSe(g, m, spread.get(m));
                if (v == null) {
                    continue;
                }
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("valor", RealMatchReportModel.round(new double[]{v[0], v[1]}, 4));
                c.put("n", (int) v[2]);
                double[] effect = {v[0] - EVEN.get(m), v[1]};
                if ("item".equals(mk)) {
                    double[] w = without(g, pool, k[0], k[1], tk, m, spread.get(m));
                    if (w == null) {
                        effect = null;
                    } else {
                        c.put("sem", new double[]{Math.round(w[0] * 10000) / 10000.0, w[2]});
                        effect = new double[]{w[3], w[1]};
                    }
                }
                if (effect != null) {
                    c.put("efeito", RealMatchReportModel.round(effect, 4));
                }
                measures.put(m, c);
            }
            row.put("medidas", measures);
            out.add(row);
        }
        out.sort(Comparator.comparingInt((Map<String, Object> r) -> -(int) r.get("n"))
                .thenComparing(r -> (String) r.get("meu")).thenComparing(r -> (String) r.get("deles")));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /**
     * The item's holders against the players of the same class without it, facing the same kind of opponent: per class,
     * holders' mean minus non-holders' mean, weighted by the holders (as the item impact's history). Returns {the
     * non-holders' mean weighted the same way, the effect's standard error, the non-holders counted, the effect}; null
     * when no holder's class has a non-holder to compare with.
     */
    static double[] without(List<Duel> holders, List<Duel> pool, String item, String them, String tk, String m, double spread) {
        Map<String, List<Double>> h = new TreeMap<>();
        Map<String, List<Double>> o = new TreeMap<>();
        for (Duel d : holders) {
            if (d.p.cls != null && d.y.containsKey(m)) {
                h.computeIfAbsent(d.p.cls, x -> new ArrayList<>()).add(d.y.get(m));
            }
        }
        for (Duel d : pool) {
            if (d.p.cls != null && h.containsKey(d.p.cls) && them.equals(theirs(d, tk)) && !d.p.items.contains(item) && d.y.containsKey(m)) {
                o.computeIfAbsent(d.p.cls, x -> new ArrayList<>()).add(d.y.get(m));
            }
        }
        int n = 0;
        int others = 0;
        double base = 0;
        double effect = 0;
        double var = 0;
        for (Map.Entry<String, List<Double>> e : h.entrySet()) {
            List<Double> other = o.get(e.getKey());
            if (other == null || other.isEmpty()) {
                continue;
            }
            int k = e.getValue().size();
            double mo = RealMatchReportModel.meanSe(other)[0];
            n += k;
            others += other.size();
            base += k * mo;
            effect += k * (RealMatchReportModel.meanSe(e.getValue())[0] - mo);
            var += (double) k * k * spread * spread * (1.0 / k + 1.0 / other.size());
        }
        if (n == 0) {
            return null;
        }
        return new double[]{base / n, Math.sqrt(var) / n, others, effect / n};
    }
}
