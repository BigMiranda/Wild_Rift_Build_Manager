package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 25, part 3: the calibration's damage by type (Arena against the tooltip) and who hit whom. */
class DamageTypesTest {

    private static Map<String, Double> split(double fisico, double magico, double verdadeiro) {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("fisico", fisico);
        m.put("magico", magico);
        m.put("verdadeiro", verdadeiro);
        return m;
    }

    @Test
    void sharesInPercent() {
        assertEquals(Map.of("fisico", 75.0, "magico", 25.0, "verdadeiro", 0.0), RealCalibrationService.percent(split(300, 100, 0)));
        assertTrue(RealCalibrationService.percent(split(0, 0, 0)).isEmpty());
    }

    @Test
    void theWorstSplitComesFirst() {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"Mago", split(0, 100, 0), split(0, 90, 10)});     // 10 apart
        rows.add(new Object[] {"Atirador", split(100, 0, 0), split(0, 100, 0)}); // nothing in common
        rows.add(new Object[] {"Atirador", split(100, 0, 0), split(100, 0, 0)}); // the same
        rows.add(new Object[] {"Sem dica", split(100, 0, 0), new LinkedHashMap<String, Double>()});
        Map<String, Object> out = RealCalibrationService.damageTypes(rows, 10);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> worst = (List<Map<String, Object>>) out.get("piores");
        assertEquals(2, worst.size());
        assertEquals("Atirador", worst.get(0).get("campeao"));
        assertEquals(50.0, worst.get(0).get("distancia"));
        assertEquals(2, worst.get(0).get("vezes"));
        assertEquals(10.0, worst.get(1).get("distancia"));
        assertEquals(36.7, out.get("distancia_media"));
    }

    @Test
    void whoHitsWhomIsASpearman() {
        List<double[]> pairs = List.of(new double[] {10, 5}, new double[] {20, 15}, new double[] {70, 80});
        assertEquals(1.0, RealCalibrationService.whoHitsWhom(pairs).get("spearman"));
        assertNull(RealCalibrationService.whoHitsWhom(List.of()).get("spearman"));
    }
}
