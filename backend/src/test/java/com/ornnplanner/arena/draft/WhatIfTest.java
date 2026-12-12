package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 29, part 4: "e se" on a real match. A variant equal to the real build gives a zero difference on the same seeds;
 * two players changed run three simulations per seed (together and each alone); a variant becomes the user's details
 * only when it changes nothing but the order.
 */
@SpringBootTest(properties = {"server.port=0"})
class WhatIfTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("e-se");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    WhatIfService whatIf;

    @Autowired
    ImportedMatchService matches;

    @Autowired
    UserPathService paths;

    @Autowired
    JdbcTemplate jdbc;

    Map<String, Object> finished(long sid) throws InterruptedException {
        for (int i = 0; i < 600; i++) {
            Map<String, Object> r = whatIf.row(sid);
            if (!"rodando".equals(r.get("estado"))) {
                return r;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("a simulação não terminou");
    }

    static WhatIfService.Request duel(int seeds) {
        WhatIfService.Request q = new WhatIfService.Request();
        q.modo = "duelo";
        q.sementes = seeds;
        q.minutos = List.of(12.0);
        return q;
    }

    @Test
    @SuppressWarnings("unchecked")
    void aVariantEqualToTheRealBuildGivesZeroOnTheSameSeeds() throws Exception {
        long id = UserPathTest.insert(jdbc, "capturas/coletadas/e-se-1");
        matches.saveAnnotation(id, Map.of("oponente_rota", Map.of("jogador", "i2")));
        WhatIfService.Request q = duel(2);
        WhatIfService.Change same = new WhatIfService.Change();
        same.itens = UserPathTest.READ;
        same.feiticos = List.of("Flash", "Teleporte");
        q.variantes.put("a1", same);
        Map<String, Object> row = finished(((Number) whatIf.start(id, q).get("id")).longValue());
        assertEquals("pronta", row.get("estado"), String.valueOf(row.get("erro")));
        Map<String, Object> res = (Map<String, Object>) row.get("resultado");
        List<Map<String, Object>> scenarios = (List<Map<String, Object>>) res.get("cenarios");
        assertEquals(List.of("real", "juntos"), scenarios.stream().map(s -> s.get("chave")).collect(java.util.stream.Collectors.toList()));
        Map<String, Map<String, Object>> delta = (Map<String, Map<String, Object>>) scenarios.get(1).get("delta");
        assertTrue(delta.containsKey("a1.dano") && delta.containsKey("lado.vitoria"), delta.keySet().toString());
        for (Map.Entry<String, Map<String, Object>> e : delta.entrySet()) {
            assertEquals(0.0, ((Number) e.getValue().get("media")).doubleValue(), 1e-9, e.getKey());
            assertEquals(2, e.getValue().get("n"), e.getKey());
        }
        assertNotNull(((Map<String, Object>) res.get("real")).get("a1.dano"), "the real numbers alongside");
        assertTrue(String.valueOf(res.get("aviso")).contains("não é comparação de variantes"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void twoChangedPlayersRunThreeSimulationsPerSeed() throws Exception {
        long id = UserPathTest.insert(jdbc, "capturas/coletadas/e-se-22");
        matches.saveAnnotation(id, Map.of("oponente_rota", Map.of("jogador", "i2")));
        WhatIfService.Request q = duel(2);
        WhatIfService.Change boots = new WhatIfService.Change();
        boots.itens = List.of("Coração de Aço", "Égide de Fogo Solar", "Botas Ionianas da Lucidez");
        WhatIfService.Change spells = new WhatIfService.Change();
        spells.feiticos = List.of("Flash", "Incendiar");
        q.variantes.put("a1", boots);
        q.variantes.put("i2", spells);
        assertEquals(3, WhatIfService.simsPerSeed(q));
        Map<String, Object> started = whatIf.start(id, q);
        assertEquals(8, started.get("total"), "(3 variants + the real builds) x 2 seeds");
        Map<String, Object> row = finished(((Number) started.get("id")).longValue());
        assertEquals("pronta", row.get("estado"), String.valueOf(row.get("erro")));
        List<Map<String, Object>> scenarios = (List<Map<String, Object>>) ((Map<String, Object>) row.get("resultado")).get("cenarios");
        assertEquals(List.of("real", "juntos", "so:a1", "so:i2"), scenarios.stream().map(s -> s.get("chave")).collect(java.util.stream.Collectors.toList()));
        Map<String, Object> changes = (Map<String, Object>) ((Map<String, Object>) row.get("resultado")).get("mudancas");
        assertEquals(List.of("Coração de Aço", "Égide de Fogo Solar", "Botas Ionianas da Lucidez"), ((Map<String, Object>) changes.get("a1")).get("itens"));
        // a second run reuses the real builds' simulations: only the variants are left to run
        Map<String, Object> estimate = whatIf.estimate(id, q);
        assertEquals(6, estimate.get("simulacoes"), "the real builds' 2 seeds are cached");
        assertEquals(1, whatIf.list(id).size());
        whatIf.rename(((Number) started.get("id")).longValue(), "Botas de MR");
        assertEquals("Botas de MR", whatIf.list(id).get(0).get("nome"));
    }

    @Test
    void onlyAnOrderVariantBecomesTheUsersDetails() throws Exception {
        long id = UserPathTest.insert(jdbc, "capturas/coletadas/e-se-333");
        matches.saveAnnotation(id, Map.of("oponente_rota", Map.of("jogador", "i2")));
        WhatIfService.Request q = duel(1);
        WhatIfService.Change order = new WhatIfService.Change();
        order.ordem = List.of("Botas Galvanizadas de Aço", "Égide de Fogo Solar", "Coração de Aço");
        q.variantes.put("a1", order);
        WhatIfService.Change other = new WhatIfService.Change();
        other.itens = List.of("Coração de Aço", "Presságio de Randuin", "Botas Galvanizadas de Aço");
        q.variantes.put("a2", other);
        long sid = ((Number) whatIf.start(id, q).get("id")).longValue();
        finished(sid);
        Map<String, Object> saved = whatIf.asPath(sid, "a1");
        assertEquals("usuario", saved.get("autor"));
        assertThrows(IllegalArgumentException.class, () -> whatIf.asPath(sid, "a2"), "items changed: not the build read");

        WhatIfService.Change wrong = new WhatIfService.Change();
        wrong.ordem = List.of("Coração de Aço");
        WhatIfService.Request bad = duel(1);
        bad.variantes.put("a1", wrong);
        assertThrows(IllegalArgumentException.class, () -> whatIf.start(id, bad), "an order of other items is refused");
    }
}
