package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Rodada 25, part 6: where the simulation still errs (the measures not above their best baseline, and the class most off). */
class CalibrationVerdictTest {

    private static Map<String, Object> measure(double rho, String best, double baseRho, double lo, double hi) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("simulado", Map.of("spearman", rho));
        m.put(best, Map.of("spearman", baseRho));
        m.put("melhor_linha", best);
        m.put("diferenca_ic", new double[] {lo, hi});
        return m;
    }

    @Test
    void onlyTheMeasuresNotAboveTheirBaselineWithTheClassMostOff() {
        Map<String, Object> ruler = new LinkedHashMap<>();
        ruler.put("dano", measure(0.47, "ouro", 0.68, -0.3, -0.1));
        ruler.put("sofrido", measure(0.70, "classe", 0.56, 0.02, 0.2));   // above by the whole interval: not listed
        ruler.put("cura", measure(0.43, "classe", 0.54, -0.2, 0.01));
        Map<String, Object> shares = Map.of(
                "dano", Map.of("vies_por_classe", Map.of("Mago", Map.of("vies", 1.1), "Especialista", Map.of("vies", -7.2))),
                "cura", Map.of("vies_por_classe", Map.of("Controlador", Map.of("vies", -17.2), "Tanque", Map.of("vies", 10.6))));
        List<Map<String, Object>> errs = RealCalibrationService.whereItErrs(ruler, shares);
        assertEquals(2, errs.size());
        assertEquals("dano", errs.get(0).get("medida"));
        assertEquals("ouro", errs.get(0).get("linha"));
        assertEquals("Especialista", errs.get(0).get("classe"));
        assertEquals(-7.2, (double) errs.get(0).get("vies"), 1e-9);
        assertEquals("cura", errs.get(1).get("medida"));
        assertEquals("Controlador", errs.get(1).get("classe"));
    }
}
