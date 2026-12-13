package com.ornnplanner.arena.winprob;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Rodada 27, part 1: the win probability w(x) of the blue side, either an L2-regularized logistic regression (fitted by
 * Newton steps) or a small gradient boosting of depth-2 trees on the logistic loss. Both are fitted on the states and
 * their flipped copies (the red side's view, the result flipped too) and read symmetrically: {@code w(x) = (p(x) + 1 -
 * p(flip x)) / 2}, so the two sides' probabilities always add up to 1. Pure, deterministic, a plain DTO for JSON.
 */
public final class WinModel {

    public static final String LOGISTIC = "logistica";
    public static final String BOOSTING = "boosting";

    /** logistica | boosting. */
    public String kind;
    public List<String> features = new ArrayList<>();
    /** Logistic: intercept first, then one weight per feature. */
    public double[] weights;
    /** Boosting: the trees, each a root split and two leaf pairs. */
    public List<Tree> trees = new ArrayList<>();
    public double rate;
    /** States (with their flipped copies) it was fitted on. */
    public int fittedOn;

    /** A depth-2 tree: root feature/threshold, then a split on each side, four leaf values. */
    public static final class Tree {
        public int f;
        public double at;
        public int fl;
        public double atl;
        public int fr;
        public double atr;
        /** Leaves: left-left, left-right, right-left, right-right. */
        public double[] leaf = new double[4];

        double score(double[] x) {
            if (x[f] <= at) {
                return x[fl] <= atl ? leaf[0] : leaf[1];
            }
            return x[fr] <= atr ? leaf[2] : leaf[3];
        }
    }

    /** The blue side's probability of winning, read symmetrically. */
    public double predict(double[] x) {
        return (raw(x) + 1 - raw(WinFeatures.flip(x))) / 2;
    }

    /** The model's own probability, before the symmetric reading. */
    double raw(double[] x) {
        return sigmoid(score(x));
    }

    double score(double[] x) {
        if (LOGISTIC.equals(kind)) {
            double z = weights[0];
            for (int i = 0; i < x.length; i++) {
                z += weights[i + 1] * x[i];
            }
            return z;
        }
        double z = 0;
        for (Tree t : trees) {
            z += rate * t.score(x);
        }
        return z;
    }

    public static double sigmoid(double z) {
        if (z >= 0) {
            return 1 / (1 + Math.exp(-z));
        }
        double e = Math.exp(z);
        return e / (1 + e);
    }

    /** The states and their flipped copies, with the result flipped. */
    static void augment(List<double[]> xs, List<Double> ys, List<double[]> ax, List<Double> ay) {
        for (int i = 0; i < xs.size(); i++) {
            ax.add(xs.get(i));
            ay.add(ys.get(i));
            ax.add(WinFeatures.flip(xs.get(i)));
            ay.add(1 - ys.get(i));
        }
    }

    /** L2-regularized logistic regression (the intercept is not penalized), by Newton steps. */
    public static WinModel logistic(List<String> names, List<double[]> xs0, List<Double> ys0, double lambda) {
        List<double[]> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        augment(xs0, ys0, xs, ys);
        int p = names.size() + 1;
        double[] w = new double[p];
        for (int iter = 0; iter < 50; iter++) {
            double[][] h = new double[p][p];
            double[] g = new double[p];
            for (int n = 0; n < xs.size(); n++) {
                double[] x = xs.get(n);
                double z = w[0];
                for (int i = 0; i < x.length; i++) {
                    z += w[i + 1] * x[i];
                }
                double mu = sigmoid(z);
                double r = mu - ys.get(n);
                double v = Math.max(1e-9, mu * (1 - mu));
                for (int i = 0; i < p; i++) {
                    double xi = i == 0 ? 1 : x[i - 1];
                    g[i] += r * xi;
                    for (int j = 0; j <= i; j++) {
                        double xj = j == 0 ? 1 : x[j - 1];
                        h[i][j] += v * xi * xj;
                    }
                }
            }
            for (int i = 0; i < p; i++) {
                for (int j = 0; j < i; j++) {
                    h[j][i] = h[i][j];
                }
                if (i > 0) {
                    g[i] += lambda * w[i];
                    h[i][i] += lambda;
                }
                h[i][i] += 1e-9;
            }
            double[] step = solve(h, g);
            double change = 0;
            for (int i = 0; i < p; i++) {
                w[i] -= step[i];
                change = Math.max(change, Math.abs(step[i]));
            }
            if (change < 1e-8) {
                break;
            }
        }
        WinModel m = new WinModel();
        m.kind = LOGISTIC;
        m.features = new ArrayList<>(names);
        m.weights = w;
        m.fittedOn = xs.size();
        return m;
    }

    /** Gaussian elimination with partial pivoting (a small symmetric system). */
    static double[] solve(double[][] a0, double[] b0) {
        int n = b0.length;
        double[][] a = new double[n][];
        for (int i = 0; i < n; i++) {
            a[i] = a0[i].clone();
        }
        double[] b = b0.clone();
        for (int c = 0; c < n; c++) {
            int piv = c;
            for (int r = c + 1; r < n; r++) {
                if (Math.abs(a[r][c]) > Math.abs(a[piv][c])) {
                    piv = r;
                }
            }
            double[] tr = a[c];
            a[c] = a[piv];
            a[piv] = tr;
            double tb = b[c];
            b[c] = b[piv];
            b[piv] = tb;
            if (Math.abs(a[c][c]) < 1e-15) {
                continue;
            }
            for (int r = c + 1; r < n; r++) {
                double k = a[r][c] / a[c][c];
                for (int j = c; j < n; j++) {
                    a[r][j] -= k * a[c][j];
                }
                b[r] -= k * b[c];
            }
        }
        double[] x = new double[n];
        for (int r = n - 1; r >= 0; r--) {
            double s = b[r];
            for (int j = r + 1; j < n; j++) {
                s -= a[r][j] * x[j];
            }
            x[r] = Math.abs(a[r][r]) < 1e-15 ? 0 : s / a[r][r];
        }
        return x;
    }

