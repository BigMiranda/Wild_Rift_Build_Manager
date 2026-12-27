package com.ornnplanner.arena.guide;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Rodada 34, part 4: the measured qualities of a guide's exit, from its fights on the real cases (lane, duo, team fight,
 * escape against the lane opponents by presence, Rodada 22): effectiveness (the mean case score, 0-100), versatility
 * (how much of it holds against different opponents: the spread between them and the worst tenth), safety (how often it
 * survives and the worst tenth), carry (its damage per second in the team fights, on the cases' own scale) and the
 * difficulty (Rodada 35; "não medida" until then). Each threat-profile label of the opponents gets its own note, which
 * the reading uses as the note in context. The exit's name comes from the seed's rules over these qualities. Pure.
 */
public final class ExitQualities {

    private ExitQualities() {
    }

    /** The qualities compared between exits (difficulty is left out while it is not measured). */
    public static final List<String> AXES = List.of("efetividade", "versatilidade", "seguranca", "carregar");

    /** One fight of an exit on a case. */
    public static final class Fight {
        public String opponent;
        public String type;
        public double minute;
        public double score;
        public boolean survived;
        /** Damage dealt per second over the fight (NaN = not measured). */
        public double dps = Double.NaN;
        /** The case it was fought on (null = opponent, type and minute say it) and the enemy team, the lane opponent included. */
        public String key;
        public List<String> enemies = new ArrayList<>();

        public static Fight of(String opponent, String type, double minute, double score, boolean survived, double dps) {
            Fight f = new Fight();
            f.opponent = opponent;
            f.type = type;
            f.minute = minute;
            f.score = score;
            f.survived = survived;
            f.dps = dps;
            return f;
        }
    }

    /** The seed's rules (`qualidades` in guias_<patch>.yml). */
    public static final class Rules {
        public double spreadWeight = 1.0;
        public double gapWeight = 1.0;
        public double survivalWeight = 0.6;
        public double worstWeight = 0.4;
        /** Points of carry for a damage per second worth 1 on the cases' scale. */
        public double carryPoints = 50;
        public double dpsBase = 120;
        public double dpsPerMinute = 18;
        public String teamType = "equipe";
        /** Two exits closer than this (euclidean, over AXES) are the same exit (part 5). */
        public double minDistance = 12;
        public GuideStars.Ruler stars = new GuideStars.Ruler();
        /** quality -> {alto: [threshold, label], baixo: [threshold, label]}. */
        public Map<String, Map<String, Object[]>> names = new LinkedHashMap<>();
        public String balanced = "equilibrada";

        @SuppressWarnings("unchecked")
        public static Rules of(Map<String, Object> m) {
            Rules r = new Rules();
            if (m == null) {
                return r;
            }
            r.spreadWeight = GuideStars.number(m.get("peso_dispersao"), r.spreadWeight);
            r.gapWeight = GuideStars.number(m.get("peso_pior_decimo"), r.gapWeight);
            r.survivalWeight = GuideStars.number(m.get("peso_sobrevive"), r.survivalWeight);
            r.worstWeight = GuideStars.number(m.get("peso_pior_caso"), r.worstWeight);
            r.carryPoints = GuideStars.number(m.get("pontos_carregar"), r.carryPoints);
            Object dps = m.get("dps");
            if (dps instanceof Map) {
                r.dpsBase = GuideStars.number(((Map<String, Object>) dps).get("base"), r.dpsBase);
                r.dpsPerMinute = GuideStars.number(((Map<String, Object>) dps).get("por_minuto"), r.dpsPerMinute);
            }
            if (m.get("tipo_equipe") != null) {
                r.teamType = String.valueOf(m.get("tipo_equipe"));
            }
            r.minDistance = GuideStars.number(m.get("distancia_minima"), r.minDistance);
            r.stars = GuideStars.Ruler.of((Map<String, Object>) m.get("estrelas"));
            if (m.get("equilibrada") != null) {
                r.balanced = String.valueOf(m.get("equilibrada"));
            }
            Object names = m.get("nomes");
            if (names instanceof Map) {
                for (Map.Entry<String, Object> q : ((Map<String, Object>) names).entrySet()) {
                    Map<String, Object[]> sides = new LinkedHashMap<>();
                    for (String side : List.of("alto", "baixo")) {
                        Object v = ((Map<String, Object>) q.getValue()).get(side);
                        if (v instanceof Map) {
                            Map<String, Object> s = (Map<String, Object>) v;
                            sides.put(side, new Object[] {GuideStars.number(s.get("limite"), side.equals("alto") ? 60 : 35),
                                    String.valueOf(s.get("rotulo"))});
                        }
                    }
                    r.names.put(q.getKey(), sides);
                }
            }
            return r;
        }
    }

    /**
     * The qualities of an exit from its fights. {@code labels}: a champion's threat-profile labels (may be null or
     * throw: no labels). The map has the four axes (0-100, one decimal; carregar null without team fights), dificuldade
     * null, n, nota_ia (stars), confianca and por_perfil (label -> {nota, n}).
     */
    public static Map<String, Object> of(List<Fight> fights, Function<String, List<String>> labels, Rules rules) {
        List<Fight> fs = new ArrayList<>(fights);
        Map<String, Object> out = new LinkedHashMap<>();
        if (fs.isEmpty()) {
            out.put("n", 0);
            return out;
        }
        double[] scores = fs.stream().mapToDouble(f -> f.score).sorted().toArray();
        double mean = mean(scores);
        double p10 = quantile(scores, 0.1);
        // the opponents' notes (TreeMap: the same order on every run)
        Map<String, List<Double>> byOpponent = new TreeMap<>();
        for (Fight f : fs) {
            byOpponent.computeIfAbsent(f.opponent == null ? "?" : f.opponent, k -> new ArrayList<>()).add(f.score);
        }
        double[] opponentMeans = byOpponent.values().stream().mapToDouble(l -> l.stream().mapToDouble(d -> d).average().orElse(0)).toArray();
        double spread = sd(opponentMeans);
        double versatility = clamp100(100 - rules.spreadWeight * spread - rules.gapWeight * Math.max(0, mean - p10));
        double survived = fs.stream().filter(f -> f.survived).count() / (double) fs.size();
        double safety = clamp100(rules.survivalWeight * 100 * survived + rules.worstWeight * p10);
        Double carry = null;
        List<Double> team = new ArrayList<>();
        for (Fight f : fs) {
            if (rules.teamType.equals(f.type) && Double.isFinite(f.dps)) {
                team.add(f.dps / (rules.dpsBase + rules.dpsPerMinute * f.minute));
            }
        }
        if (!team.isEmpty()) {
            carry = clamp100(rules.carryPoints * team.stream().mapToDouble(d -> d).average().orElse(0));
        }
        out.put("efetividade", round1(clamp100(mean)));
        out.put("versatilidade", round1(versatility));
        out.put("seguranca", round1(safety));
        out.put("carregar", carry == null ? null : round1(carry));
        out.put("dificuldade", null);
        out.put("n", fs.size());
        out.put("oponentes", byOpponent.size());
        out.put("sobrevive", round1(100 * survived));
        out.put("pior_decimo", round1(p10));
        out.put("nota_ia", GuideStars.stars(mean, rules.stars));
        out.put("confianca", GuideStars.confidence(mean, sd(scores) / Math.sqrt(scores.length), scores.length, rules.stars));
        // the note by the opponents' profile labels
        Map<String, List<Double>> byLabel = new TreeMap<>();
        for (Fight f : fs) {
            List<String> ls;
            try {
                ls = labels == null || f.opponent == null ? null : labels.apply(f.opponent);
            } catch (RuntimeException e) {
                ls = null;
            }
            for (String l : ls == null ? List.<String>of() : ls) {
                byLabel.computeIfAbsent(l, k -> new ArrayList<>()).add(f.score);
            }
        }
        Map<String, Object> byProfile = new LinkedHashMap<>();
        byLabel.forEach((l, v) -> {
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("nota", GuideStars.stars(v.stream().mapToDouble(d -> d).average().orElse(0), rules.stars));
            cell.put("n", v.size());
            byProfile.put(l, cell);
        });
        out.put("por_perfil", byProfile);
        return out;
    }

    /**
     * The name from the qualities: the seed's labels of the qualities past their thresholds, the two farthest from the
     * middle first ("versátil e segura"); none = the seed's "equilibrada".
     */
    public static String name(Map<String, Object> q, Rules rules) {
        List<Object[]> tags = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object[]>> e : rules.names.entrySet()) {
            Object v = q == null ? null : q.get(e.getKey());
            if (!(v instanceof Number)) {
                continue;
            }
            double x = ((Number) v).doubleValue();
            Object[] hi = e.getValue().get("alto");
            Object[] lo = e.getValue().get("baixo");
            if (hi != null && x >= (double) hi[0]) {
                tags.add(new Object[] {x - (double) hi[0], hi[1]});
            } else if (lo != null && x <= (double) lo[0]) {
                tags.add(new Object[] {(double) lo[0] - x, lo[1]});
            }
        }
        if (tags.isEmpty()) {
            return capitalize(rules.balanced);
        }
        tags.sort(Comparator.comparingDouble((Object[] t) -> -(double) t[0]).thenComparing(t -> String.valueOf(t[1])));
        String name = tags.size() == 1 ? String.valueOf(tags.get(0)[1]) : tags.get(0)[1] + " e " + tags.get(1)[1];
        return capitalize(name);
    }

    /** True when b is at least as good as a in every measured axis and better in one (a is dominated). */
    public static boolean dominated(Map<String, Object> a, Map<String, Object> b) {
        boolean better = false;
        int compared = 0;
        for (String axis : AXES) {
            Object x = a.get(axis);
            Object y = b.get(axis);
            if (!(x instanceof Number) || !(y instanceof Number)) {
                continue;
            }
            compared++;
            double dx = ((Number) x).doubleValue();
            double dy = ((Number) y).doubleValue();
            if (dy < dx - 1e-9) {
                return false;
            }
            if (dy > dx + 1e-9) {
                better = true;
            }
        }
        return compared > 0 && better;
    }

    /** The euclidean distance over the axes both have. */
    public static double distance(Map<String, Object> a, Map<String, Object> b) {
        double s = 0;
        for (String axis : AXES) {
            Object x = a.get(axis);
            Object y = b.get(axis);
            if (x instanceof Number && y instanceof Number) {
                double d = ((Number) x).doubleValue() - ((Number) y).doubleValue();
                s += d * d;
            }
        }
        return Math.sqrt(s);
    }

    /**
     * Part 5: the exits kept from candidates (in order of preference): one is dropped when another kept dominates it, or
     * when it is closer than the seed's distance to one kept; at most {@code max}. Returns the kept indexes.
     */
    public static List<Integer> keep(List<Map<String, Object>> qualities, Rules rules, int max) {
        List<Integer> kept = new ArrayList<>();
        for (int i = 0; i < qualities.size() && kept.size() < max; i++) {
            Map<String, Object> q = qualities.get(i);
            boolean out = false;
            for (int j = 0; j < qualities.size() && !out; j++) {
                if (j != i && dominated(q, qualities.get(j))) {
                    out = true;
                }
            }
            for (int k : kept) {
                if (out) {
                    break;
                }
                out = distance(q, qualities.get(k)) < rules.minDistance;
            }
            if (!out) {
                kept.add(i);
            }
        }
        return kept;
    }

    static String capitalize(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static double mean(double[] v) {
        double s = 0;
        for (double d : v) {
            s += d;
        }
        return v.length == 0 ? 0 : s / v.length;
    }

    static double sd(double[] v) {
        if (v.length < 2) {
            return 0;
        }
        double m = mean(v);
        double s = 0;
        for (double d : v) {
            s += (d - m) * (d - m);
        }
        return Math.sqrt(s / (v.length - 1));
    }

    /** The q-quantile of sorted values (linear between neighbours). */
    static double quantile(double[] sorted, double q) {
        if (sorted.length == 0) {
            return 0;
        }
        double pos = q * (sorted.length - 1);
        int lo = (int) Math.floor(pos);
        int hi = Math.min(sorted.length - 1, lo + 1);
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo);
    }

    static double clamp100(double v) {
        return Math.max(0, Math.min(100, Double.isFinite(v) ? v : 0));
    }

    static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
