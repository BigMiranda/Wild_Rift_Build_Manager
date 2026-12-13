package com.ornnplanner.arena.winprob;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 27, part 1: the win probability's math, on data whose true probability is known. */
class WinModelTest {

    /** States (minute, gold) whose blue side wins with probability sigmoid(1.2 x gold + 0.4 x gold x minute). */
    private static List<WinEval.Row> synthetic(int matches, long seed) {
        Random rnd = new Random(seed);
        List<WinEval.Row> out = new ArrayList<>();
        for (int m = 0; m < matches; m++) {
            double drift = rnd.nextGaussian();
            double[] gold = new double[4];
            double z = 0;
            for (int k = 0; k < 4; k++) {
                gold[k] = drift * (k + 1) * 800 + rnd.nextGaussian() * 500;
            }
            double last = gold[3] / 1000;
            z = 1.2 * last + 0.4 * last * 2.0;
            double y = rnd.nextDouble() < WinModel.sigmoid(z) ? 1 : 0;
            for (int k = 0; k < 4; k++) {
                double minute = 5 * (k + 1);
                out.add(new WinEval.Row(m, minute, WinFeatures.reduced(gold[k], minute), y));
            }
        }
        return out;
    }

    @Test
    void bothSidesAddUpToOne() {
        List<WinEval.Row> rows = synthetic(300, 1);
        List<double[]> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        rows.forEach(r -> {
            xs.add(r.x);
            ys.add(r.y);
        });
        for (WinModel m : List.of(WinModel.logistic(WinFeatures.REDUCED, xs, ys, 1), WinModel.boosting(WinFeatures.REDUCED, xs, ys, 60, 0.1, 16, 1, 5))) {
            for (double[] x : xs.subList(0, 50)) {
                assertEquals(1.0, m.predict(x) + m.predict(WinFeatures.flip(x)), 1e-12, m.kind);
            }
            // no gold difference: an even game
            assertEquals(0.5, m.predict(WinFeatures.reduced(0, 12)), 1e-12, m.kind);
            // more gold, more chance
            assertTrue(m.predict(WinFeatures.reduced(3000, 15)) > m.predict(WinFeatures.reduced(1000, 15)), m.kind);
        }
    }

    @Test
    void heldOutMatchesAreCalibratedAndBeatChance() {
        List<WinEval.Row> rows = synthetic(400, 2);
        List<WinEval.Case> loo = WinEval.leaveOneMatchOut(WinFeatures.REDUCED, rows.subList(0, 400), 1);
        // 100 matches, 4 states each: the late states are well read
        double acc = WinEval.accuracy(loo);
        assertTrue(acc > 0.6, "accuracy " + acc);
        List<double[]> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        List<WinEval.Row> test = new ArrayList<>();
        for (WinEval.Row r : rows) {
            if (r.match % 2 == 0) {
                xs.add(r.x);
                ys.add(r.y);
            } else {
                test.add(r);
            }
        }
        WinModel lg = WinModel.logistic(WinFeatures.REDUCED, xs, ys, 1);
        WinModel gb = WinModel.boosting(WinFeatures.REDUCED, xs, ys, 100, 0.1, 16, 1, 5);
        for (WinModel m : List.of(lg, gb)) {
            List<WinEval.Case> cs = new ArrayList<>();
            test.forEach(r -> cs.add(new WinEval.Case(m.predict(r.x), r.y, r.minute, r.match)));
            WinEval.Report rep = WinEval.report(cs, new double[] {0, 7.5, 12.5, 17.5, 1000}, 5, 100, 3);
            assertTrue(rep.ece < 0.12, m.kind + " ece " + rep.ece);
            assertTrue(rep.accuracy > 0.6, m.kind + " accuracy " + rep.accuracy);
            assertEquals(4, rep.byMinute.size());
            // the late window reads better than the first
            assertTrue(rep.byMinute.get(3).accuracy >= rep.byMinute.get(0).accuracy, m.kind);
            assertTrue(rep.accuracyInterval[0] <= rep.accuracy && rep.accuracy <= rep.accuracyInterval[1], m.kind);
            rep.reliability.forEach(b -> assertTrue(b.matches >= 5 || rep.reliability.size() == 1));
        }
    }

    @Test
    void eceOfAPerfectForecastIsSmallAndOfAWrongOneLarge() {
        Random rnd = new Random(4);
        List<WinEval.Case> good = new ArrayList<>();
        List<WinEval.Case> bad = new ArrayList<>();
        for (int i = 0; i < 20000; i++) {
            double p = rnd.nextDouble();
            double y = rnd.nextDouble() < p ? 1 : 0;
            good.add(new WinEval.Case(p, y, 10, i));
            bad.add(new WinEval.Case(0.5 + (p - 0.5) * 0.3, y, 10, i));
        }
        assertTrue(WinEval.ece(good, 20) < 0.02);
        assertTrue(WinEval.ece(bad, 20) > 0.1);
        // Platt fixes the squeezed one on matches it did not fit
        List<WinEval.Case> fixed = WinEval.plattLeaveOneMatchOut(bad.subList(0, 400));
        assertTrue(WinEval.ece(fixed, 10) < WinEval.ece(bad.subList(0, 400), 10));
    }

    @Test
    void binsAreJoinedUntilEachHasEnoughMatches() {
        List<WinEval.Case> cs = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            cs.add(new WinEval.Case(i / 40.0, i % 2, 10, i));
        }
        List<WinEval.Bin> bins = WinEval.reliability(cs, 20, 6);
        int total = 0;
        for (WinEval.Bin b : bins) {
            assertTrue(b.matches >= 6);
            total += b.states;
        }
        assertEquals(40, total);
        assertEquals(1.0, bins.get(bins.size() - 1).to, 1e-12);
    }
}
