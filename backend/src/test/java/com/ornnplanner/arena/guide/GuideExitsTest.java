package com.ornnplanner.arena.guide;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 34, part 1: a guide's exits. An old guide (no exits, no "saida" leaves) reads exactly as before and shows each
 * path as an exit; the leaves give the exits of the path taken; the stars stay between 0.0 and 5.0 with one decimal.
 */
class GuideExitsTest {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** A guide saved before Rodada 34: two items, then "2 or more magic enemies?" with a third item each way. */
    private static final String OLD = "[{\"kind\":\"decisao\",\"decision\":\"item\",\"itemId\":1},{\"kind\":\"decisao\",\"itemId\":2},"
            + "{\"kind\":\"condicao\",\"cond\":{\"type\":\"inimigos_dano\",\"value\":\"magico\",\"count\":2},"
            + "\"then\":[{\"kind\":\"decisao\",\"itemId\":3}],\"otherwise\":[{\"kind\":\"decisao\",\"itemId\":4}]}]";

    private static Guide.Context magic(int n) {
        Guide.Context ctx = new Guide.Context();
        for (int i = 0; i < 5; i++) {
            Guide.Enemy e = new Guide.Enemy();
            e.champion = "E" + i;
            e.damage = i < n ? "magico" : "fisico";
            ctx.enemies.add(e);
        }
        return ctx;
    }

    private static List<Long> items(List<Guide.Node> path) {
        List<Long> out = new ArrayList<>();
        path.forEach(n -> {
            if (n.itemId != null) {
                out.add(n.itemId);
            }
        });
        return out;
    }

    @Test
    void anOldGuideReadsAsBeforeAndShowsEachPathAsAnExit() throws Exception {
        List<Guide.Node> nodes = JSON.readValue(OLD, new TypeReference<List<Guide.Node>>() { });
        assertEquals(List.of(1L, 2L, 3L), items(Guide.read(nodes, magic(3))));
        assertEquals(List.of(1L, 2L, 4L), items(Guide.read(nodes, magic(1))));
        // the exits of a guide with none of its own: its paths, with no note
        List<Guide.Exit> derived = Guide.derivedExits(nodes);
        assertEquals(2, derived.size());
        derived.forEach(e -> {
            assertTrue(e.derivada);
            assertNull(e.notaIa);
            assertNull(e.notaUsuario);
        });
        List<Guide.Exit> on = Guide.exitsOn(nodes, List.of(), magic(3));
        assertEquals(1, on.size());
        assertEquals(List.of(1L, 2L, 3L), on.get(0).itens);
        assertTrue(on.get(0).nome.contains("magico") || on.get(0).nome.contains("mágico"), on.get(0).nome);
    }

    @Test
    void theLeavesOfThePathGiveItsExits() throws Exception {
        String tree = OLD.replace("{\"kind\":\"decisao\",\"itemId\":3}", "{\"kind\":\"decisao\",\"itemId\":3},{\"kind\":\"decisao\",\"decision\":\"saida\",\"exit\":\"a\"},"
                + "{\"kind\":\"decisao\",\"decision\":\"saida\",\"exit\":\"b\"}")
                .replace("{\"kind\":\"decisao\",\"itemId\":4}", "{\"kind\":\"decisao\",\"itemId\":4},{\"kind\":\"decisao\",\"decision\":\"saida\",\"exit\":\"c\"},"
                        + "{\"kind\":\"decisao\",\"decision\":\"saida\",\"exit\":\"sumiu\"}");
        List<Guide.Node> nodes = JSON.readValue(tree, new TypeReference<List<Guide.Node>>() { });
        List<Guide.Exit> exits = new ArrayList<>();
        for (String id : List.of("a", "b", "c")) {
            Guide.Exit e = new Guide.Exit();
            e.id = id;
            e.nome = id.toUpperCase();
            exits.add(e);
        }
        assertEquals(List.of("a", "b"), ids(Guide.exitsOn(nodes, exits, magic(2))));
        assertEquals(List.of("c"), ids(Guide.exitsOn(nodes, exits, magic(0))));   // an id with no exit is skipped
        // the leaves are no purchases: the build read is the same as without them
        assertEquals(List.of(1L, 2L, 3L), items(Guide.read(nodes, magic(2))));
    }

    private static List<String> ids(List<Guide.Exit> exits) {
        List<String> out = new ArrayList<>();
        exits.forEach(e -> out.add(e.id));
        return out;
    }

    @Test
    void theStarsStayBetweenZeroAndFiveWithOneDecimal() throws Exception {
        GuideStars.Ruler r = new GuideSettings(new ClassPathResource("seed/guias_7_3h.yml")).ruler;
        Random rnd = new Random(34);
        for (int i = 0; i < 2000; i++) {
            double points = rnd.nextGaussian() * 400;
            for (Double s : new Double[] {GuideStars.stars(points, r), GuideStars.clamp(points / 20)}) {
                assertTrue(s >= 0 && s <= 5, "fora de 0 a 5: " + s);
                assertEquals(Math.round(s * 10) / 10.0, s, 1e-12, "mais de uma casa: " + s);
            }
        }
        assertEquals(0.0, GuideStars.stars(r.zero, r));
        assertEquals(5.0, GuideStars.stars(r.five, r));
        assertNull(GuideStars.clamp(null));
        assertNull(GuideStars.clamp(Double.NaN));
    }

    @Test
    void theRulesGiveThePlanOfTheMinute() {
        Guide.Rule early = new Guide.Rule();
        early.plano = "trocar_recuar";
        early.ateMinuto = 6.0;
        Guide.Rule late = new Guide.Rule();
        late.plano = "punir_recurso";
        late.deMinuto = 6.0;
        List<Guide.Rule> rules = List.of(early, late);
        assertEquals("trocar_recuar", Guide.planAt(rules, 3));
        assertEquals("punir_recurso", Guide.planAt(rules, 6));
        assertEquals("punir_recurso", Guide.planAt(rules, 15));
        assertNull(Guide.planAt(List.of(), 3));
    }
}
