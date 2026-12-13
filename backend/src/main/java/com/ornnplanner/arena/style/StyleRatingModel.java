package com.ornnplanner.arena.style;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 28, part 3: the three readings of a champion's styles, pure. Effectiveness is measured (the profile fights'
 * points, 50 + 50 x the health margin, by part, with a normal interval over the fights; the build score of the style's
 * path), probability is observed (the style's prior from part 1, leaned by the meta's lane share and by the purposes of
 * the saved builds) and viable compares a style with the champion's best, interval included. Two highlights: "armadilha"
 * (likely and weak) and "aposta" (strong and rare), each with its measured reason. Every threshold comes from the seed
 * block {@code efetividade} of {@code perfis_ameaca_<patch>.yml}.
 */
public final class StyleRatingModel {

    private StyleRatingModel() {
    }

    /** A measured part: mean and its interval (low..high) over n readings. */
    public static class Part {
        public double mean;
        public double low;
        public double high;
        public int n;
        /** Standard error (0 with one reading). */
        public double se;
    }

    /** What a style brings to the rating. */
    public static class Input {
        public String key;
        public String name;
        /** The part 1 prior (0..1, the styles' sum 1). */
        public double prior;
        /** Probability leaning: the meta's lane share over the prior's lane factor, and the saved builds' purposes (1 = none). */
        public double laneLean = 1;
        public double purposeLean = 1;
        /** Points of each fight by part (duelos, equipe) and the build score (nota_builds, one value). */
        public Map<String, List<Double>> points = new LinkedHashMap<>();
    }

    public static class Rating {
        public String key;
        public Map<String, Part> parts = new LinkedHashMap<>();
        /** The weighted parts (null with nothing measured). */
        public Part effectiveness;
        public double probability;
        public boolean viable;
        /** Points below the champion's best style (0 for the best). */
        public double gap;
        /** "armadilha" | "aposta" | null */
        public String highlight;
        public String why;
        public String whyEn;
    }

    /** The mean and normal interval of a list of points (z from the seed). */
    public static Part part(List<Double> xs, double z) {
        if (xs == null || xs.isEmpty()) {
            return null;
        }
        Part p = new Part();
        p.n = xs.size();
        double sum = 0;
        for (double x : xs) {
            sum += x;
        }
        p.mean = sum / p.n;
        double var = 0;
        for (double x : xs) {
            var += (x - p.mean) * (x - p.mean);
        }
        p.se = p.n > 1 ? Math.sqrt(var / (p.n - 1) / p.n) : 0;
        p.low = ThreatProfileModel.round(p.mean - z * p.se);
        p.high = ThreatProfileModel.round(p.mean + z * p.se);
        p.mean = ThreatProfileModel.round(p.mean);
        p.se = ThreatProfileModel.round(p.se);
        return p;
    }

    /** The weighted mean of the measured parts (weights renormalized over them); the errors add in quadrature. */
    public static Part combine(Map<String, Part> parts, Map<String, Double> weights, double z) {
        double w = 0;
        double m = 0;
        double v = 0;
        int n = 0;
        for (Map.Entry<String, Part> e : parts.entrySet()) {
            double wi = weights.getOrDefault(e.getKey(), 0.0);
            if (e.getValue() == null || wi <= 0) {
                continue;
            }
            w += wi;
            m += wi * e.getValue().mean;
            v += wi * wi * e.getValue().se * e.getValue().se;
            n += e.getValue().n;
        }
        if (w <= 0) {
            return null;
        }
        Part p = new Part();
        p.mean = ThreatProfileModel.round(m / w);
        p.se = ThreatProfileModel.round(Math.sqrt(v) / w);
        p.low = ThreatProfileModel.round(p.mean - z * p.se);
        p.high = ThreatProfileModel.round(p.mean + z * p.se);
        p.n = n;
        return p;
    }

    /** The ratings of a champion's styles, in the inputs' order. */
    public static List<Rating> rate(Map<String, Object> seed, List<Input> styles) {
        Map<String, Object> block = ThreatProfileModel.map(seed.get("efetividade"));
        double z = ThreatProfileModel.num(block.get("z"), 1.96);
        Map<String, Double> weights = new LinkedHashMap<>();
        ThreatProfileModel.map(block.get("partes")).forEach((k, v) ->
                weights.put(k, ThreatProfileModel.num(ThreatProfileModel.map(v).get("peso"), 0)));
        double limit = ThreatProfileModel.num(ThreatProfileModel.map(block.get("viavel")).get("limiar"), 6);
        double trapMin = ThreatProfileModel.num(ThreatProfileModel.map(block.get("armadilha")).get("provavel_min"), 0.2);
        Map<String, Object> bet = ThreatProfileModel.map(block.get("aposta"));
        double betMax = ThreatProfileModel.num(bet.get("provavel_max"), 0.1);
        double betNear = ThreatProfileModel.num(bet.get("perto_do_melhor"), 3);

        List<Rating> out = new ArrayList<>();
        double mass = 0;
        for (Input in : styles) {
            mass += Math.max(0, in.prior * in.laneLean * in.purposeLean);
        }
        for (Input in : styles) {
            Rating r = new Rating();
            r.key = in.key;
            for (String k : weights.keySet()) {
                r.parts.put(k, part(in.points.get(k), z));
            }
            r.effectiveness = combine(r.parts, weights, z);
            double raw = Math.max(0, in.prior * in.laneLean * in.purposeLean);
            r.probability = ThreatProfileModel.round(mass <= 0 ? in.prior : raw / mass);
            out.add(r);
        }
        Rating best = null;
        for (Rating r : out) {
            if (r.effectiveness != null && (best == null || r.effectiveness.mean > best.effectiveness.mean)) {
                best = r;
            }
        }
        if (best == null) {
            return out;
        }
        for (Rating r : out) {
            if (r.effectiveness == null) {
                continue;
            }
            r.gap = ThreatProfileModel.round(best.effectiveness.mean - r.effectiveness.mean);
            // viable: within the threshold of the best, counting both intervals
            r.viable = r == best || r.effectiveness.high >= best.effectiveness.low - limit;
            String pct = Math.round(100 * r.probability) + "%";
            if (!r.viable && r.probability >= trapMin) {
                r.highlight = "armadilha";
                r.why = "provável (" + pct + ") e " + fmt(r.gap) + " pontos abaixo do melhor estilo (" + fmt(best.effectiveness.mean)
                        + "), além do limiar de " + fmt(limit) + " com o intervalo";
                r.whyEn = "likely (" + pct + ") and " + fmt(r.gap) + " points below the best style (" + fmt(best.effectiveness.mean)
                        + "), beyond the " + fmt(limit) + " threshold with the interval";
            } else if (r.viable && r.probability <= betMax && r.gap <= betNear) {
                r.highlight = "aposta";
                r.why = "efetivo (" + fmt(r.effectiveness.mean) + ", " + (r == best ? "o melhor" : fmt(r.gap) + " do melhor")
                        + ") e raro (" + pct + ")";
                r.whyEn = "effective (" + fmt(r.effectiveness.mean) + ", " + (r == best ? "the best" : fmt(r.gap) + " from the best")
                        + ") and rare (" + pct + ")";
            }
        }
        return out;
    }

    static String fmt(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r).replace('.', ',');
    }
}
