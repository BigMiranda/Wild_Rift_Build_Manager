package com.ornnplanner.engine;

import com.ornnplanner.arena.style.StyleRatingModel;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 28, part 3: effectiveness, probability, viable and the highlights of a champion's styles (pure). */
class StyleRatingModelTest {

    private static Map<String, Object> seed() throws Exception {
        try (InputStream in = StyleRatingModelTest.class.getResourceAsStream("/seed/perfis_ameaca_7_3h.yml")) {
            return new Yaml().load(in);
        }
    }

    private static List<Double> around(double mean, int n, double spread) {
        List<Double> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(mean + (i % 2 == 0 ? spread : -spread));
        }
        return out;
    }

    private static StyleRatingModel.Input style(String key, double prior, double duels, double team) {
        StyleRatingModel.Input in = new StyleRatingModel.Input();
        in.key = key;
        in.prior = prior;
        in.points.put("duelos", around(duels, 20, 5));
        in.points.put("equipe", around(team, 20, 5));
        return in;
    }

    @Test
    void theIntervalNarrowsWithMoreFights() {
        StyleRatingModel.Part few = StyleRatingModel.part(around(60, 4, 10), 1.96);
        StyleRatingModel.Part many = StyleRatingModel.part(around(60, 40, 10), 1.96);
        assertEquals(60, few.mean, 1e-9);
        assertTrue(many.high - many.low < few.high - few.low);
        StyleRatingModel.Part one = StyleRatingModel.part(List.of(70.0), 1.96);
        assertEquals(70, one.low, 1e-9);
        assertNull(StyleRatingModel.part(List.of(), 1.96));
    }

    @Test
    void weightsRescaleOverTheMeasuredParts() throws Exception {
        StyleRatingModel.Input in = new StyleRatingModel.Input();
        in.key = "s";
        in.prior = 1;
        in.points.put("duelos", List.of(40.0, 40.0));
        List<StyleRatingModel.Rating> r = StyleRatingModel.rate(seed(), List.of(in));
        assertEquals(40, r.get(0).effectiveness.mean, 1e-9);
        assertNull(r.get(0).parts.get("equipe"));
        assertTrue(r.get(0).viable);
    }

    @Test
    void aLikelyWeakStyleIsATrapAndARareStrongOneIsABet() throws Exception {
        StyleRatingModel.Input best = style("melhor", 0.05, 70, 68);
        StyleRatingModel.Input trap = style("armadilha", 0.60, 45, 44);
        StyleRatingModel.Input mid = style("meio", 0.35, 66, 66);
        List<StyleRatingModel.Rating> r = StyleRatingModel.rate(seed(), List.of(best, trap, mid));
        assertEquals("aposta", r.get(0).highlight);
        assertEquals(0, r.get(0).gap, 1e-9);
        assertTrue(r.get(0).why.contains("raro"));
        assertFalse(r.get(1).viable);
        assertEquals("armadilha", r.get(1).highlight);
        assertTrue(r.get(1).why.contains("abaixo do melhor"));
        assertTrue(r.get(2).viable);
        assertNull(r.get(2).highlight);
        double sum = r.stream().mapToDouble(x -> x.probability).sum();
        assertEquals(1, sum, 0.01);
    }

    @Test
    void theIntervalKeepsAClosePoorlyMeasuredStyleViable() throws Exception {
        StyleRatingModel.Input best = style("melhor", 0.5, 70, 70);
        StyleRatingModel.Input wide = new StyleRatingModel.Input();
        wide.key = "largo";
        wide.prior = 0.5;
        wide.points.put("duelos", List.of(30.0, 90.0, 30.0, 70.0));
        List<StyleRatingModel.Rating> r = StyleRatingModel.rate(seed(), List.of(best, wide));
        assertTrue(r.get(1).gap > 6, "below the best by more than the threshold on the mean");
        assertTrue(r.get(1).viable, "but its interval reaches the best's");
    }

    @Test
    void theLeansMoveTheProbability() throws Exception {
        StyleRatingModel.Input a = style("a", 0.5, 60, 60);
        StyleRatingModel.Input b = style("b", 0.5, 60, 60);
        b.laneLean = 3;
        List<StyleRatingModel.Rating> r = StyleRatingModel.rate(seed(), List.of(a, b));
        assertEquals(0.25, r.get(0).probability, 1e-9);
        assertEquals(0.75, r.get(1).probability, 1e-9);
        assertNotNull(r.get(1).effectiveness);
    }
}
