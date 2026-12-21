package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicExporter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 29, part 1: nothing the database keeps of a match is left off its screen. Every column of every table of a
 * match ({@link RealMatchScreenService#TABLES}) is filled, whatever the schema has today, and each must reach the
 * screen's answer with the same value (its JSON parsed); and none of those tables leaves in the public export.
 */
@SpringBootTest(properties = {"server.port=0"})
class RealMatchScreenTest {

    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final List<String> ALLIES = List.of("Ornn", "Garen", "Ahri", "Jinx", "Nami");
    static final List<String> ENEMIES = List.of("Malphite", "Darius", "Lux", "Ashe", "Leona");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("tela-partida");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    RealMatchScreenService screen;

    @Autowired
    JdbcTemplate jdbc;

    /** A whole match: the reader's columns, ten players with every view, the form. */
    long insert(String folder) throws Exception {
        String charts = "{\"ouro\": {\"pontos\": " + JSON.writeValueAsString(new double[19]) + "}, \"exp\": {\"pontos\": [0, 1]}}";
        jdbc.update("INSERT INTO partida_importada (pasta, data_hora, tipo, resultado, meu_lado, meu_indice, graficos, created_at, estado, patch) "
                + "VALUES (?, '2026-12-05T20:00', 'Ranqueadas', 'vitoria', 'a', 1, ?, '2026-12-05T21:00', 'confirmada', '7.3h')", folder, charts);
        long id = jdbc.queryForObject("SELECT id FROM partida_importada WHERE pasta = ?", Long.class, folder);
        for (int side = 0; side < 2; side++) {
            for (int n = 1; n <= 5; n++) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("geral", Map.of("Dano causado", Map.of("valor", 10000.0 + n, "pct", 20.0)));
                m.put("visao", Map.of("Placar de Visão", Map.of("valor", 12.0, "pct", 18.0)));
                m.put("dicas", Map.of("geral", Map.of("Dano causado", Map.of("tipo", "linhas", "linhas", List.of(Map.of("jogador", "i1", "valor", 300.0))))));
                m.put("equipamento", Map.of("itens", List.of(Map.of("nome", "Coração de Aço", "distancia", 0.2)), "runas", List.of(), "feiticos", List.of()));
                jdbc.update("INSERT INTO partida_importada_jogador (partida_id, lado, n, campeao, medidas, confirmado) VALUES (?, ?, ?, ?, ?, 1)", id,
                        side == 0 ? "a" : "i", n, (side == 0 ? ALLIES : ENEMIES).get(n - 1), JSON.writeValueAsString(m));
            }
        }
        jdbc.update("INSERT INTO partida_anotacao (partida_id, dados, updated_at) VALUES (?, ?, '2026-12-06')", id,
                "{\"oponente_rota\": {\"jogador\": \"i1\", \"habilidade\": 4}, \"correcoes\": {\"a2\": {\"itens\": [\"Coração de Aço\"]}}}");
        return id;
    }

    /** Fills every column still empty of the match's rows, by its declared type (a column a later round adds, too). */
    void fillEverything(long id) {
        for (RealMatchScreenService.Table t : RealMatchScreenService.TABLES) {
            for (Map<String, Object> c : jdbc.queryForList("PRAGMA table_info(" + t.name + ")")) {
                String col = String.valueOf(c.get("name"));
                String type = String.valueOf(c.get("type")).toUpperCase();
                Object value = t.json.contains(col) ? "{\"campo_" + col + "\": [1, {\"a\": \"b\"}]}"
                        : type.contains("INT") ? (Object) 7 : type.contains("REAL") ? (Object) 1.5 : "valor de " + col;
                try {
                    jdbc.update("UPDATE " + t.name + " SET " + col + " = ? WHERE " + t.join + " = ? AND " + col + " IS NULL", value, id);
                } catch (RuntimeException e) {
                    // a key column: always filled
                }
            }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyStoredFieldReachesTheScreen() throws Exception {
        long id = insert("capturas/coletadas/tela-1");
        fillEverything(id);
        Map<String, Object> out = screen.screen(id);
        List<String> missing = new ArrayList<>();
        for (RealMatchScreenService.Table t : RealMatchScreenService.TABLES) {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM " + t.name + " WHERE " + t.join + " = ? ORDER BY rowid", id);
            Object shown = out.get(t.key);
            List<Map<String, Object>> got = t.single ? (shown == null ? List.of() : List.of((Map<String, Object>) shown)) : (List<Map<String, Object>>) shown;
            assertEquals(rows.size(), got == null ? 0 : got.size(), t.name + ": every row reaches the screen");
            for (int i = 0; i < rows.size(); i++) {
                for (Map.Entry<String, Object> e : rows.get(i).entrySet()) {
                    Object stored = t.json.contains(e.getKey()) ? JSON.readValue((String) e.getValue(), Object.class) : e.getValue();
                    Object onScreen = got.get(i).get(e.getKey());
                    if (stored == null || !JSON.writeValueAsString(stored).equals(JSON.writeValueAsString(onScreen))) {
                        missing.add(t.name + "." + e.getKey());
                    }
                }
            }
        }
        assertEquals(List.of(), missing, "stored fields not on the screen (or empty after filling)");

        // the inventory names every column of the schema and the JSON keys found
        List<Map<String, Object>> inv = screen.inventory();
        for (RealMatchScreenService.Table t : RealMatchScreenService.TABLES) {
            Map<String, Object> row = inv.stream().filter(x -> t.name.equals(x.get("tabela"))).findFirst().orElseThrow();
            for (Map<String, Object> c : jdbc.queryForList("PRAGMA table_info(" + t.name + ")")) {
                assertTrue(((List<String>) row.get("colunas")).contains(String.valueOf(c.get("name"))), t.name + "." + c.get("name"));
            }
        }
        Map<String, Object> players = (Map<String, Object>) inv.get(1).get("chaves_json");
        assertTrue(String.valueOf(players.get("medidas")).contains("dicas.geral.Dano causado.linhas[].jogador"), String.valueOf(players));

        // what the screen derives: the length by the chart, the form's lane opponent, the player keys
        assertEquals(18, ((Map<String, Object>) out.get("duracao")).get("minutos"));
        assertEquals("i1", ((Map<String, Object>) out.get("adversario_rota")).get("jogador"));
        assertEquals("anotacao", ((Map<String, Object>) out.get("adversario_rota")).get("fonte"));
        assertEquals("a1", out.get("meu"));
        assertEquals("a1", ((List<Map<String, Object>>) out.get("jogadores")).get(0).get("jogador"));
    }

    @Test
    void noTableOfAMatchLeavesInThePublicExport() {
        for (RealMatchScreenService.Table t : RealMatchScreenService.TABLES) {
            assertTrue(PublicExporter.DROPPED.contains(t.name), t.name + " must be dropped by the export");
        }
    }

    @Test
    void theListCarriesTheChampionsAndTheLength() throws Exception {
        long id = insert("capturas/coletadas/tela-22");
        Map<String, Object> row = screen.list().stream().filter(x -> ((Number) x.get("id")).longValue() == id).findFirst().orElseThrow();
        assertEquals("Ornn", ((Map<?, ?>) row.get("campeoes")).get("a1"));
        assertEquals(18, row.get("duracao"));
    }
}
