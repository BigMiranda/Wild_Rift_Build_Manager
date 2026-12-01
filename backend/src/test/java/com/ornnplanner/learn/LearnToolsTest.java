package com.ornnplanner.learn;

import com.ornnplanner.arena.calc.BuildSearch;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 21.b: the learning toolbox ({@link Ml}) and the surrogate-guided search, on synthetic data. */
class LearnToolsTest {

    @Test
    void ridgeFindsTheLinearRuleAndBeatsTheMean() {
        int n = 120;
        double[][] x = new double[n][3];
        double[] y = new double[n];
        double[] w = new double[n];
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < n; i++) {
            x[i] = new double[] {r.nextGaussian(), r.nextGaussian() * 3, r.nextGaussian()};
            y[i] = 2 * x[i][0] - 0.5 * x[i][1] + 0.01 * r.nextGaussian();
            w[i] = 1;
        }
        Ml.Linear m = Ml.ridgeCv(x, y, w, 5);
        assertTrue(m.cvError < 0.2 * m.baselineError, m.cvError + " vs " + m.baselineError);
        assertEquals(2.0, m.predict(new double[] {1, 0, 0}) - m.predict(new double[] {0, 0, 0}), 0.05);
        assertEquals(-0.5, m.predict(new double[] {0, 1, 0}) - m.predict(new double[] {0, 0, 0}), 0.05);
    }

    @Test
    void kmeansSeparatesTwoBlobsDeterministically() {
        List<double[]> pts = new ArrayList<>();
        java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < 60; i++) {
            pts.add(new double[] {r.nextGaussian() * 0.2, r.nextGaussian() * 0.2});
            pts.add(new double[] {5 + r.nextGaussian() * 0.2, 5 + r.nextGaussian() * 0.2});
        }
        double[][] p = pts.toArray(new double[0][]);
        Ml.Clusters a = Ml.kmeans(p, 2, 21);
        Ml.Clusters b = Ml.kmeans(p, 2, 21);
        assertTrue(a.silhouette > 0.8, "silhouette " + a.silhouette);
        assertEquals(java.util.Arrays.toString(a.of), java.util.Arrays.toString(b.of));
        assertTrue(a.of[0] != a.of[1]);
    }

    @Test
    void pearsonAndVariation() {
        assertEquals(1, Ml.pearson(new double[] {1, 2, 3, 4}, new double[] {2, 4, 6, 8}), 1e-9);
        assertEquals(-1, Ml.pearson(new double[] {1, 2, 3}, new double[] {3, 2, 1}), 1e-9);
        assertEquals(0, LearnService.variation(new int[] {5, 5}, new int[] {1, 1}), 1e-9);
        assertEquals(1, LearnService.variation(new int[] {5, 0}, new int[] {0, 5}), 1e-9);
    }

    /** An oracle whose score is the sum of hidden item values; the surrogate knows them roughly (with noise). */
    @Test
    void theGuidedBeamFindsTheSameBestWithFewerFights() {
        Map<Long, Double> value = new java.util.LinkedHashMap<>();
        java.util.Random r = new java.util.Random(11);
        List<Long> candidates = new ArrayList<>();
        for (long id = 1; id <= 30; id++) {
            value.put(id, r.nextDouble());
            candidates.add(id);
        }
        int[] plain = {0};
        BuildSearch.Oracle o = new BuildSearch.Oracle() {
            public boolean allowed(List<Long> order) {
                return true;
            }

            public double score(List<Long> order, double minute) {
                plain[0]++;
                return order.stream().mapToDouble(value::get).sum();
            }

            public double readyAt(List<Long> order, int index) {
                return index;
            }

            public boolean stopped() {
                return false;
            }
        };
        double[] minutes = {10};
        BuildSearch.Ranked best = BuildSearch.beam(o, candidates, List.of(), 4, 5, minutes).get(0);
        int plainCount = plain[0];
        plain[0] = 0;
        Map<Long, Double> noisy = new java.util.LinkedHashMap<>();
        value.forEach((k, v) -> noisy.put(k, v + r.nextGaussian() * 0.05));
        int[] measured = {0};
        BuildSearch.Ranked guided = BuildSearch.guidedBeam(o, order -> order.stream().mapToDouble(noisy::get).sum(), candidates,
                List.of(), 4, 5, 15, 10, minutes, measured).get(0);
        assertTrue(guided.score >= best.score - 1e-9, guided.score + " vs " + best.score);
        assertTrue(measured[0] < plainCount / 2, measured[0] + " vs " + plainCount);
    }
}
