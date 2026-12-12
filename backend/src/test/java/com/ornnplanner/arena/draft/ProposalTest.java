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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 29, part 5: proposals for the user's Ornn (the fixture of {@link UserPathTest}: Coração de Aço, Égide de Fogo
 * Solar, Botas Galvanizadas de Aço). The candidates at least consider the last two items and the boots; the job ranks
 * them against the real build on the same seeds, at most three, each with its Δ, interval and measured reason.
 */
@SpringBootTest(properties = {"server.port=0"})
class ProposalTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("propostas");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    ProposalService proposals;

    @Autowired
    ImportedMatchService matches;

    @Autowired
    RealMatchScreenService screen;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @SuppressWarnings("unchecked")
    void theOrnnMatchConsidersTheLastTwoItemsAndTheBoots() throws Exception {
        long id = UserPathTest.insert(jdbc, "capturas/coletadas/propostas-1");
        matches.saveAnnotation(id, Map.of("oponente_rota", Map.of("jogador", "i2")));
        ProposalService.Request q = new ProposalService.Request();
        List<ProposalService.Candidate> cands = proposals.candidates(id, q);
        Set<String> kinds = cands.stream().map(c -> c.tipo).collect(Collectors.toSet());
        assertTrue(kinds.contains("ultimos"), "the last two items: " + kinds);
        assertTrue(kinds.contains("bota"), "the boots: " + kinds);
        assertTrue(kinds.contains("ordem"), "the last two in the other order: " + kinds);
        String boots = "Botas Galvanizadas de Aço";
        for (ProposalService.Candidate c : cands) {
            if ("ultimos".equals(c.tipo)) {
                assertTrue(c.mudanca.itens.contains(boots), "the pair keeps the boots: " + c.mudanca.itens);
                assertFalse(c.mudanca.itens.contains("Coração de Aço") || c.mudanca.itens.contains("Égide de Fogo Solar"),
                        "both of the last two are replaced: " + c.mudanca.itens);
            }
            if ("bota".equals(c.tipo)) {
                assertFalse(c.mudanca.itens.contains(boots), c.descricao);
                Set<String> rest = new HashSet<>(c.mudanca.itens);
                assertTrue(rest.containsAll(List.of("Coração de Aço", "Égide de Fogo Solar")), "only the boots change: " + rest);
            }
            if ("ordem".equals(c.tipo)) {
                assertEquals(new HashSet<>(UserPathTest.READ), new HashSet<>(c.mudanca.ordem));
            }
        }

        // the job: one of each of the first three kinds, the lane duel, two seeds
        q.modo = "duelo";
        q.minutos = new ArrayList<>(List.of(12.0));
        q.sementes = 2;
        q.maximo = 3;
        long pid = ((Number) proposals.start(id, q).get("id")).longValue();
        Map<String, Object> row = null;
        for (int i = 0; i < 600; i++) {
            row = proposals.row(pid);
            if (!"rodando".equals(row.get("estado"))) {
                break;
            }
            Thread.sleep(200);
        }
        assertEquals("pronta", row.get("estado"), String.valueOf(row.get("erro")));
        assertEquals(8, ((Number) row.get("feitas")).intValue(), "3 candidates and the real build, 2 seeds each");
        Map<String, Object> res = (Map<String, Object>) row.get("resultado");
        List<Map<String, Object>> best = (List<Map<String, Object>>) res.get("melhores");
        List<Map<String, Object>> all = (List<Map<String, Object>>) res.get("todas");
        assertEquals(3, all.size());
        assertTrue(best.size() <= 3 && !best.isEmpty(), "the three best");
        assertEquals("a1.vida", res.get("criterio"));
        for (Map<String, Object> c : all) {
            Map<String, Object> crit = (Map<String, Object>) c.get("criterio");
            assertEquals(2, ((Number) crit.get("n")).intValue(), "paired by seed: " + c.get("descricao"));
            assertNotNull(crit.get("ic"));
            assertNotNull(c.get("motivo"));
            assertNotNull(c.get("mudanca"));
        }
        for (Map<String, Object> c : best) {
            assertFalse(Boolean.FALSE.equals(c.get("proposito")), "out of purpose goes to science only");
        }
        // kept with the match, private: the screen reads it
        Map<String, Object> s = screen.screen(id);
        assertEquals(1, ((List<Object>) s.get("propostas_salvas")).size());
    }
}
