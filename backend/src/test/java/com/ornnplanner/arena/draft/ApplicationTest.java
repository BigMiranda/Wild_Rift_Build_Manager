package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.repo.BuildRepository;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 29, part 6: a saved build applied to the user's real matches. Every confirmed match with the champion is fought
 * with the build against the real one on the same seeds; the summary counts the matches where it went better and gives
 * the mean Δ with its interval; it is kept with the build and each match's screen shows it.
 */
@SpringBootTest(properties = {"server.port=0"})
class ApplicationTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("aplicacoes");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    ApplicationService applications;

    @Autowired
    ImportedMatchService matches;

    @Autowired
    RealMatchScreenService screen;

    @Autowired
    BuildRepository builds;

    @Autowired
    ProgressionService progression;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    com.ornnplanner.service.PlannerService planner;

    /** A saved Ornn build (Coração de Aço, Força da Natureza, Passos de Mercúrio) in a folder of its own. */
    long ornnBuild() {
        Map<String, Long> ids = new java.util.LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        BuildData.Build b = new BuildData.Build();
        b.folderId = builds.insertFolder("Aplicação");
        b.name = "Ornn aplicado";
        b.unitCode = "ORNN";
        b.goldPerMin = 400;
        b.xpPerMin = 500;
        b.steps = new ArrayList<>();
        for (String n : List.of("Coração de Aço", "Força da Natureza", "Passos de Mercúrio")) {
            b.steps.add(new BuildData.Step(ids.get(n), true));
        }
        return builds.insertBuild(b);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aBuildAppliedToTwoMatchesGivesEachDeltaAndTheSummary() throws Exception {
        long m1 = UserPathTest.insert(jdbc, "capturas/coletadas/aplicacao-1");
        long m2 = UserPathTest.insert(jdbc, "capturas/coletadas/aplicacao-2");
        for (long m : List.of(m1, m2)) {
            matches.saveAnnotation(m, Map.of("oponente_rota", Map.of("jogador", "i2")));
        }
        long build = ornnBuild();
        ApplicationService.Request q = new ApplicationService.Request();
        q.build = build;
        List<Long> mine = new ArrayList<>();
        applications.matches(q).forEach(x -> mine.add(((Number) x.get("id")).longValue()));
        assertTrue(mine.containsAll(List.of(m1, m2)), "the user's confirmed Ornn matches: " + mine);
        q.partidas = List.of(m1, m2);
        q.modo = "duelo";
        q.minutos = new ArrayList<>(List.of(12.0));
        q.sementes = 2;
        long aid = ((Number) applications.start(q).get("id")).longValue();
        Map<String, Object> row = null;
        for (int i = 0; i < 600; i++) {
            row = applications.row(aid);
            if (!"rodando".equals(row.get("estado"))) {
                break;
            }
            Thread.sleep(200);
        }
        assertEquals("pronta", row.get("estado"), String.valueOf(row.get("erro")));
        assertEquals(8, ((Number) row.get("feitas")).intValue(), "2 matches x (real + build) x 2 seeds");
        Map<String, Object> res = (Map<String, Object>) row.get("resultado");
        assertEquals(2, res.get("partidas"));
        int better = ((Number) res.get("melhores")).intValue();
        assertTrue(better >= 0 && better <= 2);
        Map<String, Object> delta = (Map<String, Object>) res.get("delta");
        assertEquals(2, ((Number) delta.get("n")).intValue(), "the summary is over the matches");
        assertNotNull(delta.get("ic"));
        for (Map<String, Object> pm : (List<Map<String, Object>>) res.get("por_partida")) {
            Map<String, Object> reading = (Map<String, Object>) pm.get("leitura");
            assertTrue(String.valueOf(reading.get("fonte")).startsWith("build "), String.valueOf(reading));
            Map<String, Object> crit = (Map<String, Object>) ((Map<String, Object>) pm.get("delta")).get("a1.vida");
            assertEquals(2, ((Number) crit.get("n")).intValue(), "paired by seed");
        }
        // kept with the build
        List<Map<String, Object>> kept = applications.list("build", build);
        assertEquals(1, kept.size());
        assertEquals(2, ((Map<String, Object>) kept.get(0).get("resumo")).get("partidas"));
        // each match's screen shows it
        for (long m : List.of(m1, m2)) {
            List<Map<String, Object>> shown = (List<Map<String, Object>>) screen.screen(m).get("aplicacoes");
            assertEquals(1, shown.size());
            Map<String, Object> r = (Map<String, Object>) shown.get(0).get("resultado");
            assertEquals("build", ((Map<String, Object>) r.get("alvo")).get("tipo"));
        }
        // a match that is not the user's with the champion is refused
        ApplicationService.Request other = new ApplicationService.Request();
        other.build = build;
        other.partidas = List.of(-1L);
        assertThrows(IllegalArgumentException.class, () -> applications.start(other));
    }

    @Autowired
    com.ornnplanner.arena.guide.GuideService guides;

    /**
     * Rodada 29, part 8: a guide applied to two matches whose enemies have other profiles (one mage; three mages) reads
     * a different branch in each: "3 or more enemy mages" takes Égide de Fogo Solar, otherwise Força da Natureza.
     */
    @Test
    @SuppressWarnings("unchecked")
    void aGuideReadsADifferentBranchInMatchesWithOtherOpponents() throws Exception {
        long oneMage = UserPathTest.insert(jdbc, "capturas/coletadas/guia-1");
        long threeMages = UserPathTest.insert(jdbc, "capturas/coletadas/guia-2", List.of("Malphite", "Darius", "Lux", "Annie", "Brand"));
        for (long m : List.of(oneMage, threeMages)) {
            matches.saveAnnotation(m, Map.of("oponente_rota", Map.of("jogador", "i2")));
        }
        Map<String, Long> ids = new java.util.LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        com.ornnplanner.arena.guide.Guide.Node mages = new com.ornnplanner.arena.guide.Guide.Node();
        mages.kind = "condicao";
        mages.cond = new com.ornnplanner.arena.guide.Guide.Condition();
        mages.cond.type = "inimigos_classe";
        mages.cond.value = "Mago";
        mages.cond.count = 3;
        mages.then.add(item(ids.get("Égide de Fogo Solar")));
        mages.otherwise.add(item(ids.get("Força da Natureza")));
        com.ornnplanner.arena.guide.GuideService.View g = new com.ornnplanner.arena.guide.GuideService.View();
        g.unitCode = "ORNN";
        g.name = "Ornn contra magos";
        g.nodes = new ArrayList<>(List.of(item(ids.get("Coração de Aço")), mages, item(ids.get("Passos de Mercúrio"))));
        long guide = guides.save(g).id;

        ApplicationService.Request q = new ApplicationService.Request();
        q.guia = guide;
        q.partidas = List.of(oneMage, threeMages);
        q.modo = "duelo";
        q.minutos = new ArrayList<>(List.of(12.0));
        q.sementes = 1;
        long aid = ((Number) applications.start(q).get("id")).longValue();
        Map<String, Object> row = null;
        for (int i = 0; i < 600; i++) {
            row = applications.row(aid);
            if (!"rodando".equals(row.get("estado"))) {
                break;
            }
            Thread.sleep(200);
        }
        assertEquals("pronta", row.get("estado"), String.valueOf(row.get("erro")));
        Map<Long, Map<String, Object>> readings = new java.util.LinkedHashMap<>();
        for (Map<String, Object> pm : (List<Map<String, Object>>) ((Map<String, Object>) row.get("resultado")).get("por_partida")) {
            readings.put(((Number) pm.get("partida")).longValue(), (Map<String, Object>) pm.get("leitura"));
        }
        List<String> few = (List<String>) readings.get(oneMage).get("itens");
        List<String> many = (List<String>) readings.get(threeMages).get("itens");
        assertTrue(few.contains("Força da Natureza") && !few.contains("Égide de Fogo Solar"), "one mage: " + readings.get(oneMage));
        assertTrue(many.contains("Égide de Fogo Solar") && !many.contains("Força da Natureza"), "three mages: " + readings.get(threeMages));
        assertTrue(((List<String>) readings.get(oneMage).get("quando")).isEmpty() == false
                || ((List<String>) readings.get(threeMages).get("quando")).isEmpty() == false, "a branch is named: " + readings);
        assertTrue(!readings.get(oneMage).get("quando").equals(readings.get(threeMages).get("quando")),
                "the branches read differ: " + readings);
    }

    private static com.ornnplanner.arena.guide.Guide.Node item(long id) {
        com.ornnplanner.arena.guide.Guide.Node n = new com.ornnplanner.arena.guide.Guide.Node();
        n.decision = "item";
        n.itemId = id;
        return n;
    }
}
