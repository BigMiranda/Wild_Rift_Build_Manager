package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 25, part 0: the ruler on worlds known by heart. */
class CalibrationRulerTest {

    static final String[] CLASSES = {"Tanque", "Lutador", "Mago", "Atirador", "Controlador"};
    static final double[] WEIGHT = {0.12, 0.25, 0.28, 0.27, 0.08};

    /** A world where the real damage share is the class's weight plus noise; the simulator sees it with `simNoise`. */
    static List<CalibrationRuler.Team> world(int matches, double realNoise, double simNoise, long seed) {
        Random rnd = new Random(seed);
        List<CalibrationRuler.Team> out = new ArrayList<>();
        for (int m = 0; m < matches; m++) {
            for (int side = 0; side < 2; side++) {
                CalibrationRuler.Team t = new CalibrationRuler.Team();
                t.match = m;
                t.cls = CLASSES.clone();
                t.gold = new Double[5];
                t.xp = new Double[5];
                t.present = new boolean[] {true, true, true, true, true};
                double[] real = new double[5];
                double[] sim = new double[5];
                double[] simB = new double[5];
                for (int i = 0; i < 5; i++) {
                    real[i] = Math.max(0.01, WEIGHT[i] + realNoise * rnd.nextGaussian());
                    sim[i] = Math.max(0.01, real[i] + simNoise * rnd.nextGaussian());
                    simB[i] = Math.max(0.01, real[i] + simNoise * rnd.nextGaussian());
                    t.gold[i] = 8000 + 4000 * rnd.nextDouble();
                    t.xp[i] = 9000 + 3000 * rnd.nextDouble();
                }
                t.real.put("dano", RealCalibrationModel.shares(real));
                t.sim.put("dano", RealCalibrationModel.shares(sim));
                t.simB.put("dano", RealCalibrationModel.shares(simB));
                out.add(t);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> row(Map<String, Object> ruler, String series) {
        return (Map<String, Object>) ((Map<String, Object>) ruler.get("dano")).get(series);
    }

    /** Real shares made of the class: the class baseline reads them, gold and experience (random) do not. */
    @Test
    void theClassBaselineReadsAWorldMadeOfClasses() {
        Map<String, Object> r = CalibrationRuler.ruler(world(30, 0.02, 0.2, 1), List.of("dano"), 200, 7);
        double cls = ((Number) row(r, "classe").get("spearman")).doubleValue();
        double gold = ((Number) row(r, "ouro").get("spearman")).doubleValue();
        assertTrue(cls > 0.8, "classe " + cls);
        assertTrue(Math.abs(gold) < 0.2, "ouro " + gold);
        assertTrue("classe".equals(((Map<String, Object>) r.get("dano")).get("melhor_linha"))
                || "regressao".equals(((Map<String, Object>) r.get("dano")).get("melhor_linha")));
        // a simulator far noisier than the class mean is below the best baseline by the whole interval
        double[] diff = (double[]) ((Map<String, Object>) r.get("dano")).get("diferenca_ic");
        assertTrue(diff[1] < 0, java.util.Arrays.toString(diff));
        Map<String, Object> crit = CalibrationRuler.newCriterion(r, 30, 8, 0.5);
        assertFalse((Boolean) crit.get("acompanha"));
    }

    /** The noise ceiling: a simulator that sees the real shares well agrees with itself, and its interval holds it. */
    @Test
    void theNoiseCeilingAndTheIntervalBehave() {
        Map<String, Object> r = CalibrationRuler.ruler(world(30, 0.08, 0.01, 2), List.of("dano"), 300, 7);
        Map<String, Object> sim = row(r, "simulado");
        double rho = ((Number) sim.get("spearman")).doubleValue();
        double[] ic = (double[]) sim.get("ic");
        assertTrue(ic[0] <= rho && rho <= ic[1], rho + " " + java.util.Arrays.toString(ic));
        double ceiling = ((Number) ((Map<String, Object>) r.get("dano")).get("ruido")).doubleValue();
        assertTrue(ceiling > 0.9, "ruído " + ceiling);
        assertNotNull(sim.get("dentro_do_time"));
        Map<String, Object> crit = CalibrationRuler.newCriterion(r, 30, 8, 0.5);
        assertTrue((Boolean) crit.get("acompanha"), crit.toString());
    }

    /** What the simulator adds to class, gold and experience: a lot when it sees the real shares, nothing when it is noise. */
    @Test
    void theCombinedLineTellsWhatTheSimulatorAdds() {
        Map<String, Object> good = CalibrationRuler.ruler(world(30, 0.08, 0.03, 5), List.of("dano"), 200, 7);
        double[] adds = (double[]) ((Map<String, Object>) good.get("dano")).get("soma_ic");
        assertTrue(adds[0] > 0, java.util.Arrays.toString(adds));
        Map<String, Object> blind = CalibrationRuler.ruler(world(30, 0.02, 3, 5), List.of("dano"), 200, 7);
        double[] none = (double[]) ((Map<String, Object>) blind.get("dano")).get("soma_ic");
        assertTrue(none[0] <= 0 && none[1] < 0.05, java.util.Arrays.toString(none));
        assertNotNull(row(good, "combinada").get("erro_medio"));
    }

    /** Without a second set of seeds there is no noise figure; the same input gives the same numbers. */
    @Test
    void noSecondSeedsNoNoiseAndDeterministic() {
        List<CalibrationRuler.Team> w = world(10, 0.05, 0.05, 3);
        w.forEach(t -> t.simB.put("dano", null));
        Map<String, Object> a = CalibrationRuler.ruler(w, List.of("dano"), 100, 9);
        Map<String, Object> b = CalibrationRuler.ruler(w, List.of("dano"), 100, 9);
        assertNull(((Map<String, Object>) a.get("dano")).get("ruido"));
        assertEquals(row(a, "simulado").get("spearman"), row(b, "simulado").get("spearman"));
        assertArrayEquals((double[]) row(a, "regressao").get("ic"), (double[]) row(b, "regressao").get("ic"));
    }

    /** The gold is on two screens: the reading that lost digits gives way to the whole one. */
    @Test
    void aReadingThatLostDigitsGivesWayToTheWholeOne() {
        assertEquals(14114.0, RealCalibrationModel.wholeReading(14.1, 14114.0));
        assertEquals(11227.0, RealCalibrationModel.wholeReading(11227.0, 1.0));
        assertEquals(9000.0, RealCalibrationModel.wholeReading(null, 9000));
        assertNull(RealCalibrationModel.wholeReading(null, null));
    }

    /** The least squares recovers a known line. */
    @Test
    void leastSquaresRecoversALine() {
        List<double[]> x = new ArrayList<>();
        List<Double> y = new ArrayList<>();
        Random rnd = new Random(4);
        for (int i = 0; i < 50; i++) {
            double a = rnd.nextDouble();
            double b = rnd.nextDouble();
            x.add(new double[] {1, a, b});
            y.add(0.1 + 2 * a - 0.5 * b);
        }
        double[] beta = CalibrationRuler.leastSquares(x, y);
        assertEquals(0.1, beta[0], 1e-6);
        assertEquals(2, beta[1], 1e-6);
        assertEquals(-0.5, beta[2], 1e-6);
    }
}
