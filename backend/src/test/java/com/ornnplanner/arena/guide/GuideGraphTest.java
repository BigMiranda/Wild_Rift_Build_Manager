package com.ornnplanner.arena.guide;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 22, part 3: the guide as a branched build. The reconnection on save never changes a reading; the core and the
 * branches; the new conditions. {@code -Dguides.db=data/ornn-planner.db}: every saved guide of a copy of the database
 * reads the same after the reconnection (the migration "sem perda"). Writes the fixture the frontend's mirror checks
 * (frontend/test/guia-forma.json; {@code -Dguide.write=true} writes it again).
 */
class GuideGraphTest {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final File FIXTURE = new File("../frontend/test/guia-forma.json");

    static Guide.Node item(long id) {
        Guide.Node n = new Guide.Node();
        n.decision = "item";
        n.itemId = id;
        return n;
    }

    static Guide.Node cond(String type, String value, List<Guide.Node> then, List<Guide.Node> otherwise) {
        Guide.Node n = new Guide.Node();
        n.kind = "condicao";
        n.cond = new Guide.Condition();
        n.cond.type = type;
        n.cond.value = value;
        n.then = new ArrayList<>(then);
        n.otherwise = new ArrayList<>(otherwise);
        return n;
    }

    /** Each path's purchases, as the reading gives them. */
    static List<String> readings(List<Guide.Node> nodes) {
        List<String> out = new ArrayList<>();
        for (GuideGraph.Walk w : GuideGraph.walks(nodes)) {
            StringBuilder sb = new StringBuilder();
            w.yes.forEach(c -> sb.append(c.type).append('=').append(c.value).append(';'));
            sb.append(" -> ");
            w.steps.forEach(n -> sb.append(n.itemId).append(','));
            out.add(sb.toString());
        }
        out.sort(String::compareTo);
        return out;
    }

    static List<Guide.Node> copy(List<Guide.Node> nodes) {
        return JSON.convertValue(nodes, new TypeReference<List<Guide.Node>>() { });
    }

    /** A random tree in the old format: conditions with branches, items, nested to some depth. */
    static List<Guide.Node> random(Random r, int depth) {
        List<Guide.Node> out = new ArrayList<>();
        int n = 1 + r.nextInt(4);
        for (int i = 0; i < n; i++) {
            if (depth > 0 && r.nextInt(3) == 0) {
                List<Guide.Node> a = random(r, depth - 1);
                List<Guide.Node> b = random(r, depth - 1);
                if (r.nextBoolean()) {       // a common end, the case the reconnection catches
                    long tail = 100 + r.nextInt(5);
                    a.add(item(tail));
                    b.add(item(tail));
                }
                out.add(cond("inimigos_dano", r.nextBoolean() ? "magico" : "fisico", a, b));
            } else {
                out.add(item(1 + r.nextInt(30)));
            }
        }
        return out;
    }

    @Test
    void theReconnectionNeverChangesAReading() {
        Random r = new Random(22);
        for (int t = 0; t < 300; t++) {
            List<Guide.Node> tree = random(r, 3);
            List<String> before = readings(tree);
            List<String> after = readings(Guide.normalize(copy(tree)));
            assertEquals(before, after, "árvore " + t);
        }
    }

    @Test
    void aCommonEndGoesAfterTheCondition() {
        List<Guide.Node> tree = new ArrayList<>(List.of(item(1),
                cond("inimigos_dano", "magico", List.of(item(5), item(3), item(4)), List.of(item(2), item(3), item(4)))));
        List<Guide.Node> n = Guide.normalize(tree);
        assertEquals(4, n.size());
        assertEquals(List.of(5L), List.of(n.get(1).then.get(0).itemId));
        assertEquals(3L, n.get(2).itemId);
        assertEquals(4L, n.get(3).itemId);
    }

    /** A decision of three ways: only what all of them share moves, and it stays one decision. */
    @Test
    void aDecisionOfManyWaysMovesAsAWhole() {
        List<Guide.Node> tree = new ArrayList<>(List.of(cond("inimigos_dano", "magico", List.of(item(1), item(5), item(9)),
                List.of(cond("inimigos_dano", "fisico", List.of(item(1), item(6), item(9)), List.of(item(1), item(6), item(8), item(9)))))));
        List<String> before = readings(tree);
        List<Guide.Node> n = Guide.normalize(copy(tree));
        assertEquals(before, readings(n));
        assertEquals(3, n.size());
        assertEquals(1L, n.get(0).itemId);
        assertEquals(9L, n.get(2).itemId);
        assertEquals(1, n.get(1).otherwise.size(), "the second way is still linked to the first");
        assertEquals(List.of(6L, 8L), List.of(n.get(1).otherwise.get(0).otherwise.get(0).itemId, n.get(1).otherwise.get(0).otherwise.get(1).itemId));
    }

