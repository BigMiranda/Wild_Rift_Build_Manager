package com.ornnplanner.arena.style;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The four shapes, the marks and the peak, from invented fights with the seed's cuts. */
class PowerCurveModelTest {

    private static Map<String, Object> seed() throws Exception {
        try (InputStream in = PowerCurveModelTest.class.getResourceAsStream("/seed/poder_7_3h.yml")) {
            return new Yaml().load(in);
        }
    }

    /** A champion whose margin follows the minute, with the same small wobble as everyone's. */
    private static void add(List<PowerCurveModel.Fight> out, String name, DoubleUnaryOperator margin, double perLead) {
        for (int i = 0; i < 10; i++) {
            double wobble = (i % 2 == 0 ? 0.02 : -0.02);
            for (double m : new double[] {4.5, 8}) {
                out.add(new PowerCurveModel.Fight(name, "Meio", "rota", m, 0, margin.applyAsDouble(m) + wobble, m));
            }
            for (double m : new double[] {5, 9, 13, 17, 21}) {
                out.add(new PowerCurveModel.Fight(name, "Meio", "equipe", m, 0, margin.applyAsDouble(m) + wobble, Math.min(15, m)));
            }
            for (double s : new double[] {-3, 3}) {
                out.add(new PowerCurveModel.Fight(name, "Meio", "equipe", 13, s, margin.applyAsDouble(13) + s * perLead + wobble, 12));
            }
        }
    }

    @Test
    void theCurveGivesTheShapeThePeakAndTheMark() throws Exception {
        List<PowerCurveModel.Fight> fights = new ArrayList<>();
        add(fights, "Cedo", m -> 0.5 - 0.05 * m, 0.02);
        add(fights, "Fim", m -> -0.5 + 0.05 * m, 0.02);
        add(fights, "Meio", m -> m >= 9 && m <= 13 ? 0.5 : 0, 0.02);
        add(fights, "Sempre", m -> 0.3, 0.02);
        add(fights, "Fraco", m -> -0.3, 0.12);
        Map<String, PowerCurveModel.Curve> by = PowerCurveModel.read(fights, seed()).stream().collect(Collectors.toMap(c -> c.champion, c -> c));
        assertEquals("cedo", by.get("Cedo").shape);
        assertEquals("fim", by.get("Fim").shape);
        assertEquals("meio", by.get("Meio").shape);
        assertEquals("sempre", by.get("Sempre").shape);
        assertNull(by.get("Fraco").shape, "abaixo dos colegas o tempo todo: nenhuma das quatro");
        assertEquals(5.0, by.get("Cedo").peakMinute);
        assertEquals(17.0, by.get("Fim").peakMinute, "the first minute near the best one");
        assertEquals(15, by.get("Fim").peakLevel);
        assertNull(by.get("Sempre").peakMinute);
        assertTrue(by.get("Fraco").needsLead);
        assertFalse(by.get("Cedo").needsLead);
        assertEquals("alta", by.get("Fim").sure);
    }
}
