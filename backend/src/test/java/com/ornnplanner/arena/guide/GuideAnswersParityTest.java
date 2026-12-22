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
 * Rodada 38: "Ler numa partida" in the box. The browser answers POST /api/guides/respostas by
 * {@code guideShape.draftAnswers} over the exported champions (GET /api/caixa/inimigos) and groups; it must give the
 * answers {@link GuideService#answers} gives: the same context from the draft, the same conditions left out (no lane
 * opponent, no enemies, no allies, no style, lane, gold or minute told). Random guides against random drafts of twelve
 * champions; writes the fixture the JS test reads (frontend/test/guia-respostas.json; {@code -Dguide.write=true}).
 */
class GuideAnswersParityTest {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final File FIXTURE = new File("../frontend/test/guia-respostas.json");
    private static final String[] MORE = {"grupo", "inimigos_grupo", "aliados_grupo", "adversario_campeao", "inimigos_campeao",
            "aliado_campeao", "inimigos_classe", "adversario_subclasse", "inimigos_subclasse", "inimigos_mecanica",
            "adversario_poder", "inimigos_poder", "aliados_poder", "meu_poder", "se_demorar", "meu_pico"};
    private static final String[] POWER = {"cedo", "sempre", "meio", "fim", "vantagem", "acumulos", "pico_2", "pico_4"};

    private static Guide.Condition cond(Random r) {
        if (r.nextInt(3) > 0) {
            return GuidePreMatchTest.randomCond(r);
        }
        Guide.Condition c = new Guide.Condition();
        c.type = MORE[r.nextInt(MORE.length)];
        c.count = c.type.startsWith("inimigos_") || c.type.startsWith("aliados_") ? 1 + r.nextInt(2) : null;
        switch (c.type) {
            case "grupo": case "inimigos_grupo": case "aliados_grupo":
                c.value = r.nextBoolean() ? "linha" : "magos";
                break;
            case "inimigos_classe":
                c.value = r.nextBoolean() ? "Tanque" : "Atirador";
                break;
            case "adversario_subclasse": case "inimigos_subclasse":
                c.value = r.nextBoolean() ? "Vanguarda" : "Assassino,Especialista";
                break;
            case "inimigos_mecanica":
                c.value = r.nextBoolean() ? "cura,pen_pct" : "projeteis,red_fixa";   // Rodada 39: a mechanic or an attribute
                break;
            case "adversario_poder": case "inimigos_poder": case "aliados_poder": case "meu_poder":
                c.value = POWER[r.nextInt(POWER.length)] + (r.nextBoolean() ? "," + POWER[r.nextInt(POWER.length)] : "");
                break;
            case "se_demorar":
                c.value = List.of("nos", "eles", "parelho").get(r.nextInt(3));
                break;
            case "meu_pico":
                c.number = 13.0;
                c.count = 3;
                break;
            default:
                c.value = "C" + r.nextInt(12) + (r.nextBoolean() ? ",C" + r.nextInt(12) : "");
        }
        return c;
    }

    private static int ids;

    private static List<Guide.Node> tree(Random r, int depth) {
        List<Guide.Node> out = new ArrayList<>();
        int n = 1 + r.nextInt(3);
        for (int i = 0; i < n; i++) {
            if (depth > 0 && r.nextInt(2) == 0) {
                Guide.Node c = new Guide.Node();
                c.id = "c" + ids++;
                c.kind = "condicao";
                c.cond = cond(r);
                c.then.addAll(tree(r, depth - 1));
                c.otherwise.addAll(tree(r, depth - 1));
                out.add(c);
            } else {
                Guide.Node d = GuideGraphTest.item(1 + r.nextInt(400));
                d.id = "d" + ids++;
                out.add(d);
            }
        }
        return out;
    }