    @Test
    void theCoreAndABranchThatRejoins() {
        // core: 1, 2, 3, 4; "magic damage": 1, 5, 3, 4 (5 instead of 2, back at 3)
        List<Guide.Node> tree = List.of(item(1), cond("inimigos_dano", "magico", List.of(item(5)), List.of(item(2))), item(3), item(4));
        GuideGraph.Shape s = GuideGraph.shape(tree);
        assertEquals(List.of(1L, 2L, 3L, 4L), ids(s.core));
        assertEquals(1, s.branches.size());
        GuideGraph.Branch b = s.branches.get(0);
        assertEquals(1, b.at);
        assertEquals(List.of(5L), ids(b.steps));
        assertEquals(List.of(2L), ids(b.replaced));
        assertEquals(2, b.rejoin);
        assertEquals(List.of(1L, 5L, 3L, 4L), ids(b.path));
        assertTrue(b.when.get(0).contains("mágico"), b.when.toString());
        // the graph: the branch's step between core 0 and core 2, the condition on its first edge
        assertTrue(s.edges.stream().anyMatch(e -> e.from.equals("c0") && e.to.equals("b0_0") && !e.when.isEmpty()));
        assertTrue(s.edges.stream().anyMatch(e -> e.from.equals("b0_0") && e.to.equals("c2")));
    }

    @Test
    void aBranchThatGoesToTheEnd() {
        List<Guide.Node> tree = List.of(item(1), cond("ouro", "atras", List.of(item(7), item(8)), List.of(item(2), item(3))));
        GuideGraph.Branch b = GuideGraph.shape(tree).branches.get(0);
        assertEquals(1, b.at);
        assertNull(b.rejoin);
        assertEquals(List.of(7L, 8L), ids(b.steps));
    }

    @Test
    void theNewConditionsReadTheMatch() {
        Guide.Context ctx = new Guide.Context();
        Guide.Enemy healer = new Guide.Enemy();
        healer.mechanics = List.of("cura", "dano_pct_vida");
        Guide.Enemy tank = new Guide.Enemy();
        tank.mechanics = List.of("linha_de_frente");
        ctx.enemies = List.of(healer, tank);
        ctx.laneOpponent = healer;
        ctx.style = "agressivo";
        ctx.lane = "Barão";
        Guide.Condition c = new Guide.Condition();
        c.type = "inimigos_mecanica";
        c.value = "dano_pct_vida";
        assertTrue(Guide.holds(c, ctx));
        c.count = 2;
        assertTrue(!Guide.holds(c, ctx));
        c.type = "adversario_mecanica";
        c.value = "cura";
        assertTrue(Guide.holds(c, ctx));
        c.type = "estilo";
        c.value = "agressivo";
        assertTrue(Guide.holds(c, ctx));
        c.type = "rota";
        c.value = "Meio";
        assertTrue(!Guide.holds(c, ctx));
    }

    /** The saved guides of a copy of the database read the same after the reconnection (opt-in). */
    @Test
    void savedGuidesReadTheSame() throws Exception {
        String db = System.getProperty("guides.db");
        if (db == null) {
            return;
        }
        int n = 0;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db + "?open_mode=1");
             Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT id, tree FROM build_guide")) {
            while (rs.next()) {
                List<Guide.Node> tree = JSON.readValue(rs.getString("tree"), new TypeReference<List<Guide.Node>>() { });
                assertEquals(readings(tree), readings(Guide.normalize(copy(tree))), "guia " + rs.getLong("id"));
                n++;
            }
        }
        System.out.println("Guias salvas conferidas: " + n);
    }

    /** The fixture the frontend's mirror (src/guideShape.js) checks: random trees and their shapes. */
    @Test
    void writesTheFixtureForTheFrontend() throws Exception {
        Random r = new Random(7);
        List<Map<String, Object>> cases = new ArrayList<>();
        for (int t = 0; t < 40; t++) {
            List<Guide.Node> tree = random(r, 2);
            GuideGraph.Shape s = GuideGraph.shape(tree);
            List<Map<String, Object>> branches = new ArrayList<>();
            for (GuideGraph.Branch b : s.branches) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("at", b.at);
                m.put("rejoin", b.rejoin);
                m.put("steps", ids(b.steps));
                m.put("replaced", ids(b.replaced));
                m.put("weight", Math.round(b.weight * 1e9) / 1e9);
                branches.add(m);
            }
            Map<String, Object> k = new LinkedHashMap<>();
            k.put("tree", tree);
            k.put("core", ids(s.core));
            k.put("branches", branches);
            cases.add(k);
        }
        Map<String, Object> fixture = new LinkedHashMap<>();
        fixture.put("_", "Rodada 22: gerado por GuideGraphTest (-Dguide.write=true); lido por frontend/test/guideShape.test.mjs");
        fixture.put("cases", cases);
        if (Boolean.getBoolean("guide.write") || !FIXTURE.exists()) {
            JSON.writerWithDefaultPrettyPrinter().writeValue(FIXTURE, fixture);
        }
        Map<String, Object> saved = JSON.readValue(FIXTURE, new TypeReference<Map<String, Object>>() { });
        assertEquals(JSON.writeValueAsString(JSON.convertValue(cases, List.class)), JSON.writeValueAsString(saved.get("cases")),
                "o modelo mudou: gere a fixture de novo");
    }

    static List<Long> ids(List<Guide.Node> steps) {
        List<Long> out = new ArrayList<>();
        steps.forEach(n -> out.add(n.itemId));
        return out;
    }
}
