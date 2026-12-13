package com.ornnplanner.engine;

import com.ornnplanner.arena.draft.RealItemValueService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The match screen's item estimates from the real damage (pure part of RealItemValueService). */
class RealItemValueTest {

    private static RealItemValueService.Damage damage() {
        RealItemValueService.Damage d = new RealItemValueService.Damage();
        d.taken.put("fisico", 10000.0);
        d.taken.put("magico", 5000.0);
        d.dealt.put("fisico", 8000.0);
        d.dealt.put("magico", 2000.0);
        return d;
    }

    @Test
    void armorPreventsWhatTheTakenDamageWouldHaveBeenWithoutIt() {
        // 100 armor of 200 in all: without it, 10000 taken would have been 10000 x 300 / 200 = 15000; it prevented 5000
        List<RealItemValueService.Estimate> e = RealItemValueService.estimate(Map.of(Stats.ARMOR, 100.0), Map.of(Stats.ARMOR, 200.0), damage());
        assertEquals(1, e.size());
        assertEquals("armadura", e.get(0).kind);
        assertEquals(5000, e.get(0).value, 1e-6);
    }

    @Test
    void healthAndDamageAreShares() {
        Map<String, Double> item = Map.of(Stats.MAX_HEALTH, 500.0, Stats.ATTACK_DAMAGE, 40.0);
        Map<String, Double> total = Map.of(Stats.MAX_HEALTH, 2500.0, Stats.ATTACK_DAMAGE, 160.0);
        List<RealItemValueService.Estimate> e = RealItemValueService.estimate(item, total, damage());
        assertEquals(2, e.size());
        assertEquals(15000 * 500.0 / 2500, e.get(0).value, 1e-6);
        assertEquals(8000 * 40.0 / 160, e.get(1).value, 1e-6);
    }

    @Test
    void noStatAgainstTheRealDamageGivesNoEstimate() {
        assertTrue(RealItemValueService.estimate(Map.of("Ability Haste", 20.0), Map.of("Ability Haste", 20.0), damage()).isEmpty());
        assertTrue(RealItemValueService.estimate(Map.of(Stats.ARMOR, 50.0), Map.of(Stats.ARMOR, 120.0), new RealItemValueService.Damage()).isEmpty());
    }
}
