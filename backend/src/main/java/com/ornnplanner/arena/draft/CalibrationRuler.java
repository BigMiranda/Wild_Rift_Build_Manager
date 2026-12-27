package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Rodada 25, part 0 (pure): the ruler a calibration is read against. How much is a Spearman of 0.41 worth? Baselines
 * that need no simulator, each fitted leaving the match out:
 * <ul>
 *   <li>{@code classe}: the mean real share of the player's class in the other matches, normalized in the team;</li>
 *   <li>{@code ouro} and {@code exp}: the player's share of its team's gold and experience;</li>
 *   <li>{@code regressao}: a small linear regression of the real share on the three.</li>
 * </ul>
 * And {@code combinada}: the same regression with the simulated share beside the three. It is no baseline (it needs the
 * simulator); {@code soma_ic} is the interval of what it gains over {@code regressao}: whether the simulator knows
 * something that class, gold and experience do not.
 * The noise: the simulator against itself (two sets of seeds), the ceiling it can reach. The interval: a bootstrap of
 * the matches. Spearman is counted pooled (every player of every match, as Rodada 24 did) and inside each team (the
 * mean over the teams of the five players' Spearman: the order "Cada item de fora" reads).
 */
public final class CalibrationRuler {

    public static final List<String> BASELINES = List.of("classe", "ouro", "exp", "regressao");
    /** The regression with the simulator's share as a fourth column. */
    static final String COMBINED = "combinada";

    private CalibrationRuler() {
    }

    /** One team of one match: the five players' classes, gold, experience and, per measure, the shares. */
    public static class Team {
        public long match;
        public String[] cls;
        /** Raw gold and experience (null = not read). */
        public Double[] gold;
        public Double[] xp;
        /** Players the fight had (a player it left out is no pair). */
        public boolean[] present;
        /** measure -> real share (null = a player's value missing: no pair for that measure in this team). */
        public Map<String, double[]> real = new LinkedHashMap<>();
        /** measure -> simulated share. */
        public Map<String, double[]> sim = new LinkedHashMap<>();
        /** measure -> simulated share with the second set of seeds (the noise; null when not fought). */
        public Map<String, double[]> simB = new LinkedHashMap<>();
    }

    /** Per measure: the simulated, the baselines, the noise and the intervals (see the class). */
    public static Map<String, Object> ruler(List<Team> teams, List<String> measures, int bootstrap, long seed) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String m : measures) {
            out.put(m, measure(teams, m, bootstrap, seed));
        }
        return out;
    }

    static Map<String, Object> measure(List<Team> all, String m, int bootstrap, long seed) {
        List<Team> teams = new ArrayList<>();
        for (Team t : all) {
            if (t.real.get(m) != null && t.sim.get(m) != null) {
                teams.add(t);
            }
        }
        // the series: each team's predicted shares by the simulator and by each baseline
        Map<String, List<double[]>> series = new LinkedHashMap<>();
        series.put("simulado", new ArrayList<>());
        for (String b : BASELINES) {
            series.put(b, new ArrayList<>());
        }
        series.put(COMBINED, new ArrayList<>());
        boolean noise = !teams.isEmpty() && teams.stream().allMatch(t -> t.simB.get(m) != null);
        List<double[]> simB = new ArrayList<>();
        for (Team t : teams) {
            series.get("simulado").add(t.sim.get(m));
            Map<String, double[]> base = baselines(all, t, m);
            for (String b : BASELINES) {
                series.get(b).add(base.get(b));
            }
            series.get(COMBINED).add(base.get(COMBINED));
            if (noise) {
                simB.add(t.simB.get(m));
            }
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("times", teams.size());
        Map<String, Double> pooled = new LinkedHashMap<>();
        for (Map.Entry<String, List<double[]>> e : series.entrySet()) {
            pooled.put(e.getKey(), pooled(teams, e.getValue(), m, null));
        }
        // the bootstrap of the matches (both teams of a match go together)
        List<Long> matches = new ArrayList<>();
        for (Team t : teams) {
            if (!matches.contains(t.match)) {
                matches.add(t.match);
            }
        }
        String best = null;
        for (String b : BASELINES) {
            Double v = pooled.get(b);
            if (v != null && (best == null || v > pooled.get(best))) {
                best = b;
            }
        }
        Map<String, double[]> draws = new LinkedHashMap<>();
        for (String k : series.keySet()) {
            draws.put(k, new double[bootstrap]);
        }
        double[] diff = new double[bootstrap];
        double[] adds = new double[bootstrap];
        Random rnd = new Random(seed);
        int ok = 0;
        for (int i = 0; i < bootstrap && !matches.isEmpty(); i++) {
            int[] weight = new int[teams.size()];
            for (int k = 0; k < matches.size(); k++) {
                long pick = matches.get(rnd.nextInt(matches.size()));
                for (int ti = 0; ti < teams.size(); ti++) {
                    if (teams.get(ti).match == pick) {
                        weight[ti]++;
                    }
                }
            }
            boolean drawn = true;
            Map<String, Double> one = new LinkedHashMap<>();
            for (Map.Entry<String, List<double[]>> e : series.entrySet()) {
                Double v = pooled(teams, e.getValue(), m, weight);
                drawn &= v != null;
                one.put(e.getKey(), v);
            }
            if (!drawn) {
                continue;
            }
            for (Map.Entry<String, Double> e : one.entrySet()) {
                draws.get(e.getKey())[ok] = e.getValue();
            }
            diff[ok] = best == null ? 0 : one.get("simulado") - one.get(best);
            adds[ok] = one.get(COMBINED) - one.get("regressao");
            ok++;
        }
        for (Map.Entry<String, List<double[]>> e : series.entrySet()) {
            Map<String, Object> s = new LinkedHashMap<>();
            Double rho = pooled.get(e.getKey());
            s.put("spearman", rho == null ? null : RealCalibrationModel.round(rho, 3));
            s.put("ic", ok == 0 ? null : interval(Arrays.copyOf(draws.get(e.getKey()), ok)));
            Double inside = withinTeams(teams, e.getValue(), m);
            s.put("dentro_do_time", inside == null ? null : RealCalibrationModel.round(inside, 3));
            s.put("erro_medio", error(teams, e.getValue(), m));
            row.put(e.getKey(), s);
        }
        row.put("melhor_linha", best);
        row.put("diferenca_ic", ok == 0 || best == null ? null : interval(Arrays.copyOf(diff, ok)));
        row.put("soma_ic", ok == 0 ? null : interval(Arrays.copyOf(adds, ok)));
        Double ceiling = noise ? pooledPair(teams, series.get("simulado"), simB) : null;
        row.put("ruido", ceiling == null ? null : RealCalibrationModel.round(ceiling, 3));
        return row;
    }

    /**
     * The baselines of one team, fitted on the other matches (leave the match out): the class's mean real share, the
     * shares of gold and experience, and the regression of the real share on the three. Each normalized in the team.
     */
    static Map<String, double[]> baselines(List<Team> all, Team t, String m) {
        Map<String, double[]> out = new LinkedHashMap<>();
        Map<String, double[]> byClass = classMeans(all, t.match, m);
        double overall = overallMean(byClass);
        double[] cls = new double[t.cls.length];
        for (int i = 0; i < cls.length; i++) {
            double[] c = byClass.get(t.cls[i] == null ? "?" : t.cls[i]);
            cls[i] = c == null || c[1] == 0 ? overall : c[0] / c[1];
        }
        out.put("classe", RealCalibrationModel.shares(cls));
        out.put("ouro", shareOf(t.gold));
        out.put("exp", shareOf(t.xp));
        out.put("regressao", regression(all, t, m, byClass, overall, out, false));
        out.put(COMBINED, regression(all, t, m, byClass, overall, out, true));
        return out;
    }

    /**
     * The regression, fitted on the other matches' players (their class shares by the same leave-out means); with
     * {@code sim}, the simulated share is one more column (the matches without it stay out of the fit).
     */
    private static double[] regression(List<Team> all, Team t, String m, Map<String, double[]> byClass, double overall,
                                       Map<String, double[]> own, boolean sim) {
        List<double[]> x = new ArrayList<>();
        List<Double> y = new ArrayList<>();
        for (Team o : all) {
            if (o.match == t.match || o.real.get(m) == null || sim && o.sim.get(m) == null) {
                continue;
            }
            double[] oc = new double[o.cls.length];
            for (int i = 0; i < oc.length; i++) {
                double[] c = byClass.get(o.cls[i] == null ? "?" : o.cls[i]);
                oc[i] = c == null || c[1] == 0 ? overall : c[0] / c[1];
            }
            double[] ocs = RealCalibrationModel.shares(oc);
            double[] og = shareOf(o.gold);
            double[] ox = shareOf(o.xp);
            for (int i = 0; i < oc.length; i++) {
                if (o.present == null || o.present[i]) {
                    x.add(sim ? new double[] {1, ocs[i], og[i], ox[i], o.sim.get(m)[i]} : new double[] {1, ocs[i], og[i], ox[i]});
                    y.add(o.real.get(m)[i]);
                }
            }
        }
        double[] beta = leastSquares(x, y);
        double[] c = own.get("classe");
        double[] g = own.get("ouro");
        double[] e = own.get("exp");
        double[] s = sim ? t.sim.get(m) : null;
        double[] reg = new double[c.length];
        for (int i = 0; i < reg.length; i++) {
            reg[i] = beta == null || sim && s == null ? c[i]
                    : beta[0] + beta[1] * c[i] + beta[2] * g[i] + beta[3] * e[i] + (sim ? beta[4] * s[i] : 0);
        }
        return RealCalibrationModel.shares(reg);
    }

    /** class -> {sum of real shares, count} over the teams of every other match. */
    static Map<String, double[]> classMeans(List<Team> all, long leftOut, String m) {
        Map<String, double[]> out = new LinkedHashMap<>();
        for (Team o : all) {
            double[] r = o.real.get(m);
            if (o.match == leftOut || r == null) {
                continue;
            }
            for (int i = 0; i < o.cls.length; i++) {
                if (o.present == null || o.present[i]) {
                    double[] c = out.computeIfAbsent(o.cls[i] == null ? "?" : o.cls[i], k -> new double[2]);
                    c[0] += r[i];
                    c[1]++;
                }
            }
        }
        return out;
    }

    private static double overallMean(Map<String, double[]> byClass) {
        double s = 0;
        double n = 0;
        for (double[] c : byClass.values()) {
            s += c[0];
            n += c[1];
        }
        return n == 0 ? 0.2 : s / n;
    }

    /** Each player's share of the team's value; an equal share for all when any is missing. */
    static double[] shareOf(Double[] v) {
        double[] out = new double[v.length];
        boolean complete = true;
        for (int i = 0; i < v.length; i++) {
            complete &= v[i] != null;
            out[i] = v[i] == null ? 0 : v[i];
        }
        if (!complete) {
            Arrays.fill(out, 1.0 / v.length);
            return out;
        }
        return RealCalibrationModel.shares(out);
    }

    /** Ordinary least squares by the normal equations (null when singular or with too few rows). */
    static double[] leastSquares(List<double[]> x, List<Double> y) {
        if (x.isEmpty() || x.size() <= x.get(0).length) {
            return null;
        }
        int k = x.get(0).length;
        double[][] a = new double[k][k + 1];
        for (int r = 0; r < x.size(); r++) {
            double[] row = x.get(r);
            for (int i = 0; i < k; i++) {
                for (int j = 0; j < k; j++) {
                    a[i][j] += row[i] * row[j];
                }
                a[i][k] += row[i] * y.get(r);
            }
        }
        for (int i = 0; i < k; i++) {
            a[i][i] += 1e-9;   // a tiny ridge: a column without spread does not break the solve
        }
        for (int col = 0; col < k; col++) {
            int piv = col;
            for (int r = col + 1; r < k; r++) {
                if (Math.abs(a[r][col]) > Math.abs(a[piv][col])) {
                    piv = r;
                }
            }
            double[] tmp = a[col];
            a[col] = a[piv];
            a[piv] = tmp;
            if (Math.abs(a[col][col]) < 1e-12) {
                return null;
            }
            for (int r = 0; r < k; r++) {
                if (r != col) {
                    double f = a[r][col] / a[col][col];
                    for (int j = col; j <= k; j++) {
                        a[r][j] -= f * a[col][j];
                    }
                }
            }
        }
        double[] beta = new double[k];
        for (int i = 0; i < k; i++) {
            beta[i] = a[i][k] / a[i][i];
        }
        return beta;
    }

    /** Pooled Spearman of predicted against real over the present players, each team counted `weight` times. */
    static Double pooled(List<Team> teams, List<double[]> predicted, String m, int[] weight) {
        List<Double> a = new ArrayList<>();
        List<Double> b = new ArrayList<>();
        for (int ti = 0; ti < teams.size(); ti++) {
            int w = weight == null ? 1 : weight[ti];
            Team t = teams.get(ti);
            for (int c = 0; c < w; c++) {
                for (int i = 0; i < t.cls.length; i++) {
                    if (t.present == null || t.present[i]) {
                        a.add(predicted.get(ti)[i]);
                        b.add(t.real.get(m)[i]);
                    }
                }
            }
        }
        return RealCalibrationModel.spearman(unbox(a), unbox(b));
    }

    /** Pooled Spearman between two predicted series (the simulator against itself). */
    static Double pooledPair(List<Team> teams, List<double[]> one, List<double[]> two) {
        List<Double> a = new ArrayList<>();
        List<Double> b = new ArrayList<>();
        for (int ti = 0; ti < teams.size(); ti++) {
            Team t = teams.get(ti);
            for (int i = 0; i < t.cls.length; i++) {
                if (t.present == null || t.present[i]) {
                    a.add(one.get(ti)[i]);
                    b.add(two.get(ti)[i]);
                }
            }
        }
        return RealCalibrationModel.spearman(unbox(a), unbox(b));
    }

    /** The mean over the teams of the Spearman inside each team (teams with no spread left out). */
    static Double withinTeams(List<Team> teams, List<double[]> predicted, String m) {
        double s = 0;
        int n = 0;
        for (int ti = 0; ti < teams.size(); ti++) {
            Team t = teams.get(ti);
            List<Double> a = new ArrayList<>();
            List<Double> b = new ArrayList<>();
            for (int i = 0; i < t.cls.length; i++) {
                if (t.present == null || t.present[i]) {
                    a.add(predicted.get(ti)[i]);
                    b.add(t.real.get(m)[i]);
                }
            }
            Double rho = RealCalibrationModel.spearman(unbox(a), unbox(b));
            if (rho != null) {
                s += rho;
                n++;
            }
        }
        return n == 0 ? null : s / n;
    }

    /** The mean absolute error, in points of the team's share. */
    static Double error(List<Team> teams, List<double[]> predicted, String m) {
        double s = 0;
        int n = 0;
        for (int ti = 0; ti < teams.size(); ti++) {
            Team t = teams.get(ti);
            for (int i = 0; i < t.cls.length; i++) {
                if (t.present == null || t.present[i]) {
                    s += Math.abs(predicted.get(ti)[i] - t.real.get(m)[i]);
                    n++;
                }
            }
        }
        return n == 0 ? null : RealCalibrationModel.round(100 * s / n, 1);
    }

    /** The 2.5% and 97.5% percentiles. */
    static double[] interval(double[] v) {
        double[] s = v.clone();
        Arrays.sort(s);
        int lo = (int) Math.floor(0.025 * (s.length - 1));
        int hi = (int) Math.ceil(0.975 * (s.length - 1));
        return new double[] {RealCalibrationModel.round(s[lo], 3), RealCalibrationModel.round(s[hi], 3)};
    }

    private static double[] unbox(List<Double> v) {
        double[] out = new double[v.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = v.get(i);
        }
        return out;
    }

    /**
     * The new criterion of "follows" (proposed in part 0, applied only after the test of part 6): enough matches, the
     * damage shares at the minimum Spearman, and the simulator above the best baseline by the whole bootstrap interval
     * of the difference.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> newCriterion(Map<String, Object> ruler, int matches, int minMatches, double minRho) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> dano = (Map<String, Object>) ruler.get("dano");
        Object rho = dano == null ? null : ((Map<String, Object>) dano.get("simulado")).get("spearman");
        double[] diff = dano == null ? null : (double[]) dano.get("diferenca_ic");
        boolean enough = matches >= minMatches;
        boolean high = rho instanceof Number && ((Number) rho).doubleValue() >= minRho;
        boolean above = diff != null && diff[0] > 0;
        out.put("partidas_suficientes", enough);
        out.put("spearman_minimo", high);
        out.put("acima_da_linha_de_base", above);
        out.put("melhor_linha", dano == null ? null : dano.get("melhor_linha"));
        out.put("acompanha", enough && high && above);
        return out;
    }
}
