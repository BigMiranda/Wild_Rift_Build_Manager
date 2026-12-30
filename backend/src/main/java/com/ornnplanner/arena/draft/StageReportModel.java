package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the real matches say on the stream's pause (docs/ao-vivo-estudio.md), pure: who a player's damage comes from by lane,
 * who hits the user from outside their lane beyond what is usual there, and the enemy items that go with hitting harder and
 * with winning. Association in the history, never cause: each reading is against what the same lanes (or the same class)
 * usually do, and only what luck alone would seldom make is said.
 */
public final class StageReportModel {

    /** The fewest matches of a champion, and of an item, to speak of it. */
    static final int FEW = 5;
    static final int FEW_ITEM = 20;
    static final int FEW_WIN = 40;
    /** Standard errors past luck: for a champion, and for an item (dozens of them are looked at together). */
    static final double SURE = 1.96;
    static final double SURE_ITEM = 2.6;
    private static final int LIST = 6;

    private StageReportModel() {
    }

    /** One attacker's part of the damage aimed at one player. */
    private static final class Hit {
        RealMatchReportModel.Match m;
        RealMatchReportModel.Player by;
        RealMatchReportModel.Player on;
        double part;
        boolean rival;
    }

    private static List<Hit> hits(List<RealMatchReportModel.Match> matches) {
        List<Hit> out = new ArrayList<>();
        for (RealMatchReportModel.Match m : matches) {
            for (RealMatchReportModel.Player on : m.players) {
                double all = RealMatchReportModel.sum(on.preFrom);
                if (all <= 0 || on.lane == null) {
                    continue;
                }
                for (RealMatchReportModel.Player by : m.players) {
                    if (by.team == on.team || by.lane == null) {
                        continue;
                    }
                    Hit h = new Hit();
                    h.m = m;
                    h.by = by;
                    h.on = on;
                    h.part = on.preFrom.getOrDefault(by.key, 0.0) / all;
                    h.rival = by.key.equals(on.laneOpponent);
                    out.add(h);
                }
            }
        }
        return out;
    }

    private static String pair(Hit h) {
        return h.by.lane + ">" + h.on.lane;
    }

    /**
     * {rotas, fora, itensDano, itensVitoria, partidas}; empty lists where there is nothing to say. {@code plays} (champion,
     * lane): the lanes are estimated by the champion, so one that also plays the user's lane may well have been the opponent.
     */
    public static Map<String, Object> report(List<RealMatchReportModel.Match> everyone, Map<String, Object> impact,
                                             java.util.function.BiPredicate<String, String> plays, java.util.function.Predicate<String> finished) {
        List<Hit> hits = hits(everyone);
        Map<String, List<Double>> usual = new TreeMap<>();
        hits.forEach(h -> usual.computeIfAbsent(pair(h), k -> new ArrayList<>()).add(h.part));
        Map<String, Double> mean = new TreeMap<>();
        usual.forEach((k, v) -> mean.put(k, RealMatchReportModel.meanSe(v)[0]));
        List<Hit> mine = new ArrayList<>();
        hits.stream().filter(h -> h.on.me).forEach(mine::add);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("partidas", everyone.size());
        out.put("usual", mean);
        out.put("rotas", lanes(mine));
        out.put("vida", health(hits));
        out.put("fora", outsiders(mine, mean, plays));
        out.put("itensDano", hurting(hits, mean));
        out.put("itensVitoria", winning(impact, finished));
        return out;
    }

    /** Where the user's damage comes from, in the lane they play most: {rota, n, de: [{rota, parte, rival}]}. */
    private static Map<String, Object> lanes(List<Hit> mine) {
        Map<String, Integer> played = new TreeMap<>();
        Map<String, List<Double>> from = new TreeMap<>();
        mine.stream().filter(h -> h.rival).forEach(h -> played.merge(h.on.lane, 1, Integer::sum));
        String lane = played.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        if (lane == null || played.get(lane) < FEW) {
            return Map.of();
        }
        mine.stream().filter(h -> lane.equals(h.on.lane)).forEach(h -> from.computeIfAbsent(h.by.lane, k -> new ArrayList<>()).add(h.part));
        List<Map<String, Object>> rows = new ArrayList<>();
        from.forEach((k, v) -> rows.add(new LinkedHashMap<>(Map.of("rota", k, "parte", RealMatchReportModel.meanSe(v)[0], "rival", k.equals(lane)))));
        rows.sort(Comparator.comparingDouble(r -> -(Double) r.get("parte")));
        return Map.of("rota", lane, "n", played.get(lane), "de", rows);
    }

    /**
     * Whether who builds more health takes more of their damage from the lane opponent: {muita, pouca (the opponent's part, by
     * the third with the most and with the least health of each lane), n (in each third), certo}.
     */
    private static Map<String, Object> health(List<Hit> hits) {
        Map<String, List<Hit>> byLane = new TreeMap<>();
        hits.stream().filter(h -> h.rival && !h.on.items.isEmpty()).forEach(h -> byLane.computeIfAbsent(h.on.lane, k -> new ArrayList<>()).add(h));
        List<Double> much = new ArrayList<>();
        List<Double> little = new ArrayList<>();
        byLane.values().forEach(l -> {
            l.sort(Comparator.comparingDouble(h -> h.on.healthGold));
            int third = l.size() / 3;
            l.subList(0, third).forEach(h -> little.add(h.part));
            l.subList(l.size() - third, l.size()).forEach(h -> much.add(h.part));
        });
        if (much.size() < FEW_WIN) {
            return Map.of();
        }
        double[] a = RealMatchReportModel.meanSe(much);
        double[] b = RealMatchReportModel.meanSe(little);
        return Map.of("muita", a[0], "pouca", b[0], "n", much.size(), "certo", Math.abs(a[0] - b[0]) / Math.hypot(a[1], b[1]) >= SURE);
    }

