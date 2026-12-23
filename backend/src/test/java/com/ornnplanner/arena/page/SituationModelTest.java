package com.ornnplanner.arena.page;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/reconstrucao.md: when a build changes. Synthetic builds only. */
class SituationModelTest {

    /** 200 teams of 2; the measure moves {@code effect} per enemy, and archetype "b" faces more of them and starts higher. */
    private static List<SituationModel.Obs> builds(double effect, double archetypeGap) {
        Random r = new Random(7);
        List<SituationModel.Obs> out = new ArrayList<>();
        for (int t = 0; t < 200; t++) {
            boolean b = t % 2 == 0;
            int n = r.nextInt(3) + (b ? 2 : 0);
            for (int k = 0; k < 2; k++) {
                out.add(new SituationModel.Obs("t" + t, b ? "b" : "a", n, (b ? archetypeGap : 0) + effect * n + 0.2 * r.nextGaussian()));
            }
        }
        return out;
    }

    @Test
    void aRealChangePassesAndTheSameMatchesGiveTheSameReading() {
        SituationModel.Reading r = SituationModel.read("x", builds(0.1, 0), 300, 2.5, 100);
        assertTrue(r.holds, "z " + r.z);
        assertEquals(0.1, r.slope, 0.03);
        assertEquals(r.z, SituationModel.read("x", builds(0.1, 0), 300, 2.5, 100).z);
        assertEquals(400, r.points.stream().mapToInt(p -> p.builds).sum());
    }

    @Test
    void anArchetypeThatOnlyMeetsMoreOfThemIsNoChange() {
        SituationModel.Reading r = SituationModel.read("x", builds(0, 1), 300, 2.5, 100);
        assertFalse(r.holds, "the gap is between archetypes, not a change: z " + r.z);
    }

    @Test
    void tooFewBuildsNeverHold() {
        assertFalse(SituationModel.read("x", builds(0.1, 0).subList(0, 60), 300, 2.5, 100).holds);
    }

    @Test
    void theSwapTakesTheBootsAndTheLastItemOutsideTheCore() {
        Set<String> mr = Set.of("manto", "mercurio", "veu");
        Set<String> armor = Set.of("espinhos", "randuin", "galvanizadas", "congelado");
        List<SituationModel.Swap> s = SituationModel.swaps(List.of("espinhos", "aco", "galvanizadas", "randuin", "congelado"), List.of("espinhos", "aco"),
                List.of("espinhos", "capa", "veu", "manto", "mercurio"), mr::contains, armor::contains,
                Set.of("galvanizadas", "mercurio"), Set.of("capa"), Map.of("veu", List.of("g"), "aco", List.of("g")));
        assertEquals(2, s.size());
        assertEquals("galvanizadas>mercurio", s.get(0).out + ">" + s.get(0).in);
        assertEquals("congelado>manto", s.get(1).out + ">" + s.get(1).in, "the last armor item outside the core; veu clashes with aco");
    }

    @Test
    void withNothingOnTheLaneThePageInventsNoItem() {
        assertTrue(SituationModel.swaps(List.of("a", "b", "c"), List.of("a"), List.of("a", "b", "c"), "z"::equals, i -> true,
                Set.of(), Set.of(), Map.of()).isEmpty());
    }
}
