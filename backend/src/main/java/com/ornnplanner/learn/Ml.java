package com.ornnplanner.learn;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Rodada 21.b: the small learning toolbox, pure Java without dependencies: standardization, ridge regression (closed
 * form) with k-fold cross-validation to pick the penalty, k-means (deterministic k-means++ by a fixed seed) with the
 * silhouette, and Pearson correlation. Every result is deterministic for the same input.
 */
public final class Ml {

    private Ml() {
    }

    /** Mean and standard deviation of each column (a column with no spread gets 1, so it scales to 0). */
    public static double[][] scale(double[][] x) {
        int d = x.length == 0 ? 0 : x[0].length;
        double[] mean = new double[d];
        double[] sd = new double[d];
        for (double[] r : x) {
            for (int j = 0; j < d; j++) {
                mean[j] += r[j] / x.length;
            }
        }
        for (double[] r : x) {
            for (int j = 0; j < d; j++) {
                sd[j] += (r[j] - mean[j]) * (r[j] - mean[j]) / Math.max(1, x.length - 1);
            }
        }
        for (int j = 0; j < d; j++) {
            sd[j] = sd[j] > 1e-12 ? Math.sqrt(sd[j]) : 1;
        }
        return new double[][] {mean, sd};
    }

    public static double[][] standardize(double[][] x, double[][] scale) {
        double[][] out = new double[x.length][];
        for (int i = 0; i < x.length; i++) {
            out[i] = new double[x[i].length];
            for (int j = 0; j < x[i].length; j++) {
                out[i][j] = (x[i][j] - scale[0][j]) / scale[1][j];
            }
        }
        return out;
    }

    /** A linear model on standardized inputs: y = intercept + Σ w·z. */
    public static class Linear {
        public double intercept;
        public double[] weights;
        public double lambda;
        /** Mean and standard deviation of the inputs. */
        public double[][] scale;
        /** Cross-validated root mean squared error, and that of predicting the mean. */
        public double cvError;
        public double baselineError;

        public double predict(double[] x) {
            double v = intercept;
            for (int j = 0; j < weights.length; j++) {
                v += weights[j] * (x[j] - scale[0][j]) / scale[1][j];
            }
            return v;
        }
    }

    /** Ridge regression (weighted) on standardized inputs, for one penalty. */
    public static Linear ridge(double[][] x, double[] y, double[] w, double lambda) {
        double[][] sc = scale(x);
        double[][] z = standardize(x, sc);
        int d = sc[0].length;
        double sw = 0;
        double ym = 0;
        for (int i = 0; i < y.length; i++) {
            sw += w[i];
            ym += w[i] * y[i];
        }
        ym /= Math.max(1e-12, sw);
        double[][] a = new double[d][d + 1];
        for (int i = 0; i < y.length; i++) {
            for (int j = 0; j < d; j++) {
                for (int k = 0; k < d; k++) {
                    a[j][k] += w[i] * z[i][j] * z[i][k];
                }
                a[j][d] += w[i] * z[i][j] * (y[i] - ym);
            }
        }
        for (int j = 0; j < d; j++) {
            a[j][j] += lambda * Math.max(1e-9, sw);
        }
        Linear m = new Linear();
        m.weights = solve(a, d);
        m.intercept = ym;
        m.lambda = lambda;
        m.scale = sc;
        return m;
    }

    /** Ridge with the penalty picked by k-fold cross-validation (folds by index, deterministic). */
    public static Linear ridgeCv(double[][] x, double[] y, double[] w, int folds) {
        double[] lambdas = {0.001, 0.01, 0.1, 1, 10};
        Linear best = null;
        for (double l : lambdas) {
            double err = cv(x, y, w, folds, (tx, ty, tw) -> ridge(tx, ty, tw, l)::predict);
            if (best == null || err < best.cvError - 1e-12) {
                best = ridge(x, y, w, l);
                best.cvError = err;
            }
        }
        best.baselineError = cv(x, y, w, folds, (tx, ty, tw) -> {
            double m = 0;
            double s = 0;
            for (int i = 0; i < ty.length; i++) {
                m += tw[i] * ty[i];
                s += tw[i];
            }
            double mean = m / Math.max(1e-12, s);
            return v -> mean;
        });
        return best;
    }