    /**
     * A small gradient boosting on the logistic loss: {@code rounds} depth-2 trees, each split chosen among at most
     * {@code bins} quantile thresholds per feature by the second-order gain, leaves by a Newton step with L2
     * {@code lambda}, shrunk by {@code rate}.
     */
    public static WinModel boosting(List<String> names, List<double[]> xs0, List<Double> ys0, int rounds, double rate,
                                    int bins, double lambda, double minHessian) {
        List<double[]> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        augment(xs0, ys0, xs, ys);
        int n = xs.size();
        int p = names.size();
        double[][] cuts = new double[p][];
        for (int f = 0; f < p; f++) {
            double[] v = new double[n];
            for (int i = 0; i < n; i++) {
                v[i] = xs.get(i)[f];
            }
            Arrays.sort(v);
            double[] c = new double[bins];
            int k = 0;
            for (int b = 1; b <= bins; b++) {
                double q = v[Math.min(n - 1, (int) ((long) b * n / (bins + 1)))];
                if (k == 0 || q > c[k - 1]) {
                    c[k++] = q;
                }
            }
            cuts[f] = Arrays.copyOf(c, k);
        }
        WinModel m = new WinModel();
        m.kind = BOOSTING;
        m.features = new ArrayList<>(names);
        m.rate = rate;
        m.fittedOn = n;
        double[] z = new double[n];
        double[] g = new double[n];
        double[] h = new double[n];
        for (int r = 0; r < rounds; r++) {
            for (int i = 0; i < n; i++) {
                double mu = sigmoid(z[i]);
                g[i] = mu - ys.get(i);
                h[i] = Math.max(1e-9, mu * (1 - mu));
            }
            int[] all = new int[n];
            for (int i = 0; i < n; i++) {
                all[i] = i;
            }
            double[] root = best(xs, all, g, h, cuts, lambda, minHessian);
            if (root == null) {
                break;
            }
            Tree t = new Tree();
            t.f = (int) root[0];
            t.at = root[1];
            int[][] sides = split(xs, all, t.f, t.at);
            double[] l = best(xs, sides[0], g, h, cuts, lambda, minHessian);
            double[] rr = best(xs, sides[1], g, h, cuts, lambda, minHessian);
            t.fl = l == null ? t.f : (int) l[0];
            t.atl = l == null ? Double.MAX_VALUE : l[1];
            t.fr = rr == null ? t.f : (int) rr[0];
            t.atr = rr == null ? Double.MAX_VALUE : rr[1];
            int[][] ls = split(xs, sides[0], t.fl, t.atl);
            int[][] rs = split(xs, sides[1], t.fr, t.atr);
            int[][] leaves = {ls[0], ls[1], rs[0], rs[1]};
            for (int k = 0; k < 4; k++) {
                double sg = 0;
                double sh = 0;
                for (int i : leaves[k]) {
                    sg += g[i];
                    sh += h[i];
                }
                t.leaf[k] = -sg / (sh + lambda);
                for (int i : leaves[k]) {
                    z[i] += rate * t.leaf[k];
                }
            }
            m.trees.add(t);
        }
        return m;
    }

    private static int[][] split(List<double[]> xs, int[] idx, int f, double at) {
        int nl = 0;
        for (int i : idx) {
            if (xs.get(i)[f] <= at) {
                nl++;
            }
        }
        int[] l = new int[nl];
        int[] r = new int[idx.length - nl];
        int a = 0;
        int b = 0;
        for (int i : idx) {
            if (xs.get(i)[f] <= at) {
                l[a++] = i;
            } else {
                r[b++] = i;
            }
        }
        return new int[][] {l, r};
    }

    /** The best split of these rows: {feature, threshold, gain}, or null when none gains. */
    private static double[] best(List<double[]> xs, int[] idx, double[] g, double[] h, double[][] cuts, double lambda, double minHessian) {
        double tg = 0;
        double th = 0;
        for (int i : idx) {
            tg += g[i];
            th += h[i];
        }
        double parent = tg * tg / (th + lambda);
        double[] out = null;
        double bestGain = 1e-9;
        for (int f = 0; f < cuts.length; f++) {
            int k = cuts[f].length;
            if (k == 0) {
                continue;
            }
            double[] bg = new double[k + 1];
            double[] bh = new double[k + 1];
            for (int i : idx) {
                double v = xs.get(i)[f];
                int b = Arrays.binarySearch(cuts[f], v);
                b = b >= 0 ? b : -b - 1;   // the first cut >= v: rows with v <= cuts[b] go left at cut b
                bg[b] += g[i];
                bh[b] += h[i];
            }
            double lg = 0;
            double lh = 0;
            for (int c = 0; c < k; c++) {
                lg += bg[c];
                lh += bh[c];
                double rg = tg - lg;
                double rh = th - lh;
                if (lh < minHessian || rh < minHessian) {
                    continue;
                }
                double gain = lg * lg / (lh + lambda) + rg * rg / (rh + lambda) - parent;
                if (gain > bestGain) {
                    bestGain = gain;
                    out = new double[] {f, cuts[f][c], gain};
                }
            }
        }
        return out;
    }
}
