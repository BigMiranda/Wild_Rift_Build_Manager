package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 29, part 2: the user's path of a real match's player. Saving one whose end is not the build read is refused
 * (saying what differs), the same end in another order is accepted; correcting the reading is marked "corrigido pelo
 * usuário" and never changes the details; the calibration fights with the user's order and minutes.
 */
@SpringBootTest(properties = {"server.port=0"})
class UserPathTest {

    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final List<String> ALLIES = List.of("Ornn", "Garen", "Ahri", "Jinx", "Nami");
    static final List<String> ENEMIES = List.of("Malphite", "Darius", "Lux", "Ashe", "Leona");
    static final List<String> READ = List.of("Coração de Aço", "Égide de Fogo Solar", "Botas Galvanizadas de Aço");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("caminho-usuario");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    UserPathService paths;

    @Autowired
    RealMatchScreenService screen;

    @Autowired
    ImportedMatchService matches;

    @Autowired
    RealCalibrationService calibration;

    @Autowired
    JdbcTemplate jdbc;

    static long insert(JdbcTemplate jdbc, String folder) throws Exception {
        return insert(jdbc, folder, ENEMIES);
    }

    /** The same match against other enemies (Rodada 29, part 8: opponents of other profiles). */
    static long insert(JdbcTemplate jdbc, String folder, List<String> enemies) throws Exception {
        jdbc.update("INSERT INTO partida_importada (pasta, data_hora, tipo, resultado, meu_lado, meu_indice, graficos, created_at, estado, patch) "
                        + "VALUES (?, '2026-12-05T20:00', 'Ranqueadas', 'vitoria', 'a', 1, ?, '2026-12-05T21:00', 'confirmada', '7.3h')", folder,
                "{\"ouro\": {\"pontos\": " + JSON.writeValueAsString(new double[21]) + "}}");
        long id = jdbc.queryForObject("SELECT id FROM partida_importada WHERE pasta = ?", Long.class, folder);
        for (int side = 0; side < 2; side++) {
            for (int n = 1; n <= 5; n++) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("geral", Map.of("Dano causado", Map.of("valor", 10000.0 + n), "Total de dano sofrido", Map.of("valor", 20000.0 - n),
                        "Total de cura e Escudo", Map.of("valor", 1000.0 * n), "Total de ouro", Map.of("valor", 10500.0)));
                m.put("exp", Map.of("EXP total", Map.of("valor", 100000.0)));
                List<Map<String, Object>> items = new ArrayList<>();
                READ.forEach(x -> items.add(Map.of("nome", x)));
                m.put("equipamento", Map.of("itens", items,
                        "runas", List.of(Map.of("nome", "Aperto dos Mortos-Vivos"), Map.of("nome", "Inabalável"), Map.of("nome", "Ventos Revigorantes"),
                                Map.of("nome", "Crescimento Excessivo"), Map.of("nome", "Brutal")),
                        "feiticos", List.of(Map.of("nome", "Flash"), Map.of("nome", "Teleporte"))));
                jdbc.update("INSERT INTO partida_importada_jogador (partida_id, lado, n, campeao, medidas, confirmado) VALUES (?, ?, ?, ?, ?, 1)", id,
                        side == 0 ? "a" : "i", n, (side == 0 ? ALLIES : enemies).get(n - 1), JSON.writeValueAsString(m));
            }
        }
        return id;
    }

    static Map<String, Object> path(List<String> names, List<Double> minutes) {
        List<Map<String, Object>> steps = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("nome", names.get(i));
            s.put("minuto", minutes == null ? null : minutes.get(i));
            steps.add(s);
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("itens", steps);
        return p;
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDifferentFinalItemIsRefusedAndTheSameEndInAnotherOrderIsAccepted() throws Exception {
        long id = insert(jdbc, "capturas/coletadas/caminho-1");
        UserPathService.Mismatch refused = assertThrows(UserPathService.Mismatch.class,
                () -> paths.save(id, "a1", path(List.of("Coração de Aço", "Presságio de Randuin", "Botas Galvanizadas de Aço"), null)));
        assertTrue(refused.getMessage().contains("faltam Égide de Fogo Solar"), refused.getMessage());
        assertTrue(refused.getMessage().contains("sobram Presságio de Randuin"), refused.getMessage());
        assertEquals(null, paths.find(id, "a1"), "nothing saved");

        Map<String, Object> wrongRunes = path(List.of("Égide de Fogo Solar", "Botas Galvanizadas de Aço", "Coração de Aço"), null);
        wrongRunes.put("runas", List.of("Conquistador", "Inabalável", "Ventos Revigorantes", "Crescimento Excessivo", "Brutal"));
        assertThrows(UserPathService.Mismatch.class, () -> paths.save(id, "a1", wrongRunes));

        // a component outside the item's recipe is refused; one inside it is kept
        Map<String, Object> withParts = path(List.of("Botas Galvanizadas de Aço", "Coração de Aço", "Égide de Fogo Solar"), List.of(4.0, 9.5, 16.0));
        ((List<Map<String, Object>>) withParts.get("itens")).get(1).put("componentes", List.of("Cinto do Gigante"));
        Map<String, Object> saved = paths.save(id, "a1", withParts);
        assertEquals("usuario", saved.get("autor"));
        assertEquals("7.3h", saved.get("patch"));
        Map<String, Object> stored = (Map<String, Object>) saved.get("caminho");
        assertEquals("Botas Galvanizadas de Aço", ((List<Map<String, Object>>) stored.get("itens")).get(0).get("nome"));
        assertEquals(List.of("Flash", "Teleporte"), stored.get("feiticos"), "the read spells fill a path without them");
        Map<String, Object> badPart = path(List.of("Botas Galvanizadas de Aço", "Coração de Aço", "Égide de Fogo Solar"), null);
        ((List<Map<String, Object>>) badPart.get("itens")).get(1).put("componentes", List.of("Égide de Fogo Solar"));
        assertThrows(IllegalArgumentException.class, () -> paths.save(id, "a1", badPart));
        Map<String, Object> back = path(List.of("Botas Galvanizadas de Aço", "Coração de Aço", "Égide de Fogo Solar"), List.of(9.0, 4.0, 16.0));
        assertThrows(IllegalArgumentException.class, () -> paths.save(id, "a1", back), "minutes never go back");

        Map<String, Object> out = screen.screen(id);
        assertEquals(1, ((List<Object>) out.get("detalhes")).size());
        assertTrue((Boolean) ((Map<String, Object>) ((Map<String, Object>) out.get("caminhos")).get("a1")).get("termina_na_lida"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void correctingTheReadingIsMarkedAndNeverTouchesTheDetails() throws Exception {
        long id = insert(jdbc, "capturas/coletadas/caminho-22");
        Map<String, Object> saved = paths.save(id, "a2", path(READ, List.of(8.0, 15.0, 20.0)));
        Object before = JSON.writeValueAsString(saved.get("caminho"));

        Map<String, Object> gear = (Map<String, Object>) ((Map<String, Object>) screen.screen(id).get("equipamento")).get("a2");
        assertEquals(false, ((Map<String, Object>) gear.get("corrigido")).get("itens"), "read, not corrected");

        matches.saveAnnotation(id, Map.of("correcoes", Map.of("a2", Map.of("itens", List.of("Coração de Aço", "Presságio de Randuin", "Botas Galvanizadas de Aço")))));
        Map<String, Object> out = screen.screen(id);
        gear = (Map<String, Object>) ((Map<String, Object>) out.get("equipamento")).get("a2");
        assertEquals(true, ((Map<String, Object>) gear.get("corrigido")).get("itens"), "corrigido pelo usuário");
        assertEquals(List.of("Coração de Aço", "Presságio de Randuin", "Botas Galvanizadas de Aço"), gear.get("itens"));
        assertEquals(before, JSON.writeValueAsString(paths.find(id, "a2").get("caminho")), "the details are as saved");
        Map<String, Object> row = (Map<String, Object>) ((Map<String, Object>) out.get("caminhos")).get("a2");
        assertFalse((Boolean) row.get("termina_na_lida"), "the reading moved: the path no longer ends in it");
        // and a new path must end in the corrected build
        assertNotNull(paths.save(id, "a2", path(List.of("Presságio de Randuin", "Coração de Aço", "Botas Galvanizadas de Aço"), null)));
    }

    @Test
    void theCalibrationFightsWithTheUsersOrderAndMinutes() throws Exception {
        long id = insert(jdbc, "capturas/coletadas/caminho-333");
        Map<String, Object> suggestion = paths.suggest(id, "a1");
        assertNotNull(suggestion.get("caminho"));

        paths.save(id, "a1", path(List.of("Égide de Fogo Solar", "Botas Galvanizadas de Aço", "Coração de Aço"), List.of(6.0, 9.0, 17.0)));
        RealCalibrationService.Ready r = calibration.match(id);
        RealCalibrationService.Player p = r.players.get(0);
        assertEquals("usuario", p.pathSource);
        assertEquals("estimativa", r.players.get(1).pathSource);
        List<String> order = new ArrayList<>();
        for (Long x : calibration.progressionOrder(r, p)) {
            order.add(p.itemNames.get(p.items.indexOf(x)));
        }
        assertEquals(List.of("Égide de Fogo Solar", "Botas Galvanizadas de Aço", "Coração de Aço"), order);
        // minute 10 of a 20-minute match: the two items closed by then, by the user's minutes
        assertEquals(2, calibration.itemsAt(r, p, 0.5).size());
    }
}