    static Map<String, Object> doc() {
        Random r = new Random(38_2);
        ids = 0;
        Map<String, Guide.Enemy> byName = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) {
            Guide.Enemy e = GuidePreMatchTest.randomEnemy(r, i);
            e.attributes = new ArrayList<>(i % 3 == 0 ? List.of("pen_pct") : i % 3 == 1 ? List.of("red_fixa", "dano_fisico") : List.of());
            for (String k : POWER) {
                if (r.nextInt(4) == 0) {
                    e.power.add(k);
                }
            }
            e.late = i == 11 ? null : Math.round(200 * (r.nextDouble() - 0.5)) / 50.0;
            byName.put(e.champion, e);
        }
        Map<String, Guide.Group> groups = new LinkedHashMap<>();
        for (String key : List.of("linha", "magos")) {
            Guide.Group g = new Guide.Group();
            g.chave = key;
            g.nome = key;
            for (int i = 0; i < 12; i++) {
                if (r.nextInt(3) == 0) {
                    g.campeoes.add("C" + i);
                }
            }
            groups.put(key, g);
        }
        List<Map<String, Object>> cases = new ArrayList<>();
        for (int k = 0; k < 80; k++) {
            List<Guide.Node> nodes = tree(r, 3);
            GuideService.DraftContext d = new GuideService.DraftContext();
            List<String> pool = new ArrayList<>(byName.keySet());
            java.util.Collections.shuffle(pool, r);
            int enemies = r.nextInt(6);
            d.inimigos = new ArrayList<>(pool.subList(0, enemies));
            d.adversario = r.nextInt(4) == 0 ? null : enemies > 0 && r.nextBoolean() ? d.inimigos.get(0) : pool.get(6);
            d.aliados = r.nextInt(3) == 0 ? null : new ArrayList<>(pool.subList(7, 7 + r.nextInt(5)));
            d.campeao = r.nextInt(3) == 0 ? null : pool.get(5);
            d.rota = r.nextInt(3) == 0 ? null : r.nextBoolean() ? "BarÃ£o" : "Meio";
            d.estilo = r.nextInt(3) == 0 ? null : r.nextBoolean() ? "padrao" : "agressivo";
            d.proposito = r.nextInt(3) == 0 ? null : r.nextBoolean() ? "controle_e_protecao" : "anti_carregador";
            d.minuto = r.nextInt(3) == 0 ? 0 : r.nextInt(25);
            d.ouro = r.nextInt(3) - 1;
            Guide.Context ctx = GuideService.contextOf(d, byName::get);
            ctx.groups = groups;
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("nodes", nodes);
            c.put("draft", d);
            c.put("answers", GuideService.answers(nodes, ctx, d));
            cases.add(c);
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("_", "Rodada 38: gerado por GuideAnswersParityTest (-Dguide.write=true); lido por frontend/test/guideAnswers.test.mjs");
        doc.put("enemies", new ArrayList<>(byName.values()));
        doc.put("groups", new ArrayList<>(groups.values()));
        doc.put("cases", cases);
        return doc;
    }

    @Test
    @SuppressWarnings("unchecked")
    void theBrowsersAnswersFixtureIsCurrent() throws Exception {
        Map<String, Object> doc = doc();
        List<Map<String, Object>> cases = (List<Map<String, Object>>) doc.get("cases");
        int answered = cases.stream().mapToInt(c -> ((Map<?, ?>) c.get("answers")).size()).sum();
        long yes = cases.stream().flatMap(c -> ((Map<String, Boolean>) c.get("answers")).values().stream()).filter(b -> b).count();
        assertTrue(answered > 150 && yes > 30 && yes < answered - 30, answered + " respostas, " + yes + " sim");
        if (Boolean.getBoolean("guide.write") || !FIXTURE.exists()) {
            JSON.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(FIXTURE, doc);
        }
        Map<String, Object> saved = JSON.readValue(FIXTURE, Map.class);
        List<Map<String, Object>> old = (List<Map<String, Object>>) saved.get("cases");
        assertEquals(cases.size(), old.size());
        for (int i = 0; i < cases.size(); i++) {
            assertEquals(JSON.convertValue(cases.get(i).get("answers"), Map.class), old.get(i).get("answers"), "caso " + i);
        }
    }
}
