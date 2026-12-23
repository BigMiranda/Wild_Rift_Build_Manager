package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 22/12/2026: matches collected from colleagues who gave permission. Two people's matches of the same minute are two
 * records unless the ten golds say it is one; the user's own side of a shared match is the one kept; what speaks of
 * "the user" never reads a colleague's; the configuration keeps their links; and everything of one can be erased.
 */
@SpringBootTest(properties = {"server.port=0"})
class ColleagueMatchesTest {

    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final int[] GOLDS = {14100, 13200, 12300, 11400, 10500, 9600, 8700, 7800, 6900, 6000};
    static final int[] OTHER = {14101, 13202, 12303, 11404, 10505, 9606, 8707, 7808, 6909, 6010};
    static Path root;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        root = Files.createTempDirectory("colegas");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    LiveGameRepository games;
    @Autowired
    WinFactorsService winFactors;
    @Autowired
    AccountRankService ranks;
    @Autowired
    RealMatchReportService reports;
    @Autowired
    ApplicationService applications;

    ImportedMatchService matches;
    List<List<String>> ran = new ArrayList<>();

    @BeforeEach
    void clean() throws IOException {
        for (RealMatchScreenService.Table t : RealMatchScreenService.TABLES) {
            jdbc.update("DELETE FROM " + t.name);
        }
        jdbc.update("DELETE FROM elo_conta");
        try (var all = Files.exists(root.resolve("capturas")) ? Files.walk(root.resolve("capturas")) : java.util.stream.Stream.<Path>empty()) {
            for (Path p : all.sorted(java.util.Comparator.reverseOrder()).collect(Collectors.toList())) {
                Files.delete(p);
            }
        }
        Files.deleteIfExists(root.resolve("config.yml"));
        matches = new ImportedMatchService(jdbc, games, winFactors, ranks, root.toString(), "python") {
            @Override
            String run(List<String> cmd, Job job, boolean echo) {
                ran.add(cmd);
                return "";
            }

            @Override
            Path config() {
                return root.resolve("config.yml");
            }
        };
    }

    /** A read folder: the ten golds in the screens' order (a1..a5, i1..i5) and whose account it came from. */
    String folder(String name, String date, String account, boolean friend, int[] golds) throws IOException {
        Path f = root.resolve("capturas/coletadas/" + name);
        Files.createDirectories(f);
        Map<String, Object> man = new LinkedHashMap<>();
        man.put("data_hora", date);
        man.put("conta", account);
        man.put("colega", friend);
        Files.writeString(f.resolve("manifesto.json"), JSON.writeValueAsString(man), StandardCharsets.UTF_8);
        Map<String, Object> general = new LinkedHashMap<>();
        for (int i = 0; i < 10; i++) {
            general.put(ImportedMatchService.KEYS.get(i), List.of(Map.of("coluna", "Total de ouro", "valor", golds[i], "pct", 20)));
        }
        Files.writeString(f.resolve("dados.json"), JSON.writeValueAsString(Map.of("pasta", name, "data_hora", date, "dados", Map.of("geral", general),
                "graficos", Map.of())), StandardCharsets.UTF_8);
        return "capturas/coletadas/" + name;
    }

