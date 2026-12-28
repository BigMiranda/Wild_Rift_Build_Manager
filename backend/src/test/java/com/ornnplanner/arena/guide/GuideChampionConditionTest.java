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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 34, part 2: the conditions on champions by name and on groups. They read the same in Java and in the frontend's
 * mirror (guideShape.js), through the fixture this test writes and checks (frontend/test/guia-campeoes.json; {@code
 * -Dguide.write=true} writes it again); the reading explains them ("o adversário de rota é Darius (grupo: …)"); a guide
 * reduced to a draft keeps or drops them like the other draft conditions.
 */
class GuideChampionConditionTest {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final File FIXTURE = new File("../frontend/test/guia-campeoes.json");
    private static final String[] CHAMPS = {"Darius", "Garen", "Soraka", "Aatrox", "Lux", "Yuumi", "Jinx", "Malphite", "Zed", "Ornn"};
    private static final String[] TYPES = {"adversario_campeao", "inimigos_campeao", "aliado_campeao", "grupo", "inimigos_grupo", "aliados_grupo"};

    static Map<String, Guide.Group> groups() {
        Map<String, Guide.Group> out = new LinkedHashMap<>();
        out.put("curas-fortes", group("curas-fortes", "Curas fortes", "o corta-cura rende contra eles", "Soraka", "Aatrox", "Yuumi"));
        out.put("ia-contato-repetitivo-fisico", group("ia-contato-repetitivo-fisico", "contato repetitivo · físico", null, "Darius", "Garen"));
        return out;
    }

    static Guide.Group group(String key, String name, String why, String... champions) {
        Guide.Group g = new Guide.Group();
        g.chave = key;
        g.nome = name;
        g.motivo = why;
        g.campeoes = new ArrayList<>(List.of(champions));
        return g;
    }

    static Guide.Enemy champ(String name) {
        Guide.Enemy e = new Guide.Enemy();
        e.champion = name;
        return e;
    }

    /** Ao vivo: a situation in the user's own words is only for a click; no reading (fights, matches) takes that way. */
    @Test
    void aSituationInTheUsersWordsIsNeverReadAsTrue() {
        Guide.Condition c = new Guide.Condition();
        c.type = "situacao";
        c.value = "ele não vai fazer Liandry";
        assertFalse(Guide.holds(c, new Guide.Context()));
        assertEquals("ele não vai fazer Liandry", Guide.describe(c));
        assertEquals("momento", Guide.subject(c));
        // a hypothesis (a way with no reason yet) is read the same way, and is a question of its own
        c.type = "hipotese";
        c.value = "Coração cedo";
        assertFalse(Guide.holds(c, new Guide.Context()));
        assertEquals("hipótese: Coração cedo", Guide.describe(c));
        assertEquals("hipotese", Guide.subject(c));
    }

    @Test
    void theReadingExplainsAChampionInAGroup() {
        Guide.Context ctx = new Guide.Context();
        ctx.groups = groups();
        ctx.laneOpponent = champ("Darius");
        ctx.enemies.add(ctx.laneOpponent);
        Guide.Condition c = new Guide.Condition();
        c.type = "grupo";
        c.value = "ia-contato-repetitivo-fisico";
        assertTrue(Guide.holds(c, ctx));
        assertEquals("o adversário de rota é Darius (grupo: contato repetitivo · físico)", Guide.explain(c, ctx));
        c.value = "curas-fortes";
        assertFalse(Guide.holds(c, ctx));
        assertNull(Guide.explain(c, ctx));
        // an unknown group holds nobody; no groups known reads false
        c.value = "sumiu";
        assertFalse(Guide.holds(c, ctx));
        ctx.groups = null;
        c.value = "ia-contato-repetitivo-fisico";
        assertFalse(Guide.holds(c, ctx));
        // the user's reason goes with the group's name
        ctx.groups = groups();
        ctx.enemies.add(champ("Soraka"));
        ctx.enemies.add(champ("Aatrox"));
        Guide.Condition two = new Guide.Condition();
        two.type = "inimigos_grupo";
        two.value = "curas-fortes";
        two.count = 2;
        assertEquals("inimigos: Soraka, Aatrox (grupo: Curas fortes — o corta-cura rende contra eles)", Guide.explain(two, ctx));
        // a list of champions by name: any of them
        Guide.Condition names = new Guide.Condition();
        names.type = "adversario_campeao";
        names.value = "Garen, Darius";
        assertTrue(Guide.holds(names, ctx));
        assertEquals("o adversário de rota é Darius", Guide.explain(names, ctx));
    }

