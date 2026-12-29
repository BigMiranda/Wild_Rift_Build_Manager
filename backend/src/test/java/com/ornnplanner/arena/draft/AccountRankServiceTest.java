package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The elo per account: the collector's captures into the table, and each match's elo by its account and queue. */
class AccountRankServiceTest {

    @TempDir
    Path root;

    private AccountRankService service() throws Exception {
        JdbcTemplate jdbc = new JdbcTemplate(new SingleConnectionDataSource("jdbc:sqlite::memory:", true));
        String schema = new String(getClass().getResourceAsStream("/schema.sql").readAllBytes(), StandardCharsets.UTF_8);
        int at = schema.indexOf("CREATE TABLE IF NOT EXISTS elo_conta");
        jdbc.execute(schema.substring(at, schema.indexOf(");", at) + 2));
        Path dir = root.resolve("capturas/coletadas/elo");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("elo.json"), "["
                + "{\"coletado_em\": \"2026-12-14T20:55:44\", \"conta\": \"principal\", \"arquivo\": \"a.webp\", \"leitura\": {\"temporada\": \"S23\","
                + " \"ranqueada\": {\"elo\": \"Desafiante\", \"divisao\": null, \"pontos\": 95, \"partidas\": 255, \"vitorias_pct\": 52},"
                + " \"lendaria\": {\"elo\": \"Lenda\", \"divisao\": null, \"pontos\": 4315, \"partidas\": 351, \"vitorias_pct\": 53}}},"
                + "{\"coletado_em\": \"2026-12-14T20:56:07\", \"conta\": \"smurf\", \"arquivo\": \"b.webp\", \"leitura\": {\"temporada\": \"S23\","
                + " \"ranqueada\": {\"elo\": \"Mestre\", \"divisao\": 2, \"pontos\": 15, \"partidas\": 65, \"vitorias_pct\": 73},"
                + " \"lendaria\": {\"elo\": \"elo-1\", \"divisao\": 3, \"pontos\": 1018, \"partidas\": 3, \"vitorias_pct\": 33}}},"
                + "{\"coletado_em\": \"2026-12-15T10:00:00\", \"conta\": \"smurf\", \"arquivo\": \"c.webp\", \"leitura\": {\"temporada\": \"S23\","
                + " \"ranqueada\": {\"elo\": \"Mestre\", \"divisao\": 1, \"pontos\": 3, \"partidas\": 70, \"vitorias_pct\": 72}}}]");
        return new AccountRankService(jdbc, root.toString(), "python");
    }

    @Test
    void capturesComeInOnceAndTheLatestIsCurrent() throws Exception {
        // (the second import after a reread: elo.py reler)
        AccountRankService s = service();
        assertEquals(5, s.importCaptures());
        assertEquals(0, s.importCaptures(), "the captures already in the table stay as they are");
        Path f = root.resolve("capturas/coletadas/elo/elo.json");
        Files.writeString(f, Files.readString(f).replace("\"elo-1\"", "\"Comandante Lendário\""));
        assertEquals(1, s.importCaptures(), "a capture read again takes its new reading");
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> accounts = (Map<String, Map<String, Object>>) s.history().get("contas");
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> smurf = (Map<String, Map<String, Object>>) accounts.get("smurf").get("atual");
        assertEquals("Mestre I", smurf.get("ranqueada").get("rotulo"));
        assertEquals("Comandante Lendário III", smurf.get("lendaria").get("rotulo"));
        assertEquals(List.of(), s.history().get("sem_nome"));
    }

    @Test
    void aMatchTakesTheFirstCaptureAfterItOfItsAccountAndQueue() throws Exception {
        AccountRankService s = service();
        s.importCaptures();
        Map<Long, Map<String, Object>> elo = s.forMatches(List.of(
                Map.of("id", 1L, "tipo", "Ranqueadas", "data_hora", "2026-12-14T19:30", "conta", "smurf"),
                Map.of("id", 2L, "tipo", "Ranqueadas", "data_hora", "2026-12-14T21:30", "conta", "smurf"),
                Map.of("id", 3L, "tipo", "Ranqueadas Lendárias", "data_hora", "2026-12-14T19:00"),
                Map.of("id", 4L, "tipo", "Normal", "data_hora", "2026-12-14T19:00"),
                Map.of("id", 5L, "tipo", "Ranqueadas", "data_hora", "2026-12-16T19:00")));
        assertEquals("Mestre II", elo.get(1L).get("rotulo"));
        assertEquals("Mestre I", elo.get(2L).get("rotulo"), "the capture after it, not the one before");
        assertEquals("Lenda", elo.get(3L).get("rotulo"), "no account = the main one");
        assertNull(elo.get(4L), "a normal match has no elo");
        assertNull(elo.get(5L), "no capture after it yet");
        assertTrue(AccountRankService.queueOf("Ranqueadas Lendárias").equals("lendaria"));
    }

    @Test
    void theStandingGivesTheNewestAccountFirstWithWinsAndLosses() throws Exception {
        AccountRankService s = service();
        s.importCaptures();
        List<Map<String, Object>> all = s.standing();
        assertEquals("smurf", all.get(0).get("conta"));
        assertEquals("principal", all.get(1).get("conta"));
        Map<String, Object> ranked = queue(all.get(0), "ranqueada");
        assertEquals("Mestre I", ranked.get("rotulo"));
        assertEquals(51, ranked.get("vitorias"));   // 70 games at 72%: 51 is the only count that shows 72
        assertEquals(19, ranked.get("derrotas"));
        assertEquals(true, ranked.get("exato"));
        assertEquals(null, queue(all.get(0), "lendaria").get("rotulo"), "a label still to name never shows");
        assertEquals(false, queue(all.get(1), "lendaria").get("exato"), "351 games at 53%: more than one count fits");
    }

    @Test
    void theRateIsCutNotRounded() {
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{6, 6}, AccountRankService.wins(11, 54));
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{80, 81}, AccountRankService.wins(111, 72));
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{5, 5}, AccountRankService.wins(5, 100));
        org.junit.jupiter.api.Assertions.assertNull(AccountRankService.wins(2, 71), "a misread number gives no count");
        org.junit.jupiter.api.Assertions.assertNull(AccountRankService.wins(0, 0));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> queue(Map<String, Object> account, String queue) {
        return ((Map<String, Map<String, Object>>) account.get("filas")).get(queue);
    }
}
