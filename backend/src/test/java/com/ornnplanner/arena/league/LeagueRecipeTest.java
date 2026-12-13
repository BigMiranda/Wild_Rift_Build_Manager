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
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void aRewindGoesBackToTheGivenWeightsWithASmallerStep() {
        Network start = Network.league();
        boolean[] mask = LeagueTrainer.trainable(start, "estilo");
        Trainer.Config c = new Trainer.Config();
        c.population = 8;
        c.generations = 2;
        c.episodesPerGeneration = 2;
        c.threads = 2;
        c.trainable = mask;
        c.weightDecay = 0;
        c.learningRate = 0.1;
        java.util.List<Network> centers = new java.util.ArrayList<>();
        new Trainer(c).train(start, 2, (net, e) -> {
            double v = 0;
            double[] w = net.weights();
            for (int i = 0; i < w.length; i++) {
                v += w[i] * ((i % 7) - 3 + 0.5) * (e + 1);
            }
            return v;
        }, new Trainer.Listener() {
            @Override
            public void generation(Trainer.Generation g) {
                centers.add(g.center);
            }

            @Override
            public Trainer.Rewind rewind() {
                return centers.size() == 1 ? new Trainer.Rewind(start, 0.5) : null;
            }
        });
        // Adam's first step moves each weight by the step whatever its gradient: 0.1, then from the start again, 0.05
        double[] w1 = centers.get(0).weights();
        double[] w2 = centers.get(1).weights();
        int moved = 0;
        for (int i = 0; i < w1.length; i++) {
            if (!mask[i]) {
                continue;
            }
            assertEquals(0.1, Math.abs(w1[i]), 1e-6);
            assertEquals(0.05, Math.abs(w2[i]), 1e-6);
            moved++;
        }
        assertTrue(moved > 0);
    }

    @Test
    void aSecondAttemptInThePatchHasAnotherSeed() {
        AiCampaignService.Row first = row(1L, "class:Mago", "7.3h", 1, "aceita");
        AiCampaignService.Row again = row(2L, "class:Mago", "7.3h", 5, "pendente");
        AiCampaignService.Row other = row(3L, "class:Lutador", "7.3h", 2, "aceita");
        AiCampaignService.Row older = row(4L, "class:Mago", "7.3g", 0, "recusada");
        java.util.List<AiCampaignService.Row> rows = java.util.List.of(older, first, other, again);
        // the first attempt keeps the seed it always had; another patch's attempts and other owners do not count
        assertEquals(LeagueModel.mix(1, "class:Mago", "7.3h"), AiCampaignService.seed(first, rows));
        assertEquals(LeagueModel.mix(1, "class:Lutador", "7.3h"), AiCampaignService.seed(other, rows));
        assertEquals(LeagueModel.mix(1, "class:Mago", "7.3h", "tentativa", 1), AiCampaignService.seed(again, rows));
        assertNotEquals(AiCampaignService.seed(first, rows), AiCampaignService.seed(again, rows));
    }

    private static AiCampaignService.Row row(Long id, String owner, String patch, int position, String status) {
        AiCampaignService.Row r = new AiCampaignService.Row();
        r.id = id;
        r.owner = owner;
        r.patch = patch;
        r.position = position;
        r.status = status;
        return r;
    }

    @Test
    void aMarginOrPatienceWithoutSuccessesIsRefusedAtStart() {
        String yml = "selecao: {metrica: recompensa, margem: 1.0}\n";
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> new LeagueTrainer(null, null,
                new org.springframework.core.io.ByteArrayResource(yml.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        assertTrue(e.getMessage().contains("metrica: exito"), e.getMessage());
        assertThrows(IllegalStateException.class, () -> new LeagueTrainer(null, null, new org.springframework.core.io.ByteArrayResource(
                "selecao: {metrica: recompensa, paciencia: 4}\n".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        assertThrows(IllegalStateException.class, () -> new LeagueTrainer(null, null, new org.springframework.core.io.ByteArrayResource(
                "selecao: {metrica: recompensa, volta: 4}\n".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    }

    @Test
    void anImprintsKeyIgnoresThePatchName() {
        Imprint a = new Imprint();
        a.patch = "7.3f";
        a.sheet = "abc";
        a.items.put("Coração Congelado", "h1");
        Imprint b = new Imprint();
        b.patch = "7.3h";
        b.sheet = "abc";
        b.items.put("Coração Congelado", "h1");
        Imprint ca = Imprint.ofClass(java.util.Map.of("Ornn", a), "7.3f");
        Imprint cb = Imprint.ofClass(java.util.Map.of("Ornn", b), "7.3h");
        assertEquals(AiCampaignService.imprintKey(a), AiCampaignService.imprintKey(b));
        assertEquals(AiCampaignService.imprintKey(ca), AiCampaignService.imprintKey(cb));
        b.items.put("Coração Congelado", "h2");   // an item's numbers changed
        assertNotEquals(AiCampaignService.imprintKey(a), AiCampaignService.imprintKey(b));
        assertNotEquals(AiCampaignService.imprintKey(ca), AiCampaignService.imprintKey(Imprint.ofClass(java.util.Map.of("Ornn", b), "7.3h")));
        assertNull(AiCampaignService.imprintKey(null));
    }
}