    @Test
    void theAllyConditionsWaitWhenTheTeamIsNotKnown() {
        Guide.Context ctx = new Guide.Context();
        assertFalse(Guide.known(ctx).contains("aliado_campeao"));
        assertFalse(Guide.known(ctx).contains("aliados_grupo"));
        assertTrue(Guide.known(ctx).contains("adversario_campeao"));
        assertTrue(Guide.known(ctx).contains("grupo"));
        assertEquals("aliados", Guide.subject(cond("aliado_campeao", "Yuumi", null)));
        assertEquals("adversario", Guide.subject(cond("grupo", "x", null)));
        assertEquals("inimigos", Guide.subject(cond("inimigos_grupo", "x", 2)));
    }

    static Guide.Condition cond(String type, String value, Integer count) {
        Guide.Condition c = new Guide.Condition();
        c.type = type;
        c.value = value;
        c.count = count;
        return c;
    }

    @Test
    @SuppressWarnings("unchecked")
    void javaAndTheFrontendReadTheSame() throws Exception {
        Random rnd = new Random(342);
        List<Map<String, Object>> cases = new ArrayList<>();
        Map<String, Guide.Group> groups = groups();
        for (int i = 0; i < 160; i++) {
            Guide.Context ctx = new Guide.Context();
            ctx.groups = groups;
            List<String> pool = new ArrayList<>(List.of(CHAMPS));
            java.util.Collections.shuffle(pool, rnd);
            for (int k = 0; k < 5; k++) {
                ctx.enemies.add(champ(pool.get(k)));
            }
            int lane = rnd.nextInt(5);
            ctx.laneOpponent = ctx.enemies.get(lane);
            if (rnd.nextInt(4) > 0) {
                ctx.allies = new ArrayList<>();
                for (int k = 5; k < 9; k++) {
                    ctx.allies.add(champ(pool.get(k)));
                }
            }
            String type = TYPES[rnd.nextInt(TYPES.length)];
            String value;
            if (type.endsWith("grupo")) {
                value = rnd.nextInt(6) == 0 ? "sumiu" : new ArrayList<>(groups.keySet()).get(rnd.nextInt(groups.size()));
            } else {
                value = CHAMPS[rnd.nextInt(CHAMPS.length)] + (rnd.nextBoolean() ? "," + CHAMPS[rnd.nextInt(CHAMPS.length)].toLowerCase() : "");
            }
            Guide.Condition c = cond(type, value, rnd.nextInt(3) == 0 ? null : 1 + rnd.nextInt(3));
            Map<String, Object> row = new LinkedHashMap<>();
            Map<String, Object> cx = new LinkedHashMap<>();
            List<Map<String, Object>> enemies = new ArrayList<>();
            ctx.enemies.forEach(e -> enemies.add(Map.of("champion", e.champion)));
            cx.put("enemies", enemies);
            cx.put("laneOpponent", lane);
            if (ctx.allies != null) {
                List<Map<String, Object>> allies = new ArrayList<>();
                ctx.allies.forEach(e -> allies.add(Map.of("champion", e.champion)));
                cx.put("allies", allies);
            }
            row.put("cond", c);
            row.put("ctx", cx);
            row.put("holds", Guide.holds(c, ctx));
            cases.add(row);
        }
        Map<String, Object> groupsOut = new LinkedHashMap<>();
        groups.forEach((k, g) -> groupsOut.put(k, Map.of("campeoes", g.campeoes)));
        if (Boolean.getBoolean("guide.write") || !FIXTURE.exists()) {
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("_", "Rodada 34, parte 2: gerado por GuideChampionConditionTest (-Dguide.write=true); lido por frontend/test/guideChampions.test.mjs");
            doc.put("groups", groupsOut);
            doc.put("cases", cases);
            JSON.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(FIXTURE, doc);
        }
        Map<String, Object> doc = JSON.readValue(FIXTURE, Map.class);
        List<Map<String, Object>> kept = (List<Map<String, Object>>) doc.get("cases");
        assertEquals(cases.size(), kept.size());
        long yes = 0;
        for (int i = 0; i < kept.size(); i++) {
            assertEquals(cases.get(i).get("holds"), kept.get(i).get("holds"), "caso " + i);
            yes += Boolean.TRUE.equals(cases.get(i).get("holds")) ? 1 : 0;
        }
        assertTrue(yes > 20 && yes < kept.size() - 20, "o banco precisa de casos dos dois lados: " + yes);
    }
}
