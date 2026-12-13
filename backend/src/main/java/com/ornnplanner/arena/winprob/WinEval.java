package com.ornnplanner.arena.winprob;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Rodada 27, part 1: how good a win probability is: accuracy (overall and by the state's minute), the expected
 * calibration error over 20 equal bins, the reliability diagram (predicted against observed per bin), Brier and log
 * loss; for the few real matches, bins joined until each holds enough matches, and intervals by bootstrap over matches.
 * Pure.
 */
public final class WinEval {

    private WinEval() {
    }

    /** One prediction: the probability, what happened (1 = that side won), the minute and the match it came from. */
    public static final class Case {
        public final double p;
        public final double y;
        public final double minute;
        public final long match;

        public Case(double p, double y, double minute, long match) {
            this.p = p;
            this.y = y;
            this.minute = minute;
            this.match = match;
        }
    }

    /** A bin of the reliability diagram. */
    public static final class Bin {
        public double from;
        public double to;
        public int states;
        public int matches;
        public double predicted;
        public double observed;
    }

    /** A minute window's accuracy. */
    public static final class Window {
        public String minutes;
        public int states;
        public double accuracy;
        public double ece;
    }

    public static final class Report {
        public int states;
        public int matches;
        public double accuracy;
        public double ece;
        public double brier;
        public double logLoss;
        public List<Window> byMinute = new ArrayList<>();
        public List<Bin> reliability = new ArrayList<>();
        /** Bootstrap over matches (95%): accuracy and ECE; null when not asked. */
        public double[] accuracyInterval;
        public double[] eceInterval;
    }

    public static double accuracy(List<Case> cs) {
        if (cs.isEmpty()) {
            return Double.NaN;
        }
        int ok = 0;
        for (Case c : cs) {
            if ((c.p >= 0.5) == (c.y >= 0.5)) {
                ok++;
            }
        }
        return (double) ok / cs.size();
    }

    /** Expected calibration error over {@code bins} equal-width bins of the predicted probability. */
    public static double ece(List<Case> cs, int bins) {
        if (cs.isEmpty()) {
            return Double.NaN;
        }
        double[] sp = new double[bins];
        double[] sy = new double[bins];
        int[] n = new int[bins];
        for (Case c : cs) {
            int b = Math.min(bins - 1, (int) (c.p * bins));
            sp[b] += c.p;
            sy[b] += c.y;
            n[b]++;
        }
        double e = 0;
        for (int b = 0; b < bins; b++) {
            if (n[b] > 0) {
                e += Math.abs(sp[b] - sy[b]) / cs.size();
            }
        }
        return e;
    }

    /**
     * The reliability diagram over {@code bins} equal bins; adjacent bins are joined until each holds at least
     * {@code minMatches} different matches (1: never joined), the last one joined backwards.
     */
    public static List<Bin> reliability(List<Case> cs, int bins, int minMatches) {
        List<List<Case>> raw = new ArrayList<>();
        for (int b = 0; b < bins; b++) {
            raw.add(new ArrayList<>());
        }
        for (Case c : cs) {
            raw.get(Math.min(bins - 1, (int) (c.p * bins))).add(c);
        }
        List<double[]> ranges = new ArrayList<>();
        List<List<Case>> joined = new ArrayList<>();
        List<Case> cur = new ArrayList<>();
        double from = 0;
        for (int b = 0; b < bins; b++) {
            cur.addAll(raw.get(b));
            if (matchesOf(cur) >= minMatches) {
                joined.add(cur);
                ranges.add(new double[] {from, (b + 1.0) / bins});
                cur = new ArrayList<>();
                from = (b + 1.0) / bins;
            }
        }
        if (!cur.isEmpty()) {
            if (joined.isEmpty()) {
                joined.add(cur);
                ranges.add(new double[] {from, 1});
            } else {
                joined.get(joined.size() - 1).addAll(cur);
                ranges.get(ranges.size() - 1)[1] = 1;
            }
        }
        List<Bin> out = new ArrayList<>();
        for (int k = 0; k < joined.size(); k++) {
            List<Case> in = joined.get(k);
            if (in.isEmpty()) {
                continue;
            }
            Bin bin = new Bin();
            bin.from = ranges.get(k)[0];
            bin.to = ranges.get(k)[1];
            bin.states = in.size();
            bin.matches = matchesOf(in);
            for (Case c : in) {
                bin.predicted += c.p / in.size();
                bin.observed += c.y / in.size();
            }
            out.add(bin);
        }
        return out;
    }

    static int matchesOf(List<Case> cs) {
        Set<Long> s = new LinkedHashSet<>();
        cs.forEach(c -> s.add(c.match));
        return s.size();
    }

    /** The whole report: 20 bins for the ECE; {@code minMatches} for the diagram; {@code boot} bootstrap draws (0: none). */
    public static Report report(List<Case> cs, double[] windows, int minMatches, int boot, long seed) {
        Report r = new Report();
        r.states = cs.size();
        r.matches = matchesOf(cs);
        r.accuracy = accuracy(cs);
        r.ece = ece(cs, 20);
        for (Case c : cs) {
            r.brier += (c.p - c.y) * (c.p - c.y) / cs.size();
            double p = Math.min(1 - 1e-9, Math.max(1e-9, c.p));
            r.logLoss -= (c.y * Math.log(p) + (1 - c.y) * Math.log(1 - p)) / cs.size();
        }
        for (int k = 0; k + 1 < windows.length; k++) {
            List<Case> in = new ArrayList<>();
            for (Case c : cs) {
                if (c.minute >= windows[k] && c.minute < windows[k + 1]) {
                    in.add(c);
                }
            }
            if (in.isEmpty()) {
                continue;
            }
            Window w = new Window();
            w.minutes = fmt(windows[k]) + "–" + (Double.isInfinite(windows[k + 1]) ? "" : fmt(windows[k + 1]));
            w.states = in.size();
            w.accuracy = accuracy(in);
            w.ece = ece(in, 20);
            r.byMinute.add(w);
        }
        r.reliability = reliability(cs, 20, minMatches);
        if (boot > 0 && r.matches > 1) {
            double[][] iv = bootstrap(cs, boot, seed);
            r.accuracyInterval = iv[0];
            r.eceInterval = iv[1];
        }
        return r;
    }

    private static String fmt(double m) {
        return m == Math.rint(m) ? String.valueOf((int) m) : String.valueOf(m);
    }

    /** 95% intervals of accuracy and ECE, matches drawn with replacement. */
    static double[][] bootstrap(List<Case> cs, int draws, long seed) {
        Map<Long, List<Case>> by = byMatch(cs);
        List<Long> ids = new ArrayList<>(by.keySet());
        Random rnd = new Random(seed);
        double[] acc = new double[draws];
        double[] ece = new double[draws];
        for (int d = 0; d < draws; d++) {
            List<Case> s = new ArrayList<>();
            for (int k = 0; k < ids.size(); k++) {
                s.addAll(by.get(ids.get(rnd.nextInt(ids.size()))));
            }
            acc[d] = accuracy(s);
            ece[d] = ece(s, 20);
        }
        return new double[][] {interval(acc), interval(ece)};
    }

    public static double[] interval(double[] v) {
        double[] s = v.clone();
        java.util.Arrays.sort(s);
        int lo = (int) Math.floor(0.025 * (s.length - 1));
        int hi = (int) Math.ceil(0.975 * (s.length - 1));
        return new double[] {s[lo], s[hi]};
    }

    public static Map<Long, List<Case>> byMatch(List<Case> cs) {
        Map<Long, List<Case>> by = new LinkedHashMap<>();
        cs.forEach(c -> by.computeIfAbsent(c.match, k -> new ArrayList<>()).add(c));
        return by;
    }

    /** A labeled state of a match: its features and whether that side won. */
    public static final class Row {
        public final long match;
        public final double minute;
        public final double[] x;
        public final double y;

        public Row(long match, double minute, double[] x, double y) {
            this.match = match;
            this.minute = minute;
            this.x = x;
            this.y = y;
        }
    }

    /** Leave one whole match out (never a minute of it): each match predicted by a logistic fitted on the others. */
    public static List<Case> leaveOneMatchOut(List<String> names, List<Row> rows, double lambda) {
        Map<Long, List<Row>> by = new LinkedHashMap<>();
        rows.forEach(r -> by.computeIfAbsent(r.match, k -> new ArrayList<>()).add(r));
        List<Case> out = new ArrayList<>();
        for (Long id : by.keySet()) {
            List<double[]> xs = new ArrayList<>();
            List<Double> ys = new ArrayList<>();
            for (Row r : rows) {
                if (r.match != id) {
                    xs.add(r.x);
                    ys.add(r.y);
                }
            }
            WinModel m = WinModel.logistic(names, xs, ys, lambda);
            for (Row r : by.get(id)) {
                out.add(new Case(m.predict(r.x), r.y, r.minute, r.match));
            }
        }
        return out;
    }

    /** 95% intervals of each logistic weight, the matches drawn with replacement. */
    public static double[][] weightIntervals(List<String> names, List<Row> rows, double lambda, int draws, long seed) {
        Map<Long, List<Row>> by = new LinkedHashMap<>();
        rows.forEach(r -> by.computeIfAbsent(r.match, k -> new ArrayList<>()).add(r));
        List<Long> ids = new ArrayList<>(by.keySet());
        Random rnd = new Random(seed);
        double[][] w = new double[names.size() + 1][draws];
        for (int d = 0; d < draws; d++) {
            List<double[]> xs = new ArrayList<>();
            List<Double> ys = new ArrayList<>();
            for (int k = 0; k < ids.size(); k++) {
                for (Row r : by.get(ids.get(rnd.nextInt(ids.size())))) {
                    xs.add(r.x);
                    ys.add(r.y);
                }
            }
            double[] fit = WinModel.logistic(names, xs, ys, lambda).weights;
            for (int i = 0; i < fit.length; i++) {
                w[i][d] = fit[i];
            }
        }
        double[][] out = new double[w.length][];
        for (int i = 0; i < w.length; i++) {
            out[i] = interval(w[i]);
        }
        return out;
    }

    /**
     * Platt scaling, a logistic on the logit of the probability, judged on matches it did not see: each match's cases
     * rescaled by a fit on the others. Returns the rescaled cases.
     */
    public static List<Case> plattLeaveOneMatchOut(List<Case> cs) {
        Map<Long, List<Case>> by = byMatch(cs);
        List<Case> out = new ArrayList<>();
        for (Long id : by.keySet()) {
            List<double[]> xs = new ArrayList<>();
            List<Double> ys = new ArrayList<>();
            for (Case c : cs) {
                if (c.match != id) {
                    xs.add(new double[] {logit(c.p)});
                    ys.add(c.y);
                }
            }
            double[] w = plattFit(xs, ys);
            for (Case c : by.get(id)) {
                out.add(new Case(WinModel.sigmoid(w[0] + w[1] * logit(c.p)), c.y, c.minute, c.match));
            }
        }
        return out;
    }

    /** A plain (not symmetric) two-weight logistic for Platt: intercept and slope. */
    static double[] plattFit(List<double[]> xs, List<Double> ys) {
        double a = 0;
        double b = 1;
        for (int iter = 0; iter < 50; iter++) {
            double g0 = 0;
            double g1 = 0;
            double h00 = 1e-6;
            double h01 = 0;
            double h11 = 1e-6;
            for (int n = 0; n < xs.size(); n++) {
                double x = xs.get(n)[0];
                double mu = WinModel.sigmoid(a + b * x);
                double r = mu - ys.get(n);
                double v = Math.max(1e-9, mu * (1 - mu));
                g0 += r;
                g1 += r * x;
                h00 += v;
                h01 += v * x;
                h11 += v * x * x;
            }
            double det = h00 * h11 - h01 * h01;
            if (Math.abs(det) < 1e-12) {
                break;
            }
            double da = (h11 * g0 - h01 * g1) / det;
            double db = (h00 * g1 - h01 * g0) / det;
            a -= da;
            b -= db;
            if (Math.abs(da) + Math.abs(db) < 1e-9) {
                break;
            }
        }
        return new double[] {a, b};
    }

    public static double logit(double p) {
        double q = Math.min(1 - 1e-6, Math.max(1e-6, p));
        return Math.log(q / (1 - q));
    }
}
