package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 31, part 0: the calibration's sets (the named test sets, the held ones, the "novas" and the adjustment). */
class CalibrationSetsTest {

    private static RealCalibrationService of(String yaml) {
        return new RealCalibrationService(null, null, null, null, null, null,
                new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void theHeldSetsStayOutOfTheAdjustmentAndTheNewOnesOutOfEverySet() {
        RealCalibrationService s = of("divisao:\n  teste: [1, 2]\n  teste2a: [3, 4]\n  teste2b: [5, 6]\n"
                + "  guardados: [teste2a, teste2b]\n  novas_depois_de: 6\n");
        assertEquals(List.of("ajuste", "teste", "teste2a", "teste2b", "novas", "todas"), s.sets());
        assertTrue(s.inSet(1, "ajuste"), "the old test enters the adjustment");
        assertTrue(s.inSet(1, "teste"));
        assertFalse(s.inSet(3, "ajuste"));
        assertTrue(s.inSet(3, "teste2a"));
        assertFalse(s.inSet(3, "teste2b"));
        assertFalse(s.inSet(5, "ajuste"));
        assertTrue(s.inSet(7, "novas"));
        assertFalse(s.inSet(7, "ajuste"));
        assertFalse(s.inSet(7, "teste2b"));
        assertTrue(s.inSet(7, "todas"));
        assertFalse(s.inSet(2, "novas"));
    }

    @Test
    void withoutHeldSetsTheRodada25TestIsHeldAsBefore() {
        RealCalibrationService s = of("divisao:\n  teste: [1, 2]\n");
        assertEquals(List.of("ajuste", "teste", "todas"), s.sets());
        assertFalse(s.inSet(1, "ajuste"));
        assertTrue(s.inSet(9, "ajuste"));
        assertFalse(s.inSet(9, "teste"));
    }

    @Test
    void theSeedHoldsTheSecondTestHalvesApartAndInOrder() {
        RealCalibrationService s = new RealCalibrationService(null, null, null, null, null, null,
                new ClassPathResource("seed/calibracao_real_7_3h.yml"));
        assertTrue(s.sets().containsAll(List.of("teste2a", "teste2b", "novas")));
        for (long id = 70; id <= 141; id++) {
            assertTrue(s.inSet(id, "teste2a") != s.inSet(id, "teste2b"), "match " + id + " in exactly one half");
            assertFalse(s.inSet(id, "teste2b") && s.inSet(id, "ajuste"), "2b never in the adjustment");
            assertTrue(!s.inSet(id, "teste2a") || s.inSet(id, "ajuste"), "2a is in the adjustment after part 1");
        }
        assertTrue(s.inSet(65, "ajuste"), "the Rodada 25 test is in the adjustment");
        assertTrue(s.inSet(142, "novas"));
    }
}
