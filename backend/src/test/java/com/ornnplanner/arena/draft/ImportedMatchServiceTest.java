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

    @Autowired
    LiveGameRepository games;

    @Test
    void aFollowedMatchMarkedRealIsListedUntilTheImportedOneOfTheSameTimeIsLinked() throws Exception {
        LiveGameModel.Game g = new LiveGameModel.Game();
        g.name = "Acompanhada real";
        g.real = true;
        long gid = games.save(g).id;
        java.util.function.Supplier<Boolean> listed = () -> matches.real(null, null, null, null).stream()
                .anyMatch(m -> "acompanhada".equals(m.get("fonte")) && ((Number) m.get("live_game_id")).longValue() == gid);
        assertTrue(listed.get());
        // the imported match played at the same time (this machine's clock) is the same one: linked, listed once
        String now = java.time.LocalDateTime.now().toString().substring(0, 16);
        Path folder = root.resolve("capturas/coletadas/2026-12-05_000000");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("manifesto.json"), "{\"data_hora\": \"" + now + "\", \"tipo\": \"Escaramuça\", \"arquivos\": []}", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("dados.json"), "{\"data_hora\": \"" + now + "\", \"tipo\": \"Escaramuça\", \"dados\": {}, \"graficos\": {}}",
                StandardCharsets.UTF_8);
        ImportedMatchService.Save s = new ImportedMatchService.Save();
        s.pasta = "capturas/coletadas/2026-12-05_000000";
        s.confirmar = false;
        long id = matches.save(s);
        assertEquals(gid, ((Number) matches.match(id).get("live_game_id")).longValue());
        assertTrue(!listed.get());
        matches.link(id, null);
        assertTrue(listed.get());
    }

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
        // saving again updates it in place: the same id, the form kept (Rodada 24)
        assertEquals(1, matches.imported("Ornn", null).size());
        matches.saveAnnotation(id, Map.of("fase_rotas", Map.of("dificuldade", 4, "nota", "perdi a rota")));
        assertEquals(id, matches.save(s));
        assertEquals(1, matches.imported("Ornn", null).size());
        assertEquals(Map.of("dificuldade", 4, "nota", "perdi a rota"), matches.match(id).get("anotacao") instanceof Map
                ? ((Map<?, ?>) matches.match(id).get("anotacao")).get("fase_rotas") : null);
        // confirmed with the ten champions; without a date, no patch from the calendar
        assertEquals("confirmada", matches.match(id).get("estado"));
        assertEquals(null, matches.match(id).get("patch"));
    }

    @Test
    void aBatchMatchWaitsForTheUserAndThePatchComesFromTheDate() throws Exception {
        Path folder = root.resolve("capturas/coletadas/2026-12-04_192626");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("manifesto.json"), "{\"data_hora\": \"2026-12-03T23:39\", \"tipo\": \"Normal\", \"arquivos\": []}", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("dados.json"), "{\"data_hora\": \"2026-12-03T23:39\", \"tipo\": \"Normal\", \"dados\": {}, \"graficos\": {}}",
                StandardCharsets.UTF_8);
        ImportedMatchService.Save s = new ImportedMatchService.Save();
        s.pasta = "capturas/coletadas/2026-12-04_192626";
        s.confirmar = false;
        s.resultado = "derrota";
        s.campeoes.put("a3", "Lux");
        s.sugestoes = Map.of("a3", Map.of("campeao", "Lux", "distancia", 0.19, "fonte", "icone"));
        long id = matches.save(s);
        Map<String, Object> m = matches.match(id);
        assertEquals("a_confirmar", m.get("estado"));
        assertEquals("7.3g", m.get("patch"));
        assertEquals("Lux", ((Map<?, ?>) ((Map<?, ?>) m.get("sugestoes")).get("a3")).get("campeao"));
        // the user's patch prevails, also over a later save without one
        s.patch = "7.3f";
        s.confirmar = true;
        matches.save(s);
        s.patch = null;
        matches.save(s);
        assertEquals("7.3f", matches.match(id).get("patch"));
        assertEquals(1, matches.real(null, null, null, "7.3f").size());
        assertEquals(0, matches.real(null, null, null, "7.3g").size());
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

    /** Rodada 24 (review): champions confirmed per player across matches, the state from them, the header and the form's parts. */
    @Test
    @SuppressWarnings("unchecked")
    void playersConfirmedAcrossMatchesMakeTheirMatchesConfirmed() throws Exception {
        long[] ids = new long[2];
        for (int i = 0; i < 2; i++) {
            String f = "2026-12-05_10000" + i;
            Path folder = root.resolve("capturas/coletadas/" + f);
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("dados.json"), "{\"data_hora\": \"2026-12-05T1" + i + ":00\", \"dados\": {}, \"graficos\": {}}", StandardCharsets.UTF_8);
            ImportedMatchService.Save s = new ImportedMatchService.Save();
            s.pasta = "capturas/coletadas/" + f;
            s.confirmar = false;
            for (String k : ImportedMatchService.KEYS) {
                s.campeoes.put(k, "Campeão " + k);
            }
            ids[i] = matches.save(s);
            assertEquals("a_conferir", matches.match(ids[i]).get("estado"));
        }
        // the same portrait in both matches: one confirmation reaches both
        matches.confirmPlayers("Ornn", List.of(Map.of("partida", ids[0], "jogador", "a1"), Map.of("partida", ids[1], "jogador", "i2")));
        List<Map<String, Object>> players = (List<Map<String, Object>>) matches.match(ids[1]).get("jogadores");
        Map<String, Object> i2 = players.stream().filter(p -> "i".equals(p.get("lado")) && ((Number) p.get("n")).intValue() == 2).findFirst().orElseThrow();
        assertEquals("Ornn", i2.get("campeao"));
        assertEquals(1, ((Number) i2.get("confirmado")).intValue());
        assertEquals("a_conferir", matches.match(ids[1]).get("estado"));
        assertEquals("confirmada", matches.confirmMatch(ids[0]));
        // a reread keeps who was confirmed
        ImportedMatchService.Save again = new ImportedMatchService.Save();
        again.pasta = "capturas/coletadas/2026-12-05_100001";
        again.confirmar = false;
        again.confirmados = java.util.Set.of("i2");
        for (String k : ImportedMatchService.KEYS) {
            again.campeoes.put(k, "i2".equals(k) ? "Ornn" : "Campeão " + k);
        }
        matches.save(again);
        long confirmed = ((List<Map<String, Object>>) matches.match(ids[1]).get("jogadores")).stream()
                .filter(p -> p.get("confirmado") != null).count();
        assertEquals(1, confirmed);

        matches.updateSummary(ids[1], Map.of("resultado", "vitoria", "meu", "a4", "patch", "7.3f"));
        Map<String, Object> m = matches.match(ids[1]);
        assertEquals("vitoria", m.get("resultado"));
        assertEquals(4, ((Number) m.get("meu_indice")).intValue());
        assertEquals("7.3f", m.get("patch"));
        java.util.HashMap<String, Object> back = new java.util.HashMap<>();
        back.put("patch", "");
        matches.updateSummary(ids[1], back);
        assertEquals("7.3g", matches.match(ids[1]).get("patch"));   // back to the calendar's

        // the scoreboard and the form save their own parts of the form
        matches.saveAnnotation(ids[1], Map.of("builds", Map.of("i3", Map.of("caso", "vendeu_tudo"))));
        matches.saveAnnotation(ids[1], Map.of("impacto", Map.of("a1", 2)));
        Map<String, Object> form = matches.annotation(ids[1]);
        assertTrue(form.containsKey("builds") && form.containsKey("impacto"));
        java.util.HashMap<String, Object> drop = new java.util.HashMap<>();
        drop.put("builds", null);
        matches.saveAnnotation(ids[1], drop);
        assertEquals(List.of("impacto"), List.copyOf(matches.annotation(ids[1]).keySet()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theGroupsSuggestionComesFromTheConfirmedPortraitsFirst() {
        Map<String, Object> member = Map.of("campeao", "Lux", "sugestao",
                Map.of("opcoes", List.of(Map.of("campeao", "Lux", "distancia", 0.4, "fonte", "icone"), Map.of("campeao", "Ahri", "distancia", 0.7, "fonte", "icone"))));
        Map<String, Object> g = ImportedMatchService.group(List.of(member, member), null, List.of());
        assertEquals("Lux", g.get("campeao"));
        assertEquals("leitor", g.get("fonte"));
        g = ImportedMatchService.group(List.of(member), Map.of("campeao", "Seraphine", "distancia", 0.05),
                List.of(Map.of("campeao", "Seraphine", "distancia", 0.05)));
        assertEquals("Seraphine", g.get("campeao"));
        assertEquals("confirmado", g.get("fonte"));
        assertEquals("Seraphine", ((List<Map<String, Object>>) (List<?>) g.get("opcoes")).get(0).get("campeao"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aReportedCellIsCorrectedItsPrintKeptAndItSurvivesASecondSave() throws Exception {
        Path folder = root.resolve("capturas/coletadas/2026-12-15_135116");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("manifesto.json"), "{\"coletado_em\": \"2026-12-15T13:51:16\", \"arquivos\": []}", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("dados.json"), "{\"dados\": {\"dano_causado\": {\"a4\": [{\"coluna\": \"Dano causado\", \"valor\": null, \"pct\": 13}]}},"
                + " \"graficos\": {}, \"estatisticas\": {\"a4\": {\"itens\": [{\"nome\": \"Coração de Aço\", \"numeros\": [1]}]}}}", StandardCharsets.UTF_8);
        Files.write(folder.resolve("10-dados-2-dano_causado.webp"), new byte[] {1, 2, 3});
        Files.write(folder.resolve("30-item-a4.webp"), new byte[] {4});
        ImportedMatchService.Save s = new ImportedMatchService.Save();
        s.pasta = "capturas/coletadas/2026-12-15_135116";
        s.confirmar = false;
        long id = matches.save(s);
        Map<String, Object> body = new java.util.LinkedHashMap<>(Map.of("jogador", "a4", "tipo", "celula", "visao", "dano_causado", "coluna", "Dano causado",
                "certo", Map.of("valor", 26923, "pct", 13), "nota", "a barra estava vazia"));
        matches.report(id, body);
        java.util.function.Supplier<Map<String, Object>> a4 = () -> {
            try {
                Map<String, Object> p = ((List<Map<String, Object>>) matches.match(id).get("jogadores")).stream()
                        .filter(x -> "a".equals(x.get("lado")) && ((Number) x.get("n")).intValue() == 4).findFirst().orElseThrow();
                return new com.fasterxml.jackson.databind.ObjectMapper().readValue(String.valueOf(p.get("medidas")), Map.class);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        Map<String, Object> cell = (Map<String, Object>) ((Map<String, Object>) a4.get().get("dano_causado")).get("Dano causado");
        assertEquals(26923, cell.get("valor"));
        assertEquals(List.of(1), ((List<Map<String, Object>>) ((Map<String, Object>) a4.get().get("estatisticas")).get("itens")).get(0).get("numeros"));
        Path kept = root.resolve("capturas/casos-leitor/denuncias/2026-12-15_135116");
        assertTrue(Files.exists(kept.resolve("10-dados-2-dano_causado.webp")));
        assertTrue(!Files.exists(kept.resolve("30-item-a4.webp")));
        String index = Files.readString(root.resolve("capturas/casos-leitor/denuncias/denuncias.json"), StandardCharsets.UTF_8);
        assertTrue(index.contains("2026-12-15_135116") && index.contains("a barra estava vazia"));
        matches.save(s);   // a reread keeps the correction
        assertEquals(26923, ((Map<String, Object>) ((Map<String, Object>) a4.get().get("dano_causado")).get("Dano causado")).get("valor"));
        matches.saveAnnotation(id, java.util.Collections.singletonMap("denuncias", List.of()));
        assertEquals(null, ((Map<String, Object>) ((Map<String, Object>) a4.get().get("dano_causado")).get("Dano causado")).get("valor"));
    }
}