    /** A model fitted on a part of the data. */
    public interface Fit {
        java.util.function.ToDoubleFunction<double[]> fit(double[][] x, double[] y, double[] w);
    }

    /** Weighted root mean squared error of a fitter in k-fold cross-validation (row i goes to fold i mod k). */
    public static double cv(double[][] x, double[] y, double[] w, int folds, Fit fit) {
        int k = Math.max(2, Math.min(folds, y.length));
        double se = 0;
        double sw = 0;
        for (int f = 0; f < k; f++) {
            List<Integer> train = new ArrayList<>();
            List<Integer> test = new ArrayList<>();
            for (int i = 0; i < y.length; i++) {
                (i % k == f ? test : train).add(i);
            }
            if (train.isEmpty() || test.isEmpty()) {
                continue;
            }
            java.util.function.ToDoubleFunction<double[]> m = fit.fit(rows(x, train), pick(y, train), pick(w, train));
            for (int i : test) {
                double e = m.applyAsDouble(x[i]) - y[i];
                se += w[i] * e * e;
                sw += w[i];
            }
        }
        return Math.sqrt(se / Math.max(1e-12, sw));
    }

    /** Weighted RMSE of a fixed predictor (a seed's weights) on all the data. */
    public static double error(double[][] x, double[] y, double[] w, java.util.function.ToDoubleFunction<double[]> f) {
        double se = 0;
        double sw = 0;
        for (int i = 0; i < y.length; i++) {
            double e = f.applyAsDouble(x[i]) - y[i];
            se += w[i] * e * e;
            sw += w[i];
        }
        return Math.sqrt(se / Math.max(1e-12, sw));
    }

    private static double[] solve(double[][] a, int d) {
        for (int c = 0; c < d; c++) {
            int p = c;
            for (int r = c + 1; r < d; r++) {
                if (Math.abs(a[r][c]) > Math.abs(a[p][c])) {
                    p = r;
                }
            }
            double[] t = a[c];
            a[c] = a[p];
            a[p] = t;
            if (Math.abs(a[c][c]) < 1e-12) {
                continue;
            }
            for (int r = 0; r < d; r++) {
                if (r != c) {
                    double f = a[r][c] / a[c][c];
                    for (int k = c; k <= d; k++) {
                        a[r][k] -= f * a[c][k];
                    }
                }
            }
        }
        double[] out = new double[d];
        for (int j = 0; j < d; j++) {
            out[j] = Math.abs(a[j][j]) < 1e-12 ? 0 : a[j][d] / a[j][j];
        }
        return out;
    }

    static double[][] rows(double[][] x, List<Integer> idx) {
        double[][] out = new double[idx.size()][];
        for (int i = 0; i < idx.size(); i++) {
            out[i] = x[idx.get(i)];
        }
        return out;
    }

    static double[] pick(double[] y, List<Integer> idx) {
        double[] out = new double[idx.size()];
        for (int i = 0; i < idx.size(); i++) {
            out[i] = y[idx.get(i)];
        }
        return out;
    }

    // ------------------------------------------------------------------ k-means

    public static class Clusters {
        public double[][] centers;
        public int[] of;
        public double silhouette;
    }

