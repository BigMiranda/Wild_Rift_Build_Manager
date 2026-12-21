package com.ornnplanner.arena.guide;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 34, part 4: the qualities of an exit from its fights, its name by the seed's rules, and the part 5 rule that an
 * exit dominated in everything by another (or too close to one kept) does not stay.
 */
class ExitQualitiesTest {

    static ExitQualities.Rules rules() throws Exception {
        return ExitQualities.Rules.of(new GuideSettings(new ClassPathResource("seed/guias_7_3h.yml")).block("qualidades"));
    }

    static List<ExitQualities.Fight> fights(double[] scores, boolean survive) {
        List<ExitQualities.Fight> out = new ArrayList<>();
        String[] opponents = {"A", "B", "C", "D"};
        for (int i = 0; i < scores.length; i++) {
            out.add(ExitQualities.Fight.of(opponents[i % 4], i % 2 == 0 ? "rota" : "equipe", 10, scores[i], survive, 250));
        }
        return out;
    }

    @Test
    void steadyAndSafeReadsAsVersatileAndSafe() throws Exception {
        ExitQualities.Rules r = rules();
        Map<String, Object> q = ExitQualities.of(fights(new double[] {70, 72, 71, 69, 70, 71, 72, 70}, true),
                c -> c.equals("A") || c.equals("B") ? List.of("contato") : List.of("distancia"), r);
        assertTrue(((Number) q.get("versatilidade")).doubleValue() >= 90, q.toString());
        assertTrue(((Number) q.get("seguranca")).doubleValue() >= 60, q.toString());
        assertNull(q.get("dificuldade"), "difficulty waits for Rodada 35");
        double stars = ((Number) q.get("nota_ia")).doubleValue();
        assertTrue(stars >= 0 && stars <= 5 && Math.abs(stars * 10 - Math.round(stars * 10)) < 1e-9, "one decimal, 0 to 5: " + stars);
        Map<?, ?> byProfile = (Map<?, ?>) q.get("por_perfil");
        assertEquals(List.of("contato", "distancia"), new ArrayList<>(byProfile.keySet()));
        String name = ExitQualities.name(q, r);
        assertTrue(name.contains("ersátil") && name.contains("segura"), name);
        assertTrue(Character.isUpperCase(name.charAt(0)), name);
    }

    @Test
    void unevenAndDyingReadsAsOneDimensionalOrRisky() throws Exception {
        ExitQualities.Rules r = rules();
        Map<String, Object> q = ExitQualities.of(fights(new double[] {95, 5, 90, 10, 92, 8, 94, 6}, false), null, r);
        String name = ExitQualities.name(q, r);
        assertTrue(name.toLowerCase().contains("unidimensional") || name.toLowerCase().contains("arriscada"), name + " " + q);
    }

    @Test
    void notesStayBetweenZeroAndFive() throws Exception {
        ExitQualities.Rules r = rules();
        for (double s : new double[] {-50, 0, 33.33, 100, 400}) {
            double stars = ((Number) ExitQualities.of(fights(new double[] {s, s}, true), null, r).get("nota_ia")).doubleValue();
            assertTrue(stars >= 0 && stars <= 5, "stars " + stars + " for " + s);
            assertEquals(stars, Math.round(stars * 10) / 10.0, 1e-12);
        }
    }

    @Test
    void anExitDominatedInEverythingIsDropped() throws Exception {
        Map<String, Object> best = quality(70, 70, 70, 70);
        Map<String, Object> worse = quality(60, 69, 70, 50);
        Map<String, Object> other = quality(50, 90, 40, 80);
        Map<String, Object> twin = quality(71, 71, 69, 70);
        assertTrue(ExitQualities.dominated(worse, best));
        assertFalse(ExitQualities.dominated(other, best));
        assertFalse(ExitQualities.dominated(best, best), "equal is not dominated");
        List<Integer> kept = ExitQualities.keep(List.of(best, worse, other, twin), rules(), 10);
        assertEquals(List.of(0, 2), kept, "the dominated and the twin of a kept one go");
    }

    static Map<String, Object> quality(double e, double v, double s, double c) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("efetividade", e);
        q.put("versatilidade", v);
        q.put("seguranca", s);
        q.put("carregar", c);
        return q;
    }
}
