package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 23, part 4: a read folder confirmed and saved (the reader's dados.json already there, so no tool runs), listed
 * by champion and result, with its players' numbers.
 */
@SpringBootTest(properties = {"server.port=0"})
class ImportedMatchServiceTest {

    static Path root;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        root = Files.createTempDirectory("fim-da-partida");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    ImportedMatchService matches;

    @Test
    void aConfirmedMatchIsSavedAndListed() throws Exception {
        Path folder = root.resolve("capturas/coletadas/2026-12-01_020352");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("manifesto.json"), "{\"coletado_em\": \"2026-12-01T02:03:52\", \"arquivos\": []}", StandardCharsets.UTF_8);
        StringBuilder rows = new StringBuilder();
        String[] keys = {"a1", "a2", "a3", "a4", "a5", "i1", "i2", "i3", "i4", "i5"};
        for (int k = 0; k < keys.length; k++) {
            rows.append(k == 0 ? "" : ",").append('"').append(keys[k]).append("\": [{\"coluna\": \"Dano causado\", \"texto\": \"27.377 25%\", \"valor\": ")
                    .append(1000 * (k + 1)).append(", \"pct\": 25, \"confianca\": 0.9}]");
        }
        // the tooltips (Rodada 23, part 4.c): a1's damage to each enemy by type, and a tooltip the collector saved twice
        String tips = "\"dicas\": {\"a1\": {\"geral\": {\"Dano causado\": {\"tipo\": \"barras\", \"confere\": true, \"linhas\": ["
                + "{\"jogador\": \"i3\", \"valor\": 9413, \"dano\": {\"fisico\": 3862, \"magico\": 5431, \"verdadeiro\": 121}}]}}},"
                + " \"i2\": {\"dano_sofrido\": {\"Dano pré-mitigação sofrido\": {\"tipo\": \"barras\", \"repetida_de\": \"i1\"}}}}, ";
        Files.writeString(folder.resolve("dados.json"), "{\"pasta\": \"2026-12-01_020352\", \"coletado_em\": \"2026-12-01T02:03:52\", "
                + tips + "\"dados\": {\"geral\": {" + rows + "}}, \"graficos\": {\"ouro\": {\"pontos\": [0, 500, 1200]}}, \"avisos\": []}",
                StandardCharsets.UTF_8);
        Map<String, Object> listed = matches.folders().stream().filter(m -> String.valueOf(m.get("pasta")).endsWith("2026-12-01_020352")).findFirst().orElseThrow();
        assertEquals(true, listed.get("lida"));
        ImportedMatchService.Save s = new ImportedMatchService.Save();
        s.pasta = "capturas/coletadas/2026-12-01_020352";
        String[] champs = {"Ornn", "Lee Sin", "Ahri", "Jinx", "Lulu", "Darius", "Vi", "Zed", "Ezreal", "Thresh"};
        for (int k = 0; k < keys.length; k++) {
            s.campeoes.put(keys[k], champs[k]);
        }
        s.resultado = "vitoria";
        long id = matches.save(s);
        assertTrue(id > 0);
        assertEquals(1, matches.imported("Ornn", "vitoria").size());
        assertEquals(0, matches.imported("Ornn", "derrota").size());
        Map<String, Object> m = matches.match(id);
        List<?> players = (List<?>) m.get("jogadores");
        assertEquals(10, players.size());
        assertTrue(String.valueOf(((Map<?, ?>) players.get(0)).get("medidas")).contains("Dano causado"));
        // a1's tooltip row names the confirmed champion of i3 and keeps the split by type; the repeated one is left out
        String a1 = String.valueOf(((Map<?, ?>) players.get(0)).get("medidas"));
        assertTrue(a1.contains("\"campeao\":\"Zed\"") && a1.contains("\"magico\":5431"), a1);
        String i2 = String.valueOf(((Map<?, ?>) players.get(6)).get("medidas"));
        assertTrue(!i2.contains("dicas"), i2);
        assertEquals(id, ((Number) matches.folders().stream().filter(f -> String.valueOf(f.get("pasta")).endsWith("2026-12-01_020352"))
                .findFirst().orElseThrow().get("importada")).longValue());
        // saving again replaces it
        assertEquals(1, matches.imported("Ornn", null).size());
        matches.save(s);
        assertEquals(1, matches.imported("Ornn", null).size());
    }

    @Test
    void theSameMatchFromTwoFoldersIsOneRecord() throws Exception {
        String[] folders = {"2026-12-02_100000", "2026-12-02_110000"};
        for (String f : folders) {
            Path folder = root.resolve("capturas/coletadas/" + f);
            Files.createDirectories(folder);
            String man = "{\"coletado_em\": \"2026-12-02T10:00:00\", \"data_hora\": \"2026-11-28T17:21\", \"tipo\": \"Ranqueadas Lendárias\", \"arquivos\": []}";
            Files.writeString(folder.resolve("manifesto.json"), man, StandardCharsets.UTF_8);
            Files.writeString(folder.resolve("dados.json"), "{\"pasta\": \"" + f + "\", \"data_hora\": \"2026-11-28T17:21\", "
                    + "\"tipo\": \"Ranqueadas Lendárias\", \"dados\": {}, \"graficos\": {}, \"avisos\": []}", StandardCharsets.UTF_8);
        }
        List<Map<String, Object>> listed = matches.folders();
        Map<String, Object> second = listed.stream().filter(m -> String.valueOf(m.get("pasta")).endsWith(folders[1])).findFirst().orElseThrow();
        assertEquals("2026-11-28T17:21", second.get("data_hora"));
        assertEquals(true, second.get("repetida"));
        for (String f : folders) {
            ImportedMatchService.Save s = new ImportedMatchService.Save();
            s.pasta = "capturas/coletadas/" + f;
            s.resultado = "derrota";
            matches.save(s);
        }
        List<Map<String, Object>> legendary = matches.imported(null, null, "Ranqueadas Lendárias");
        assertEquals(1, legendary.size());
        assertEquals("capturas/coletadas/" + folders[1], legendary.get(0).get("pasta"));
        assertEquals("2026-11-28T17:21", legendary.get(0).get("data_hora"));
        assertEquals(0, matches.imported(null, null, "Ranqueadas").size());
        // the first folder now shows the match imported from the second
        Map<String, Object> first = matches.folders().stream().filter(m -> String.valueOf(m.get("pasta")).endsWith(folders[0])).findFirst().orElseThrow();
        assertEquals(((Number) legendary.get(0).get("id")).longValue(), ((Number) first.get("importada")).longValue());
    }
}