    /** k-means on (already standardized) points, k-means++ start from a fixed seed, at most 100 rounds. */
    public static Clusters kmeans(double[][] p, int k, long seed) {
        java.util.Random rnd = new java.util.Random(seed);
        int n = p.length;
        int d = p[0].length;
        double[][] c = new double[k][];
        c[0] = p[rnd.nextInt(n)].clone();
        double[] best = new double[n];
        for (int j = 1; j < k; j++) {
            double total = 0;
            for (int i = 0; i < n; i++) {
                best[i] = Double.MAX_VALUE;
                for (int q = 0; q < j; q++) {
                    best[i] = Math.min(best[i], dist2(p[i], c[q]));
                }
                total += best[i];
            }
            double r = rnd.nextDouble() * total;
            int at = n - 1;
            for (int i = 0; i < n; i++) {
                r -= best[i];
                if (r <= 0) {
                    at = i;
                    break;
                }
            }
            c[j] = p[at].clone();
        }
        int[] of = new int[n];
        for (int round = 0; round < 100; round++) {
            boolean moved = false;
            for (int i = 0; i < n; i++) {
                int b = 0;
                for (int q = 1; q < k; q++) {
                    if (dist2(p[i], c[q]) < dist2(p[i], c[b])) {
                        b = q;
                    }
                }
                moved |= of[i] != b || round == 0;
                of[i] = b;
            }
            double[][] sum = new double[k][d];
            int[] cnt = new int[k];
            for (int i = 0; i < n; i++) {
                cnt[of[i]]++;
                for (int j = 0; j < d; j++) {
                    sum[of[i]][j] += p[i][j];
                }
            }
            for (int q = 0; q < k; q++) {
                if (cnt[q] > 0) {
                    for (int j = 0; j < d; j++) {
                        c[q][j] = sum[q][j] / cnt[q];
                    }
                }
            }
            if (!moved) {
                break;
            }
        }
        Clusters out = new Clusters();
        out.centers = c;
        out.of = of;
        out.silhouette = silhouette(p, of, k);
        return out;
    }

    /** Mean silhouette of a partition (on at most 600 points, the first ones: deterministic and quick). */
    public static double silhouette(double[][] p, int[] of, int k) {
        int n = Math.min(p.length, 600);
        double sum = 0;
        for (int i = 0; i < n; i++) {
            double[] mean = new double[k];
            int[] cnt = new int[k];
            for (int j = 0; j < n; j++) {
                if (j != i) {
                    mean[of[j]] += Math.sqrt(dist2(p[i], p[j]));
                    cnt[of[j]]++;
                }
            }
            double a = cnt[of[i]] == 0 ? 0 : mean[of[i]] / cnt[of[i]];
            double b = Double.MAX_VALUE;
            for (int q = 0; q < k; q++) {
                if (q != of[i] && cnt[q] > 0) {
                    b = Math.min(b, mean[q] / cnt[q]);
                }
            }
            if (b == Double.MAX_VALUE) {
                continue;
            }
            sum += (b - a) / Math.max(a, b);
        }
        return n == 0 ? 0 : sum / n;
    }

    public static int nearest(double[][] centers, double[] z) {
        int b = 0;
        for (int q = 1; q < centers.length; q++) {
            if (dist2(z, centers[q]) < dist2(z, centers[b])) {
                b = q;
            }
        }
        return b;
    }

    static double dist2(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += (a[i] - b[i]) * (a[i] - b[i]);
        }
        return s;
    }

    /** Pearson correlation (NaN with fewer than 3 pairs or no spread). */
    public static double pearson(double[] a, double[] b) {
        int n = Math.min(a.length, b.length);
        if (n < 3) {
            return Double.NaN;
        }
        double ma = Arrays.stream(a, 0, n).average().orElse(0);
        double mb = Arrays.stream(b, 0, n).average().orElse(0);
        double sab = 0;
        double saa = 0;
        double sbb = 0;
        for (int i = 0; i < n; i++) {
            sab += (a[i] - ma) * (b[i] - mb);
            saa += (a[i] - ma) * (a[i] - ma);
            sbb += (b[i] - mb) * (b[i] - mb);
        }
        return saa <= 0 || sbb <= 0 ? Double.NaN : sab / Math.sqrt(saa * sbb);
    }
}
