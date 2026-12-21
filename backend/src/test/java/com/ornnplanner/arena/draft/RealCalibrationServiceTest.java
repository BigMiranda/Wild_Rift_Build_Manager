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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 24, part 3: a confirmed real match fought as a team fight with the items, runes and spells read, compared with
 * its Dados screen; a hidden build without the real one, or a champion the Arena does not know, leaves its match out; and one player's items swapped one by one.
 */
@SpringBootTest(properties = {"server.port=0"})
class RealCalibrationServiceTest {

    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final List<String> ALLIES = List.of("Ornn", "Garen", "Ahri", "Jinx", "Nami");
    static final List<String> ENEMIES = List.of("Malphite", "Darius", "Lux", "Ashe", "Leona");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("calibracao-real");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    RealCalibrationService calibration;

    @Autowired
    JdbcTemplate jdbc;

    long insert(String folder, String state, boolean won) throws Exception {
        jdbc.update("INSERT INTO partida_importada (pasta, data_hora, tipo, resultado, meu_lado, meu_indice, graficos, created_at, estado, patch) "
                        + "VALUES (?, ?, 'Normal', ?, 'a', 1, ?, '2026-12-04T00:00', ?, '7.3g')", folder, "2026-12-0" + (folder.length() % 9 + 1) + "T20:00",
                won ? "vitoria" : "derrota", "{\"ouro\": {\"pontos\": " + JSON.writeValueAsString(new double[19]) + "}}", state);
        long id = jdbc.queryForObject("SELECT id FROM partida_importada WHERE pasta = ?", Long.class, folder);
        for (int side = 0; side < 2; side++) {
            for (int n = 1; n <= 5; n++) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("geral", Map.of("Dano causado", Map.of("valor", 10000.0 + 3000 * n), "Total de dano sofrido", Map.of("valor", 30000.0 - 4000 * n),
                        "Total de cura e Escudo", Map.of("valor", 2000.0 * n)));
                m.put("exp", Map.of("EXP total", Map.of("valor", 100000.0 + 5000 * n)));
                m.put("equipamento", Map.of(
                        "itens", List.of(Map.of("nome", "Coração de Aço"), Map.of("nome", "Égide de Fogo Solar"), Map.of("nome", "Item que não existe")),
                        "runas", List.of(Map.of("nome", "Aperto dos Mortos-Vivos"), Map.of("nome", "Inabalável"), Map.of("nome", "Ventos Revigorantes"),
                                Map.of("nome", "Crescimento Excessivo"), Map.of("nome", "Brutal")),
                        "feiticos", List.of(Map.of("nome", "Flash"), Map.of("nome", "Teleporte"))));
                jdbc.update("INSERT INTO partida_importada_jogador (partida_id, lado, n, campeao, medidas) VALUES (?, ?, ?, ?, ?)", id,
                        side == 0 ? "a" : "i", n, (side == 0 ? ALLIES : ENEMIES).get(n - 1), JSON.writeValueAsString(m));
            }
        }
        return id;
    }

    @Test
    @SuppressWarnings("unchecked")
    void aConfirmedMatchIsFoughtAndComparedAndAHiddenBuildLeavesItsMatchOut() throws Exception {
        long ok = insert("capturas/coletadas/calibra-1", "confirmada", true);
        long hidden = insert("capturas/coletadas/calibra-22", "confirmada", false);
        jdbc.update("INSERT INTO partida_anotacao (partida_id, dados, updated_at) VALUES (?, ?, '2026-12-04')", hidden,
                "{\"builds\": {\"i2\": {\"caso\": \"vendeu_tudo\"}}}");
        insert("capturas/coletadas/calibra-333", "a_confirmar", true);
        long unknown = insert("capturas/coletadas/calibra-4444", "confirmada", true);
        jdbc.update("UPDATE partida_importada_jogador SET campeao = 'Campeão Inventado' WHERE partida_id = ? AND lado = 'i' AND n = 3", unknown);

        RealCalibrationService.Ready r = calibration.match(ok);
        assertNull(r.skip);
        assertEquals(2, r.players.get(0).items.size());
        assertEquals(List.of("Item que não existe"), r.unknown.subList(0, 1));
        assertEquals("Aperto dos Mortos-Vivos", r.players.get(0).page.keystone);
        assertTrue(r.players.get(4).xpFactor > r.players.get(0).xpFactor);

        Map<String, Object> out = calibration.calibrate(1, null);
        assertEquals(1, out.get("partidas"));
        List<Map<String, Object>> left = (List<Map<String, Object>>) out.get("fora");
        assertEquals(2, left.size());
        assertTrue(left.stream().anyMatch(x -> String.valueOf(x.get("motivo")).contains("i2")));
        assertTrue(left.stream().anyMatch(x -> String.valueOf(x.get("motivo")).contains("Campeão Inventado")));
        Map<String, Object> dano = (Map<String, Object>) ((Map<String, Object>) out.get("parcelas")).get("dano");
        assertEquals(10, dano.get("pares"));
        List<Map<String, Object>> fights = (List<Map<String, Object>>) out.get("lutas");
        assertEquals(10, ((List<Object>) fights.get(0).get("jogadores")).size());
        assertNotNull(fights.get(0).get("vantagem"));
        assertNull(fights.get(0).get("fora_da_luta"));   // every player came back from the fight
        assertEquals(false, out.get("acompanha"));   // one match is not enough to trust the swaps
        assertNotNull(calibration.latest().get("ultimo"));

        // the same fight is the same numbers (the Arena is deterministic)
        Map<String, Object> again = calibration.calibrate(1, null);
        assertEquals(JSON.writeValueAsString(out.get("lutas")), JSON.writeValueAsString(again.get("lutas")));

        Map<String, Object> impact = calibration.impact(ok, "a1", 1);
        assertEquals(2, ((List<Object>) impact.get("itens")).size());
    }

    /** Rodada 25, part 5: B fights earlier with the items bought by then, C adds the early lanes; A is the old fight. */
    @Test
    @SuppressWarnings("unchecked")
    void theVariantsFightEarlierWithTheItemsOfThatMinuteAndTheLanes() throws Exception {
        long id = insert("capturas/coletadas/calibra-666666", "confirmada", true);
        jdbc.update("UPDATE partida_importada_jogador SET medidas = json_set(medidas, '$.equipamento.itens', json(?)) WHERE partida_id = ?",
                JSON.writeValueAsString(List.of(Map.of("nome", "Coração de Aço"), Map.of("nome", "Égide de Fogo Solar"),
                        Map.of("nome", "Botas Galvanizadas de Aço"))), id);
        RealCalibrationService.Ready r = calibration.match(id);
        assertNull(r.skip);
        RealCalibrationService.Player p = r.players.get(0);
        assertEquals(3, p.items.size());
        List<Long> order = calibration.progressionOrder(r, p);
        assertEquals(new java.util.HashSet<>(p.items), new java.util.HashSet<>(order));   // the same items, in some order
        assertEquals(List.of(), calibration.itemsAt(r, p, 0));
        assertEquals(order, calibration.itemsAt(r, p, 1));   // no gold read: the items' own cost, all of them at the end
        List<Long> third = calibration.itemsAt(r, p, 1.0 / 3);
        assertTrue(third.size() < 3 && order.subList(0, third.size()).equals(third), "a prefix of the order: " + third);

        List<List<RealCalibrationService.Player>> lanes = calibration.laneGroups(r);
        assertEquals(List.of(2, 2, 4), lanes.stream().map(List::size).collect(java.util.stream.Collectors.toList()));
        for (List<RealCalibrationService.Player> g : lanes) {
            assertEquals(g.size() / 2, g.stream().filter(x -> x.team == 0).count());
        }

        String before = calibration.variant();
        try {
            calibration.useVariant("A");
            Map<String, Object> a = calibration.calibrate(1, null);
            calibration.useVariant("C");
            assertEquals(4, calibration.stages().size());
            Map<String, Object> c = calibration.calibrate(1, null);
            assertEquals("C", c.get("variante"));
            assertEquals(a.get("partidas"), c.get("partidas"));
            assertTrue(!JSON.writeValueAsString(a.get("lutas")).equals(JSON.writeValueAsString(c.get("lutas"))), "C fights more than A");
        } finally {
            calibration.useVariant(before);
        }
    }

    @Test
    void aSupportWhoseAllyHealsSetEachOtherOffStillFights() throws Exception {
        // a real match (28/11): Cajado Aquafluxo fires on helping an ally, and its AP raised Yuumi's other ally heals,
        // read as its own; the fight overflowed the stack
        long id = insert("capturas/coletadas/calibra-55555", "confirmada", true);
        List<Map<String, String>> yuumi = List.of(Map.of("nome", "Foice da Névoa Negra"), Map.of("nome", "Turíbulo Ardente"),
                Map.of("nome", "Eco Harmônico"), Map.of("nome", "Cajado Aquafluxo"), Map.of("nome", "Bênção de Mikael"), Map.of("nome", "Lucidez Escarlate"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("geral", Map.of("Dano causado", Map.of("valor", 5000.0), "Total de dano sofrido", Map.of("valor", 9000.0),
                "Total de cura e Escudo", Map.of("valor", 15000.0)));
        m.put("exp", Map.of("EXP total", Map.of("valor", 100000.0)));
        m.put("equipamento", Map.of("itens", yuumi, "runas", List.of(Map.of("nome", "Aery"), Map.of("nome", "Faixa de Fluxo de Mana"),
                Map.of("nome", "Transcendência"), Map.of("nome", "Chamuscar"), Map.of("nome", "Revitalizar")), "feiticos", List.of(Map.of("nome", "Curar"), Map.of("nome", "Flash"))));
        jdbc.update("UPDATE partida_importada_jogador SET campeao = 'Yuumi', medidas = ? WHERE partida_id = ? AND lado = 'a' AND n = 5",
                JSON.writeValueAsString(m), id);
        RealCalibrationService.Ready r = calibration.match(id);
        assertNull(r.skip);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            assertNotNull(calibration.fight(r, 1, null, null, pool));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void theUsersCorrectionsReplaceAKindOfTheLoadoutRead() {
        Map<String, Object> read = Map.of("itens", List.of(Map.of("nome", "Coração de Aço")), "runas", List.of(Map.of("nome", "Brutal")),
                "feiticos", List.of(Map.of("nome", "Flash"), Map.of("nome", "Teleporte")));
        assertEquals(read, RealCalibrationService.corrected(read, null));
        Map<String, Object> fixed = RealCalibrationService.corrected(read, Map.of("itens", java.util.Arrays.asList("Égide de Fogo Solar", "", null),
                "runas", java.util.Arrays.asList(null, "Brutal")));
        assertEquals(List.of(Map.of("nome", "Égide de Fogo Solar")), fixed.get("itens"));
        assertEquals(java.util.Arrays.asList(null, Map.of("nome", "Brutal")), fixed.get("runas"));
        assertEquals(read.get("feiticos"), fixed.get("feiticos"));
    }
}
