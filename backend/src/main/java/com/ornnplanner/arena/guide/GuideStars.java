package com.ornnplanner.arena.guide;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rodada 34: a note in stars, 0.0 to 5.0 in steps of 0.1. The AI's note is the build note's points (BuildScore's total)
 * on a straight line between the seed's two points (`estrelas` in guias_<patch>.yml); the confidence (fights and the 95%
 * range) goes beside it, never inside it. Pure.
 */
public final class GuideStars {

    private GuideStars() {
    }

    /** The points worth 0 and 5 stars. */
    public static final class Ruler {
        public double zero = 0;
        public double five = 80;

        public static Ruler of(Map<String, Object> m) {
            Ruler r = new Ruler();
            if (m != null) {
                r.zero = number(m.get("pontos_zero"), r.zero);
                r.five = number(m.get("pontos_cinco"), r.five);
            }
            if (r.five <= r.zero) {
                throw new IllegalStateException("estrelas: pontos_cinco tem de ser maior que pontos_zero");
            }
            return r;
        }
    }

    /** Points in stars (0.0 to 5.0, one decimal). */
    public static double stars(double points, Ruler r) {
        double x = 5 * (points - r.zero) / (r.five - r.zero);
        return round(Math.max(0, Math.min(5, Double.isFinite(x) ? x : 0)));
    }

    /** A note given by hand, kept between 0.0 and 5.0 with one decimal (null stays null). */
    public static Double clamp(Double v) {
        if (v == null || !Double.isFinite(v)) {
            return null;
        }
        return round(Math.max(0, Math.min(5, v)));
    }

    /** The confidence beside a note: the fights and the 95% range of the mean points, in stars. */
    public static Map<String, Object> confidence(double mean, double standardError, int fights, Ruler r) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("n", fights);
        out.put("baixo", stars(mean - 1.96 * standardError, r));
        out.put("alto", stars(mean + 1.96 * standardError, r));
        return out;
    }

    static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }

    static double number(Object o, double fallback) {
        return o instanceof Number ? ((Number) o).doubleValue() : fallback;
    }
}
