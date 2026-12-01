package com.ornnplanner.arena.purpose;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Rodada 22, part 2: the real cases a build is tested in (who is likely across the lane and in the enemy team, by the
 * meta's presence) and how a fight's measures read against a purpose's victory condition. Pure and deterministic by the
 * seed; the fights are {@link RealCaseService}'s.
 */
public final class RealCaseModel {

    public static final List<String> LANES = List.of("Barão", "Selva", "Meio", "Dragão", "Suporte");

    private RealCaseModel() {
    }

    /** A budget of cases (casos_reais_<patch>.yml › orcamentos). */
    public static class Budget {
        /** Lane opponents (0 = all with presence). */
        public int opponents = 4;
        public int compositions = 1;
        public List<Double> minutes = new ArrayList<>(List.of(10.0, 18.0));
        public List<String> types = new ArrayList<>(List.of("rota", "dupla", "equipe", "fuga"));
        public List<String> paces = new ArrayList<>(List.of("padrao"));
        public int seeds = 1;
    }

    /** One case: a fight of the build against a likely opponent, in a likely team, at a minute and a pace. */
    public static class Case {
        public String opponent;
        public double opponentWeight;
        public List<String> allies = new ArrayList<>();
        public List<String> enemies = new ArrayList<>();
        public String type;
        public double minute;
        public String pace;
        public int seed;
        public long sample;
        public double weight;

        public String key() {
            return String.join("|", opponent, String.join(",", allies), String.join(",", enemies), type,
                    String.format(Locale.ROOT, "%.1f", minute), pace, String.valueOf(seed));
        }
    }

    /**
     * The cases of a champion in a lane. {@code presence}: lane -> champion -> presence (the meta's; a lane without meta
     * lists its champions with presence 1). Opponents by presence across the lane; each composition draws one champion per
     * other lane for each side, weighted by presence, never twice the same.
     */
    public static List<Case> cases(String champion, String lane, Map<String, Map<String, Double>> presence, Budget b, long seed) {
        List<Map.Entry<String, Double>> rivals = new ArrayList<>();
        presence.getOrDefault(lane, Map.of()).forEach((c, p) -> {
            if (!c.equals(champion) && p > 0) {
                rivals.add(Map.entry(c, p));
            }
        });
        rivals.sort(Comparator.<Map.Entry<String, Double>>comparingDouble(e -> -e.getValue()).thenComparing(Map.Entry::getKey));
        List<Map.Entry<String, Double>> chosen = b.opponents <= 0 || rivals.size() <= b.opponents ? rivals : rivals.subList(0, b.opponents);
        double sum = chosen.stream().mapToDouble(Map.Entry::getValue).sum();
        List<Case> out = new ArrayList<>();
        int n = chosen.size() * Math.max(1, b.compositions) * b.minutes.size() * b.types.size() * b.paces.size() * Math.max(1, b.seeds);
        for (Map.Entry<String, Double> r : chosen) {
            for (int c = 0; c < Math.max(1, b.compositions); c++) {
                Random rnd = new Random(seed * 1_000_003L + r.getKey().hashCode() * 31L + c);
                List<String> taken = new ArrayList<>(List.of(champion, r.getKey()));
                List<String> allies = new ArrayList<>();
                List<String> enemies = new ArrayList<>();
                for (String other : LANES) {
                    if (other.equals(lane)) {
                        continue;
                    }
                    String e = draw(presence.getOrDefault(other, Map.of()), taken, rnd);
                    if (e != null) {
                        enemies.add(e);
                        taken.add(e);
                    }
                    String a = draw(presence.getOrDefault(other, Map.of()), taken, rnd);
                    if (a != null) {
                        allies.add(a);
                        taken.add(a);
                    }
                }
                for (double minute : b.minutes) {
                    for (String type : b.types) {
                        for (String pace : b.paces) {
                            for (int s = 0; s < Math.max(1, b.seeds); s++) {
                                Case k = new Case();
                                k.opponent = r.getKey();
                                k.opponentWeight = sum <= 0 ? 1.0 / chosen.size() : r.getValue() / sum;
                                k.allies = allies;
                                k.enemies = enemies;
                                k.type = type;
                                k.minute = minute;
                                k.pace = pace;
                                k.seed = s;
                                k.sample = seed * 7919L + out.size() * 104729L + s;
                                k.weight = k.opponentWeight / Math.max(1, n / Math.max(1, chosen.size()));
                                out.add(k);
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    /** One champion of a lane drawn by presence, none of {@code taken} (null = none left). Ties by name: deterministic. */
    static String draw(Map<String, Double> lane, List<String> taken, Random rnd) {
        List<Map.Entry<String, Double>> pool = new ArrayList<>();
        new java.util.TreeMap<>(lane).forEach((c, p) -> {
            if (!taken.contains(c) && p > 0) {
                pool.add(Map.entry(c, p));
            }
        });
        double total = pool.stream().mapToDouble(Map.Entry::getValue).sum();
        if (pool.isEmpty() || total <= 0) {
            return null;
        }
        double x = rnd.nextDouble() * total;
        for (Map.Entry<String, Double> e : pool) {
            x -= e.getValue();
            if (x <= 0) {
                return e.getKey();
            }
        }
        return pool.get(pool.size() - 1).getKey();
    }

    // ------------------------------------------------------------------ a fight against a purpose

    /** A fight's measures read against a purpose's victory condition. */
    public static class Reading {
        /** 0..1 */
        public double score;
        /** Each victory measure, 0..1 (only the ones the fight type has). */
        public Map<String, Double> parts = new LinkedHashMap<>();
    }

    /**
     * The purpose's victory measures of a fight (Arena's row for the build: dano_causado, dano_recebido, tempo_vivo,
     * duracao, controle, curas, escudos, segura, iniciou, estruturas, and the advantage) at a minute, each 0..1 by the
     * seed's scales, weighted by the purpose. Structures count only in lane fights.
     */
    @SuppressWarnings("unchecked")
    public static Reading read(Map<String, Double> victory, Map<String, Double> m, double advantage, String type, double minute,
                               Map<String, Object> scales) {
        double length = Math.max(1e-6, m.getOrDefault("duracao", 1.0));
        Map<String, Double> parts = new LinkedHashMap<>();
        for (String k : victory.keySet()) {
            Double v = null;
            switch (k) {
                case "dps":
                    v = m.getOrDefault("dano_causado", 0.0) / length / scale(scales.get("dps"), minute, 120, 18);
                    break;
                case "sofrido":
                    v = 1 - m.getOrDefault("dano_recebido", 0.0) / length / scale(scales.get("sofrido"), minute, 150, 20);
                    break;
                case "vivo":
                    v = m.getOrDefault("tempo_vivo", length) / length;
                    break;
                case "controle":
                    v = m.getOrDefault("controle", 0.0) / length / scale(scales.get("controle"), minute, 0.4, 0);
                    break;
                case "segura":
                    v = m.getOrDefault("segura", 0.0) / length / scale(scales.get("segura"), minute, 2, 0);
                    break;
                case "inicia":
                    v = m.getOrDefault("iniciou", 0.0);
                    break;
                case "protege":
                    v = (m.getOrDefault("curas", 0.0) + m.getOrDefault("escudos", 0.0)) / length / scale(scales.get("protege"), minute, 30, 5);
                    break;
                case "duelo":
                    v = (advantage + 1) / 2;
                    break;
                case "estruturas":
                    if ("rota".equals(type)) {
                        v = m.getOrDefault("estruturas", 0.0) / length / scale(scales.get("estruturas"), minute, 60, 10);
                    }
                    break;
                default:
                    break;
            }
            if (v != null) {
                parts.put(k, Math.max(0, Math.min(1, v)));
            }
        }
        Reading r = new Reading();
        r.parts = parts;
        double sum = 0;
        double w = 0;
        for (Map.Entry<String, Double> e : parts.entrySet()) {
            double wk = victory.getOrDefault(e.getKey(), 0.0);
            sum += wk * e.getValue();
            w += wk;
        }
        r.score = w <= 0 ? 0 : sum / w;
        return r;
    }

    @SuppressWarnings("unchecked")
    static double scale(Object spec, double minute, double base, double perMinute) {
        if (spec instanceof Number) {
            return Math.max(1e-9, ((Number) spec).doubleValue());
        }
        if (spec instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) spec;
            base = PurposeModel.num(m.get("base"), base);
            perMinute = PurposeModel.num(m.get("por_minuto"), perMinute);
        }
        return Math.max(1e-9, base + perMinute * minute);
    }

    /** A note 0-100 over readings with their weights; the low percentile and the worst ones go with it. */
    public static double weighted(List<double[]> scoreAndWeight) {
        double s = 0;
        double w = 0;
        for (double[] x : scoreAndWeight) {
            s += x[0] * x[1];
            w += x[1];
        }
        return w <= 0 ? 0 : 100 * s / w;
    }

    /** The fight types with a lane of the full map: the Rift's lanes; jungle and support fight in the open. */
    public static String riftLane(String lane) {
        switch (lane == null ? "" : lane) {
            case "Barão":
                return "barao";
            case "Dragão":
                return "dragao";
            case "Meio":
                return "meio";
            default:
                return null;
        }
    }

    static final Set<String> TYPES = Set.of("rota", "dupla", "equipe", "fuga");
}
