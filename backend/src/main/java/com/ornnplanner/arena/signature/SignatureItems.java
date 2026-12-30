package com.ornnplanner.arena.signature;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 40, the campaign: what each item gives a champion, by the signatures' formula and by real fights, and whether
 * the two agree well enough for the order to be shown. Pure.
 */
public final class SignatureItems {

    private SignatureItems() {
    }

    /** One item of one champion: what the formula says and what the fights gave, opponent by opponent. */
    public static class Gain {
        public String item;
        public double predicted;
        /** By opponent (a whole team or a duel), the mean over the builds drawn. */
        public List<Double> fought = new ArrayList<>();
        /** The same with only the first and only the second half of the builds drawn: how much the fights agree with themselves. */
        public List<Double> first = new ArrayList<>();
        public List<Double> second = new ArrayList<>();
    }

    /** The reading of a side (defense or damage) of a champion. */
    public static class Verdict {
        /** Spearman of the formula's order and the fights'; the ceiling is the fights' with themselves. */
        public double agreement;
        public double ceiling;
        /** What the formula's best items gave in the fights above the mean of the candidates, and its z over the opponents. */
        public double best;
        public double z;
        public boolean confirmed;
        public int items;
        public int opponents;
    }

    public static Verdict judge(List<Gain> gains, double minAgreement, double minZ, int top) {
        Verdict v = new Verdict();
        v.items = gains.size();
        v.opponents = gains.isEmpty() ? 0 : gains.get(0).fought.size();
        if (v.items < 4 || v.opponents < 4) {
            return v;
        }
        List<Double> said = new ArrayList<>();
        List<Double> real = new ArrayList<>();
        List<Double> one = new ArrayList<>();
        List<Double> two = new ArrayList<>();
        for (Gain g : gains) {
            said.add(g.predicted);
            real.add(mean(g.fought));
            one.add(mean(g.first));
            two.add(mean(g.second));
        }
        v.agreement = spearman(said, real);
        v.ceiling = spearman(one, two);
        List<Gain> order = new ArrayList<>(gains);
        order.sort(Comparator.comparingDouble((Gain g) -> -g.predicted));
        List<Double> above = new ArrayList<>();
        for (int o = 0; o < v.opponents; o++) {
            double all = 0;
            double best = 0;
            for (int i = 0; i < order.size(); i++) {
                double x = order.get(i).fought.get(o);
                all += x / order.size();
                best += i < top ? x / top : 0;
            }
            above.add(best - all);
        }
        v.best = mean(above);
        double sd = 0;
        for (double x : above) {
            sd += (x - v.best) * (x - v.best);
        }
        double se = Math.sqrt(sd / (above.size() - 1) / above.size());
        v.z = se <= 1e-12 ? 0 : v.best / se;
        v.confirmed = v.agreement >= minAgreement && v.z >= minZ;
        return v;
    }

    static double mean(List<Double> x) {
        double s = 0;
        for (double v : x) {
            s += v;
        }
        return x.isEmpty() ? 0 : s / x.size();
    }

    public static double spearman(List<Double> a, List<Double> b) {
        double[] x = ranks(a);
        double[] y = ranks(b);
        double m = (x.length + 1) / 2.0;
        double xy = 0;
        double xx = 0;
        double yy = 0;
        for (int i = 0; i < x.length; i++) {
            xy += (x[i] - m) * (y[i] - m);
            xx += (x[i] - m) * (x[i] - m);
            yy += (y[i] - m) * (y[i] - m);
        }
        return xx <= 0 || yy <= 0 ? 0 : xy / Math.sqrt(xx * yy);
    }

    private static double[] ranks(List<Double> v) {
        double[] out = new double[v.size()];
        for (int i = 0; i < out.length; i++) {
            int below = 0;
            int same = 0;
            for (double o : v) {
                below += o < v.get(i) ? 1 : 0;
                same += o == v.get(i) ? 1 : 0;
            }
            out[i] = below + (same + 1) / 2.0;
        }
        return out;
    }

    /** {@code gain} per 1,000 gold: a dear item does not come first for its price alone. */
    public static double perThousand(double gain, int cost) {
        return cost <= 0 ? 0 : gain * 1000 / cost;
    }

    /** A signature as the seed keeps it: three significant digits are far below what the fights' luck moves. */
    public static Map<String, Object> pack(SignatureModel.Signature s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tipo", few(s.type));
        m.put("cresce", few(s.scale));
        m.put("origem", few(s.origin));
        m.put("explosao", few(s.burst));
        m.put("finaliza", few(s.finishing));
        m.put("sobrevive", few(s.survival));
        m.put("vida", few(s.health));
        m.put("aguenta", few(s.holds));
        m.put("resistencia", few(s.resistance));
        Map<String, Object> rates = new LinkedHashMap<>();
        s.rates.forEach((t, r) -> rates.put(t, List.of(few(r.flat), few(r.maxHealth), few(r.movingHealth), few(r.ignores), few(r.idle))));
        m.put("ritmo", rates);
        m.put("protege", few(s.guards));
        return m;
    }

    private static Map<String, Object> few(Map<String, Double> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, few(v)));
        return out;
    }

    static double few(double v) {
        return Double.isNaN(v) || Double.isInfinite(v) ? 0 : new java.math.BigDecimal(v).round(new java.math.MathContext(4)).doubleValue();
    }
}