    long save(String folder, String me, String result) throws Exception {
        ImportedMatchService.Save s = new ImportedMatchService.Save();
        s.pasta = folder;
        s.confirmar = false;
        s.resultado = result;
        s.meuLado = me.substring(0, 1);
        s.meuIndice = Integer.valueOf(me.substring(1));
        s.campeoes.put(me, "Ornn");
        return matches.save(s);
    }

    Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM partida_importada WHERE id = ?", id);
    }

    static int[] swapped(int[] g) {
        int[] out = new int[10];
        for (int i = 0; i < 10; i++) {
            out[i] = g[(i + 5) % 10];
        }
        return out;
    }

    @Test
    void twoMatchesOfTheSameMinuteAreTwoRecords() throws Exception {
        long mine = save(folder("p1", "2026-12-20T21:10", "principal", false, GOLDS), "a1", "vitoria");
        String theirs = folder("p2", "2026-12-20T21:10", "Colega 1", true, OTHER);
        assertNull(pending(theirs).get("importada"), "another match: still to import");
        long other = save(theirs, "a2", "derrota");
        assertNotEquals(mine, other);
        assertEquals("vitoria", row(mine).get("resultado"));
        assertNull(row(mine).get("conta"));
        assertEquals("Colega 1", row(other).get("conta"));
        assertEquals(1, row(other).get("colega"));
        // and again from the user's side: updated in place, the colleague's stays
        assertEquals(mine, save(folder("p3", "2026-12-20T21:10", "principal", false, GOLDS), "a1", "vitoria"));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM partida_importada", Integer.class));
    }

    Map<String, Object> pending(String folder) throws IOException {
        return matches.folders().stream().filter(f -> folder.equals(f.get("pasta"))).findFirst().orElseThrow();
    }

    @Test
    void aSharedMatchKeepsTheUsersSide() throws Exception {
        long mine = save(folder("p1", "2026-12-20T21:10", "principal", false, GOLDS), "a1", "vitoria");
        // the colleague was on the other team; one gold misread
        int[] seen = swapped(GOLDS);
        seen[3] = 1;
        String theirs = folder("p2", "2026-12-20T21:10", "Colega 1", true, seen);
        assertEquals(mine, pending(theirs).get("importada"));
        assertEquals(mine, save(theirs, "a2", "derrota"));
        Map<String, Object> r = row(mine);
        assertEquals("vitoria", r.get("resultado"));
        assertNull(r.get("colega"));
        assertTrue(String.valueOf(r.get("pasta")).endsWith("p1"));
    }

    @Test
    void theUsersSideTakesAColleaguesRecordOver() throws Exception {
        long id = save(folder("p1", "2026-12-20T21:10", "Colega 1", true, swapped(GOLDS)), "a2", "derrota");
        String mine = folder("p2", "2026-12-20T21:10", "principal", false, GOLDS);
        assertNull(pending(mine).get("importada"), "the user's own side is still to import");
        assertEquals(id, save(mine, "a1", "vitoria"));
        Map<String, Object> r = row(id);
        assertEquals("vitoria", r.get("resultado"));
        assertEquals(1, r.get("meu_indice"));
        assertNull(r.get("conta"));
        assertNull(r.get("colega"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM partida_importada", Integer.class));
    }

    @Test
    void workDoneOnAColleaguesRecordIsNotLostWhenTheUsersSideArrives() throws Exception {
        // a1..a5 is the colleague's team; the user (13,200 of gold) is i2 there
        long id = save(folder("p1", "2026-12-20T21:10", "Colega 1", true, swapped(GOLDS)), "a4", "derrota");
        jdbc.update("INSERT INTO partida_anotacao (partida_id, dados, updated_at) VALUES (?, '{\"correcoes\": {\"i2\": {}}}', '2026-12-21')", id);
        String mine = folder("p2", "2026-12-20T21:10", "principal", false, GOLDS);
        assertEquals(id, save(mine, "a2", "vitoria"));
        Map<String, Object> r = row(id);
        assertEquals("i", r.get("meu_lado"));
        assertEquals(2, r.get("meu_indice"));
        assertEquals("vitoria", r.get("resultado"));   // of "meu_lado"
        assertNull(r.get("colega"));
        assertTrue(String.valueOf(r.get("pasta")).endsWith("p1"), "the record's players keep their keys");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM partida_anotacao WHERE partida_id = ?", Integer.class, id));
        assertEquals(id, pending(mine).get("importada"));
    }

    /** Ten players with champions and gear, so the reports read it. */
    long played(String name, String account, boolean friend) throws Exception {
        long id = save(folder(name, "2026-12-2" + name.charAt(1) + "T10:00", account, friend, GOLDS), "a1", "vitoria");
        List<String> champions = List.of("Ornn", "Garen", "Ahri", "Jinx", "Nami", "Malphite", "Darius", "Lux", "Ashe", "Leona");
        for (int i = 0; i < 10; i++) {
            String k = ImportedMatchService.KEYS.get(i);
            jdbc.update("UPDATE partida_importada_jogador SET campeao = ?, confirmado = 1, medidas = ? WHERE partida_id = ? AND lado = ? AND n = ?", champions.get(i),
                    JSON.writeValueAsString(Map.of("geral", Map.of("Total de ouro", Map.of("valor", GOLDS[i]), "Dano causado", Map.of("valor", 10000 + i)),
                            "equipamento", Map.of("itens", List.of(Map.of("nome", "Coração de Aço")), "runas", List.of(), "feiticos", List.of()))),
                    id, k.substring(0, 1), Integer.valueOf(k.substring(1)));
        }
        jdbc.update("UPDATE partida_importada SET estado = 'confirmada' WHERE id = ?", id);
        return id;
    }

    @Test
    void whatSpeaksOfTheUserLeavesColleaguesOut() throws Exception {
        long mine = played("p1", "principal", false);
        long smurf = played("p2", "smurf", false);
        long theirs = played("p3", "Colega 1", true);
        assertEquals(List.of(mine, smurf), ids(reports.matches(false, null)));
        assertEquals(List.of(mine), ids(reports.matches(false, "principal")));
        assertEquals(List.of(theirs), ids(reports.matches(false, "Colega 1")));
        List<RealMatchReportModel.Match> all = reports.matches(false, RealMatchReportService.EVERYONE);
        assertEquals(List.of(mine, smurf, theirs), ids(all));
        assertEquals(2, all.stream().filter(m -> m.players.stream().anyMatch(p -> p.me)).count(), "nobody is the user in a colleague's match");
        Map<String, Object> r = reports.report(false, null);
        assertEquals(List.of("principal", "smurf"), r.get("contas"));
        assertEquals(List.of("Colega 1"), r.get("colegas"));
        // a build of the user's is applied to the user's matches only
        List<Object> applied = applications.matchesOf("Ornn").stream().map(m -> m.get("id")).collect(Collectors.toList());
        assertTrue(applied.contains(mine) && applied.contains(smurf) && !applied.contains(theirs), String.valueOf(applied));
    }

    static List<Long> ids(List<RealMatchReportModel.Match> ms) {
        return ms.stream().map(m -> m.id).collect(Collectors.toList());
    }

    @Test
    void theConfigurationKeepsTheColleagues() throws Exception {
        matches.writeConfig("https://jogo/eu", 60, null, Map.of("smurf", "https://jogo/smurf"), Map.of("Colega: 1", "https://jogo/c1"));
        // the screen saves the link alone (as it did before colleagues): nobody is lost
        Map<String, Object> c = matches.writeConfig("https://jogo/eu", 30, null);
        assertEquals(Map.of("Colega: 1", "https://jogo/c1"), c.get("colegas"));
        assertEquals(Map.of("smurf", "https://jogo/smurf"), c.get("contas"));
        assertThrows(IllegalArgumentException.class, () -> matches.writeConfig("https://jogo/eu", 30, null, null, Map.of("smurf", "https://jogo/c2")));
        assertThrows(IllegalArgumentException.class, () -> matches.writeConfig("https://jogo/eu", 30, null, null, Map.of("c2", "https://jogo/smurf")));
        assertThrows(IllegalArgumentException.class, () -> matches.writeConfig("https://jogo/eu", 30, null, null, Map.of("c2", "sem link")));
        assertEquals(Map.of("Colega: 1", "https://jogo/c1"), matches.readConfig().get("colegas"), "a refused save changes nothing");
    }

    @Test
    void theCollectorIsCalledByNamesNeverByLinks() {
        ImportedMatchService.Collect c = new ImportedMatchService.Collect();
        c.limit = 7;
        c.history = true;
        c.tips = "essenciais";
        c.accounts.addAll(List.of("principal", "Colega 1", " "));
        List<String> cmd = matches.command(c);
        assertEquals(List.of("--limite", "7", "--ler", "--historico", "--dicas", "essenciais", "--conta=principal", "--conta=Colega 1"),
                cmd.subList(cmd.indexOf("coletar") + 1, cmd.size()));
        c.tips = "qualquer";
        assertFalse(matches.command(c).contains("--dicas"));
        assertFalse(matches.command(c).contains("--todos-os-tipos"), "only the ranked ones, unless asked");
        c.everyType = true;
        assertTrue(matches.command(c).contains("--todos-os-tipos"));
    }

    @Test
    void aColleagueIsErasedAndNobodyElse() throws Exception {
        matches.writeConfig("https://jogo/eu", 60, null, Map.of("smurf", "https://jogo/smurf"), Map.of("Colega 1", "https://jogo/c1", "Colega 2", "https://jogo/c2"));
        long mine = played("p1", "principal", false);
        long one = played("p2", "Colega 1", true);
        long two = played("p3", "Colega 2", true);
        for (long id : List.of(mine, one)) {
            jdbc.update("INSERT INTO partida_anotacao (partida_id, dados, updated_at) VALUES (?, '{}', '2026-12-21')", id);
        }
        jdbc.update("INSERT INTO elo_conta (conta, coletado_em, fila, elo) VALUES ('Colega 1', '2026-12-21T10:00', 'ranqueada', 'Ouro')");
        ran.clear();
        assertEquals(1, matches.forgetFriend("Colega 1"));
        assertEquals("Colega 1", ran.get(0).get(ran.get(0).size() - 1), "the collector's folders go too");
        assertEquals(List.of(mine, two), jdbc.queryForList("SELECT id FROM partida_importada ORDER BY id", Long.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM partida_importada_jogador WHERE partida_id = ?", Integer.class, one));
        assertEquals(List.of(mine), jdbc.queryForList("SELECT partida_id FROM partida_anotacao", Long.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM elo_conta", Integer.class));
        assertEquals(Map.of("Colega 2", "https://jogo/c2"), matches.readConfig().get("colegas"));
        assertThrows(IllegalArgumentException.class, () -> matches.forgetFriend("smurf"));
        assertThrows(IllegalArgumentException.class, () -> matches.forgetFriend("principal"));
        assertEquals(List.of("Colega 2"), matches.friends().stream().map(f -> f.get("nome")).collect(Collectors.toList()));
    }
}
