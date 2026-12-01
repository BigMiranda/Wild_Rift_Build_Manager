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
        Files.writeString(folder.resolve("dados.json"), "{\"pasta\": \"2026-12-01_020352\", \"coletado_em\": \"2026-12-01T02:03:52\", "
                + "\"dados\": {\"geral\": {" + rows + "}}, \"graficos\": {\"ouro\": {\"pontos\": [0, 500, 1200]}}, \"avisos\": []}", StandardCharsets.UTF_8);
        List<Map<String, Object>> folders = matches.folders();
        assertEquals(1, folders.size());
        assertEquals(true, folders.get(0).get("lida"));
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
        assertEquals(id, ((Number) matches.folders().get(0).get("importada")).longValue());
        // saving again replaces it
        assertEquals(1, matches.imported(null, null).size());
        matches.save(s);
        assertEquals(1, matches.imported(null, null).size());
    }
}
