package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.RuneCatalog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 24, part 3 (pure): what the calibration of the simulation against the real matches computes. A player's
 * share of its team (damage dealt, damage taken, healing and shields) in the simulated team fight is set against the
 * same share in the match's Dados screen; the rank agreement (Spearman), the mean error in points and the bias by class
 * say where the simulator follows the real game and where it does not. The rune page comes from the names read off the
 * rune screen (the keystone, then four runes: three of one tree, one of another).
 */
public final class RealCalibrationModel {

    /** The compared measures: the simulation's measure(s) and the Dados view's line. */
    public static final Map<String, String> MEASURES = new LinkedHashMap<>();
    static {
        MEASURES.put("dano", "Dano causado");
        MEASURES.put("sofrido", "Total de dano sofrido");
        MEASURES.put("cura", "Total de cura e Escudo");
    }

    private RealCalibrationModel() {
    }

    /** Each value's share of the sum (0..1); all zero when the sum is not positive. */
    public static double[] shares(double[] values) {
        double sum = 0;
        for (double v : values) {
            sum += Math.max(0, v);
        }
        double[] out = new double[values.length];
        for (int i = 0; i < values.length && sum > 0; i++) {
            out[i] = Math.max(0, values[i]) / sum;
        }
        return out;
    }

    /**
     * The same number read on two screens (null = not read): a misreading loses digits (14.114 read as 14,1, or 11.700 as
     * 1), it never makes them up, so the larger one is the whole number.
     */
    static Double wholeReading(Object one, Object other) {
        Double a = one instanceof Number ? (Double) ((Number) one).doubleValue() : null;
        Double b = other instanceof Number ? (Double) ((Number) other).doubleValue() : null;
        return a == null ? b : b == null ? a : (Double) Math.max(a, b);
    }

    /** Ranks from 1, ties sharing their mean rank. */
    static double[] ranks(double[] v) {
        Integer[] idx = new Integer[v.length];
        for (int i = 0; i < v.length; i++) {
            idx[i] = i;
        }
        Arrays.sort(idx, (a, b) -> Double.compare(v[a], v[b]));
        double[] r = new double[v.length];
        int i = 0;
        while (i < v.length) {
            int j = i;
            while (j + 1 < v.length && v[idx[j + 1]] == v[idx[i]]) {
                j++;
            }
            double mean = (i + j) / 2.0 + 1;
            for (int k = i; k <= j; k++) {
                r[idx[k]] = mean;
            }
            i = j + 1;
        }
        return r;
    }

    /** Spearman's rank correlation (null under 3 pairs or with no spread). */
    public static Double spearman(double[] a, double[] b) {
        if (a.length != b.length || a.length < 3) {
            return null;
        }
        double[] ra = ranks(a);
        double[] rb = ranks(b);
        double ma = 0;
        double mb = 0;
        for (int i = 0; i < a.length; i++) {
            ma += ra[i];
            mb += rb[i];
        }
        ma /= a.length;
        mb /= a.length;
        double sab = 0;
        double saa = 0;
        double sbb = 0;
        for (int i = 0; i < a.length; i++) {
            sab += (ra[i] - ma) * (rb[i] - mb);
            saa += (ra[i] - ma) * (ra[i] - ma);
            sbb += (rb[i] - mb) * (rb[i] - mb);
        }
        return saa == 0 || sbb == 0 ? null : sab / Math.sqrt(saa * sbb);
    }

    /** One player's predicted and real share of a measure, with its class. */
    public static class Pair {
        public final String measure;
        public final String cls;
        public final double predicted;
        public final double real;

        public Pair(String measure, String cls, double predicted, double real) {
            this.measure = measure;
            this.cls = cls;
            this.predicted = predicted;
            this.real = real;
        }
    }

    /**
     * Per measure: the pairs, Spearman, the mean absolute error and the mean bias (predicted - real), in points of the
     * team's share, and the bias by class (classes with 3 players or more).
     */
    public static Map<String, Object> agreement(Collection<Pair> pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String m : MEASURES.keySet()) {
            List<Pair> ps = new ArrayList<>();
            for (Pair p : pairs) {
                if (p.measure.equals(m)) {
                    ps.add(p);
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("pares", ps.size());
            double[] a = new double[ps.size()];
            double[] b = new double[ps.size()];
            double err = 0;
            double bias = 0;
            Map<String, double[]> byClass = new LinkedHashMap<>();
            for (int i = 0; i < ps.size(); i++) {
                Pair p = ps.get(i);
                a[i] = p.predicted;
                b[i] = p.real;
                err += Math.abs(p.predicted - p.real);
                bias += p.predicted - p.real;
                double[] c = byClass.computeIfAbsent(p.cls == null ? "?" : p.cls, k -> new double[2]);
                c[0] += p.predicted - p.real;
                c[1]++;
            }
            Double rho = spearman(a, b);
            row.put("spearman", rho == null ? null : round(rho, 3));
            row.put("erro_medio", ps.isEmpty() ? null : round(100 * err / ps.size(), 1));
            row.put("vies", ps.isEmpty() ? null : round(100 * bias / ps.size(), 1));
            Map<String, Object> classes = new LinkedHashMap<>();
            byClass.entrySet().stream().filter(e -> e.getValue()[1] >= 3)
                    .sorted((x, y) -> Double.compare(Math.abs(y.getValue()[0] / y.getValue()[1]), Math.abs(x.getValue()[0] / x.getValue()[1])))
                    .forEach(e -> classes.put(e.getKey(), Map.of("vies", round(100 * e.getValue()[0] / e.getValue()[1], 1), "jogadores", (int) e.getValue()[1])));
            row.put("vies_por_classe", classes);
            out.put(m, row);
        }
        return out;
    }

    /**
     * The rune page from the names read (keystone first; null where the reader was unsure): the tree holding most of
     * the other runes is the primary one, each in its row; the rune of another tree is the secondary. Unknown names
     * are left out.
     */
    public static BuildData.RunePage runePage(List<String> names, List<RuneCatalog.Rune> keystones, List<RuneCatalog.Rune> runes) {
        BuildData.RunePage p = new BuildData.RunePage();
        if (names == null || names.isEmpty()) {
            return p;
        }
        for (RuneCatalog.Rune k : keystones) {
            if (k.name.equals(names.get(0))) {
                p.keystone = k.name;
            }
        }
        Map<String, RuneCatalog.Rune> byName = new LinkedHashMap<>();
        for (RuneCatalog.Rune r : runes) {
            byName.put(r.name, r);
        }
        List<RuneCatalog.Rune> held = new ArrayList<>();
        for (String n : names.subList(1, names.size())) {
            if (n != null && byName.containsKey(n)) {
                held.add(byName.get(n));
            }
        }
        Map<String, Integer> perTree = new LinkedHashMap<>();
        for (RuneCatalog.Rune r : held) {
            perTree.merge(r.tree, 1, Integer::sum);
        }
        String primary = perTree.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        p.primary = primary;
        p.primaryRunes = new ArrayList<>(Arrays.asList(null, null, null));
        for (RuneCatalog.Rune r : held) {
            if (r.tree != null && r.tree.equals(primary) && r.row >= 1 && r.row <= 3 && p.primaryRunes.get(r.row - 1) == null) {
                p.primaryRunes.set(r.row - 1, r.name);
            } else if (p.secondaryRune == null) {
                p.secondaryRune = r.name;
                p.secondary = r.tree;
            }
        }
        return p;
    }

    static double round(double v, int places) {
        double f = Math.pow(10, places);
        return Math.round(v * f) / f;
    }
}
