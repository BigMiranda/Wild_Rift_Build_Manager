package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.guide.ChampionExamples;
import com.ornnplanner.engine.BuildData;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 20.b, Parte 4: the loading screen's spells and keystone without the lane fixed (the seed's rules, EST). */
class LoadoutTest {

    private static Map<String, Object> cfg() {
        return new DraftCatalog(new ClassPathResource("seed/draft_7_3f.yml")).section("carregamento");
    }

    private static Map<String, Double> lanes(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        }
        return m;
    }

    @Test
    void eachLikelyLaneGetsItsBestAndTheRobustOneFitsBoth() {
        // a Barão / Selva flex: the jungle needs Smite, the top cannot take it
        LoadoutService.Result r = LoadoutService.recommend(cfg(), lanes("Barão", 0.6, "Selva", 0.4), List.of("Flash", "Teleporte"),
                "Conquistador", List.of("Lutador"));
        assertEquals(2, r.byLane.size());
        assertEquals("Barão", r.byLane.get(0).lane);
        assertEquals(List.of("Flash", "Teleporte"), r.byLane.get(0).spells, "its own pair fits the top");
        assertTrue(r.byLane.get(1).spells.contains("Golpear"), "the jungle: Smite");
        assertFalse(r.byLane.get(0).spells.contains("Golpear"));
        assertEquals("Conquistador", r.byLane.get(1).keystone, "a fighter's own keystone suits the jungle");
        assertEquals(List.of("Flash", "Teleporte"), r.weighted.spells, "weighted: the likelier lane wins");
        assertTrue(r.robust.score <= r.weighted.score + 1e-9);
    }

    @Test
    void aSupportLaneSwapsAKeystoneThatDoesNotSuitIt() {
        LoadoutService.Result r = LoadoutService.recommend(cfg(), lanes("Suporte", 1.0), List.of("Flash", "Incendiar"), "Ritmo Fatal",
                List.of("Mago"));
        assertEquals("Aery", r.byLane.get(0).keystone);
        assertFalse(r.byLane.get(0).ownKeystone);
        assertEquals(List.of("Flash", "Incendiar"), r.byLane.get(0).spells, "Ignite is a support pair and its own");
        // a fixed lane: one lane, weighted = robust = it
        assertEquals(r.byLane.get(0).spells, r.robust.spells);
    }

    /** What real players take goes over the rules, per lane, and only with enough of the champion's own matches. */
    @Test
    void realPlayersWinOverTheRulesLaneByLane() {
        LoadoutService.Result r = LoadoutService.recommend(cfg(), lanes("Selva", 0.7, "Barão", 0.3), List.of("Flash", "Teleporte"),
                "Conquistador", List.of("Lutador"));
        BuildData.RunePage page = new BuildData.RunePage();
        page.keystone = "Eletrocutar";
        LoadoutService.fromReal(r, lane -> {
            ChampionExamples.Loadouts l = new ChampionExamples.Loadouts();
            l.matches = "Selva".equals(lane) ? 10 : LoadoutService.MIN_MATCHES - 1;
            l.from = "campeao";
            l.spells.addAll(List.of("Flash", "Golpear"));
            l.pages.add(page);
            return l;
        }, cfg());
        assertEquals("reais", r.source);
        assertEquals("Eletrocutar", r.weighted.keystone);
        assertEquals(List.of("Golpear", "Flash"), r.weighted.spells, "in the order the lane lists them");
        assertEquals(10, r.weighted.matches);
        assertEquals(page, r.standardPage);
        assertEquals("Conquistador", r.byLane.get(1).keystone, "too few matches in the lane: the rule stays");
        assertFalse(r.byLane.get(1).spells.contains("Golpear"));
    }
}