    /** The champions of other lanes that hit the user beyond what their lane usually does: {campeao, parte, usual, n, v}. */
    private static List<Map<String, Object>> outsiders(List<Hit> mine, Map<String, Double> usual, java.util.function.BiPredicate<String, String> plays) {
        Map<String, List<Hit>> by = new TreeMap<>();
        List<Double> all = new ArrayList<>();
        for (Hit h : mine) {
            if (!h.rival && !plays.test(h.by.champion, h.on.lane)) {
                by.computeIfAbsent(h.by.champion, k -> new ArrayList<>()).add(h);
                all.add(h.part - usual.get(pair(h)));
            }
        }
        double spread = spread(all);
        List<Map<String, Object>> out = new ArrayList<>();
        by.forEach((champion, hs) -> {
            double over = hs.stream().mapToDouble(h -> h.part - usual.get(pair(h))).average().orElse(0);
            double z = over / (spread / Math.sqrt(hs.size()));
            if (hs.size() >= FEW && z >= SURE) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("campeao", champion);
                r.put("parte", hs.stream().mapToDouble(h -> h.part).average().orElse(0));
                r.put("usual", hs.stream().mapToDouble(h -> usual.get(pair(h))).average().orElse(0));
                r.put("n", hs.size());
                r.put("v", (int) hs.stream().filter(h -> h.on.won).count());
                out.add(r);
            }
        });
        out.sort(Comparator.comparingDouble(r -> -((Double) r.get("parte") - (Double) r.get("usual"))));
        return out.subList(0, Math.min(LIST, out.size()));
    }

    /**
     * The items whose holders hit harder than the same lanes do: {item, mais (part above the usual), n}. By player and
     * match, not by victim: the five parts of one player's match are not five proofs. Against the same class's other players.
     */
    private static List<Map<String, Object>> hurting(List<Hit> hits, Map<String, Double> usual) {
        Map<String, double[]> each = new LinkedHashMap<>();
        Map<String, RealMatchReportModel.Player> who = new LinkedHashMap<>();
        for (Hit h : hits) {
            String k = h.m.id + "|" + h.by.key;
            double[] s = each.computeIfAbsent(k, x -> new double[2]);
            s[0] += h.part - usual.get(pair(h));
            s[1]++;
            who.put(k, h.by);
        }
        Map<String, List<Double>> byClass = new TreeMap<>();
        Map<String, Double> over = new LinkedHashMap<>();
        each.forEach((k, s) -> {
            over.put(k, s[0] / s[1]);
            byClass.computeIfAbsent(String.valueOf(who.get(k).cls), x -> new ArrayList<>()).add(s[0] / s[1]);
        });
        Map<String, List<Double>> holders = new TreeMap<>();
        List<Double> all = new ArrayList<>();
        over.forEach((k, v) -> {
            double against = v - RealMatchReportModel.meanSe(byClass.get(String.valueOf(who.get(k).cls)))[0];
            all.add(against);
            new LinkedHashSet<>(who.get(k).items).forEach(i -> holders.computeIfAbsent(i, x -> new ArrayList<>()).add(against));
        });
        double spread = spread(all);
        List<Map<String, Object>> out = new ArrayList<>();
        holders.forEach((item, v) -> {
            double m = RealMatchReportModel.meanSe(v)[0];
            if (v.size() >= FEW_ITEM && m / (spread / Math.sqrt(v.size())) >= SURE_ITEM) {
                out.add(new LinkedHashMap<>(Map.of("item", item, "mais", m, "n", v.size())));
            }
        });
        out.sort(Comparator.comparingDouble(r -> -(Double) r.get("mais")));
        return out.subList(0, Math.min(LIST, out.size()));
    }

    /**
     * The items that go with winning when bought first or second, against the same class without them: {item, venceu, mais, n,
     * certo (past luck)}. Only the first two: a late item is also bought because the match was already won.
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> winning(Map<String, Object> impact, java.util.function.Predicate<String> finished) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : (List<Map<String, Object>>) impact.getOrDefault("itens", List.of())) {
            Map<String, Object> win = (Map<String, Object>) ((Map<String, Object>) row.get("metricas")).getOrDefault("vitoria", Map.of());
            Map<String, Object> early = (Map<String, Object>) ((Map<String, Object>) win.getOrDefault("posicao", Map.of())).get("1-2");
            if (early == null || ((Number) early.get("n")).intValue() < FEW_WIN || !finished.test(String.valueOf(row.get("item")))) {
                continue;
            }
            double[] e = (double[]) early.get("efeito");
            if (e[1] > 0 && e[0] > 0) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("item", row.get("item"));
                r.put("venceu", early.get("portadores"));
                r.put("mais", e[0]);
                r.put("n", early.get("n"));
                r.put("certo", e[0] / e[1] >= SURE_ITEM);
                r.put("z", e[0] / e[1]);
                out.add(r);
            }
        }
        out.sort(Comparator.comparingDouble(r -> -(Double) r.get("z")));
        return out.subList(0, Math.min(LIST, out.size()));
    }

    private static double spread(List<Double> xs) {
        return xs.size() < 2 ? 1 : Math.max(1e-9, RealMatchReportModel.meanSe(xs)[1] * Math.sqrt(xs.size()));
    }
}
