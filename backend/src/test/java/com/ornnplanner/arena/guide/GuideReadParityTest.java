package com.ornnplanner.arena.guide;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 36: a guide read in a match, in the browser ({@code frontend/src/caixa/lerGuia.js}: each condition by
 * {@code guideShape.holds}, the way by {@code guideTree.follow}) takes the decisions {@link Guide#read} takes. Random
 * guides (forks of one subject chained by their "não" side, nested) against random matches; writes the fixture the JS
 * test reads (frontend/test/guia-leitura.json; {@code -Dguide.write=true} writes it again).
 */
class GuideReadParityTest {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final File FIXTURE = new File("../frontend/test/guia-leitura.json");

    private static int ids;

    static List<Guide.Node> tree(Random r, int depth) {
        List<Guide.Node> out = new ArrayList<>();
        int n = 1 + r.nextInt(3);
        for (int i = 0; i < n; i++) {
            if (depth > 0 && r.nextInt(3) == 0) {
                // a fork: one to three ways of the same subject chained by "não", then the default
                Guide.Node first = null;
                Guide.Node last = null;
                Guide.Condition c0 = GuidePreMatchTest.randomCond(r);
                int ways = 1 + r.nextInt(3);
                for (int w = 0; w < ways; w++) {
                    Guide.Node c = new Guide.Node();
                    c.id = "c" + ids++;
                    c.kind = "condicao";
                    c.cond = w == 0 ? c0 : sameType(r, c0.type);
                    c.then.addAll(tree(r, depth - 1));
                    if (first == null) {
                        first = c;
                    } else {
                        last.otherwise.add(c);
                    }
                    last = c;
                }
                last.otherwise.addAll(tree(r, depth - 1));
                out.add(first);
            } else {
                Guide.Node d = GuideGraphTest.item(1 + r.nextInt(400));
                d.id = "d" + ids++;
                out.add(d);
            }
        }
        return out;
    }

    private static Guide.Condition sameType(Random r, String type) {
        for (int k = 0; k < 50; k++) {
            Guide.Condition c = GuidePreMatchTest.randomCond(r);
            if (c.type.equals(type)) {
                return c;
            }
        }
        return GuidePreMatchTest.randomCond(r);
    }

    static List<Map<String, Object>> cases() {
        Random r = new Random(36_3);
        ids = 0;
        List<Map<String, Object>> out = new ArrayList<>();
        for (int k = 0; k < 80; k++) {
            List<Guide.Node> nodes = tree(r, 3);
            Guide.Context ctx = new Guide.Context();
            for (int i = 0; i < 5; i++) {
                ctx.enemies.add(GuidePreMatchTest.randomEnemy(r, i));
            }
            ctx.laneOpponent = ctx.enemies.get(r.nextInt(5));
            if (r.nextInt(4) > 0) {
                ctx.allies = new ArrayList<>();
                for (int i = 5; i < 9; i++) {
                    ctx.allies.add(GuidePreMatchTest.randomEnemy(r, i));
                }
            }
            ctx.purpose = r.nextInt(3) == 0 ? null : r.nextBoolean() ? "controle_e_protecao" : "anti_carregador";
            ctx.style = r.nextBoolean() ? "padrao" : "agressivo";
            ctx.lane = r.nextBoolean() ? "Barão" : "Meio";
            ctx.goldDiff = r.nextInt(3) - 1;
            ctx.minute = r.nextInt(25);
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("nodes", nodes);
            Map<String, Object> cx = new LinkedHashMap<>();
            cx.put("enemies", ctx.enemies);
            cx.put("laneOpponent", ctx.enemies.indexOf(ctx.laneOpponent));
            cx.put("allies", ctx.allies);
            cx.put("purpose", ctx.purpose);
            cx.put("style", ctx.style);
            cx.put("lane", ctx.lane);
            cx.put("goldDiff", ctx.goldDiff);
            cx.put("minute", ctx.minute);
            c.put("ctx", cx);
            List<String> taken = new ArrayList<>();
            Guide.read(nodes, ctx).forEach(n -> taken.add(n.id));
            c.put("taken", taken);
            out.add(c);
        }
        return out;
    }

    @Test
    @SuppressWarnings("unchecked")
    void theFixtureOfTheBrowsersReadingIsCurrent() throws Exception {
        List<Map<String, Object>> cases = cases();
        assertTrue(cases.stream().mapToInt(c -> ((List<?>) c.get("taken")).size()).sum() > 200);
        if (Boolean.getBoolean("guide.write") || !FIXTURE.exists()) {
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("_", "Rodada 36: gerado por GuideReadParityTest (-Dguide.write=true); lido por frontend/test/lerGuia.test.mjs");
            doc.put("cases", cases);
            JSON.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(FIXTURE, doc);
        }
        Map<String, Object> doc = JSON.readValue(FIXTURE, Map.class);
        List<Map<String, Object>> saved = (List<Map<String, Object>>) doc.get("cases");
        assertEquals(cases.size(), saved.size());
        for (int i = 0; i < cases.size(); i++) {
            assertEquals(cases.get(i).get("taken"), saved.get(i).get("taken"), "caso " + i);
        }
    }
}
