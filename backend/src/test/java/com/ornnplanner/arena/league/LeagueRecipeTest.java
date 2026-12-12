package com.ornnplanner.arena.league;

import com.ornnplanner.arena.ai.Network;
import com.ornnplanner.arena.ai.Observation;
import com.ornnplanner.arena.ai.Trainer;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The league training's recipe pieces of 12/12/2026 (pure: no Spring, no fight). */
class LeagueRecipeTest {

    @Test
    void randomFeaturesChangeNothingThroughZeroOutputs() {
        LeagueTrainer.Settings s = new LeagueTrainer.Settings();
        s.weightsTrained = "saida";
        s.features = 1.5;
        Network zero = Network.league();
        Network f = LeagueTrainer.withFeatures(zero, s, 7);
        assertNotEquals(0.0, f.weights()[0]);
        double[] x = new double[Observation.SIZE];
        Random rnd = new Random(3);
        for (int i = 0; i < x.length; i++) {
            x[i] = rnd.nextDouble() * 2 - 1;
        }
        assertArrayEquals(new double[f.layers()[2]], f.forward(x), 0.0);
        // a trained hidden layer is kept, and the other modes never touch the start
        assertArrayEquals(f.weights(), LeagueTrainer.withFeatures(f, s, 8).weights(), 0.0);
        s.weightsTrained = "todos";
        assertArrayEquals(zero.weights(), LeagueTrainer.withFeatures(zero, s, 7).weights(), 0.0);
    }

    @Test
    void theMaskPicksTheOutputLayerOrTheStyleLinks() {
        Network n = Network.league();
        int[] l = n.layers();
        int first = (l[0] + 1) * l[1];
        int out = (l[1] + 1) * l[2];
        int skip = Observation.STYLES.size() * l[2];
        assertNull(LeagueTrainer.trainable(n, "todos"));
        boolean[] saida = LeagueTrainer.trainable(n, "saida");
        boolean[] estilo = LeagueTrainer.trainable(n, "estilo");
        int a = 0;
        int b = 0;
        for (int i = 0; i < n.size(); i++) {
            a += saida[i] ? 1 : 0;
            b += estilo[i] ? 1 : 0;
            if (i < first) {
                assertTrue(!saida[i] && !estilo[i]);
            }
        }
        assertEquals(out + skip, a);
        assertEquals(l[2] + skip, b);   // one bias per action and the style links
        assertTrue(estilo[first + l[1]]);   // the first output's bias
        assertTrue(!estilo[first]);
    }

    @Test
    void frozenWeightsNeverMove() {
        Network start = Network.league();
        boolean[] mask = LeagueTrainer.trainable(start, "estilo");
        Trainer.Config c = new Trainer.Config();
        c.population = 8;
        c.generations = 3;
        c.episodesPerGeneration = 2;
        c.threads = 2;
        c.trainable = mask;
        c.perEpisodeRanks = true;
        Network end = new Trainer(c).train(start, 2, (net, e) -> {
            double v = 0;
            for (double w : net.weights()) {
                v += w * (e + 1);
            }
            return v;
        }, g -> { });
        double[] w = end.weights();
        boolean moved = false;
        for (int i = 0; i < w.length; i++) {
            if (!mask[i]) {
                assertEquals(0.0, w[i], 0.0);
            } else {
                moved |= w[i] != 0;
            }
        }
        assertTrue(moved);
    }
}
