package com.ornnplanner.arena.winprob;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;

/**
 * Rodada 27 (report style, opt-in): on a <b>copy</b> of a database, generates simulated matches with their states,
 * fits and judges the win probability, and (when asked) runs the forks of parts 2 and 3. Everything goes to JSON files.
 * {@code -Dwinprob.report=reuse} keeps the copy made before (its generated matches), so the fit can be redone alone.
 *
 * <pre>./mvnw test -Dtest=WinProbReportTest -Dwinprob.report=data/ornn-planner.db [-Dwinprob.matches=400
 * -Dwinprob.fork=tese|custo|nada -Dwinprob.drafts=4 -Dwinprob.split=true|false]</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "winprob.report", matches = ".+")
class WinProbReportTest {

    static final Path COPY = Paths.get("target/winprob/copy.db");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Files.createDirectories(COPY.getParent());
        String from = System.getProperty("winprob.report");
        if (!"reuse".equals(from)) {
            Files.copy(Paths.get(from), COPY, StandardCopyOption.REPLACE_EXISTING);
        }
        r.add("planner.db-path", COPY::toString);
    }

    @Autowired
    WinProbabilityService service;
    @Autowired
    ForkService forks;
    @Autowired
    com.ornnplanner.arena.guide.GuideService guides;

    /**
     * A guide for the report (the copy has none): the champion's progression build as the core and one branch after its
     * first finished item, "2+ enemies of magic damage", that buys its second most likely first item instead of the
     * core's next one.
     */
    long guideFor(String champion) {
        BuildData.Build b = service.buildOf(champion);
        int[] first = forks.firstItem(b);
        java.util.List<Map<String, Object>> cands = forks.firstItemCandidates(champion, 4);
        long alt = -1;
        for (Map<String, Object> c : cands) {
            long id = ((Number) c.get("id")).longValue();
            if (b.steps.stream().noneMatch(st -> st.itemId == id)) {
                alt = id;
                break;
            }
        }
        com.ornnplanner.arena.guide.GuideService.View v = new com.ornnplanner.arena.guide.GuideService.View();
        v.unitCode = b.unitCode;
        v.name = "Rodada 27: ramo contra dano mágico";
        for (int i = 0; i < b.steps.size(); i++) {
            if (i == first[0] + 1 && alt > 0) {
                com.ornnplanner.arena.guide.Guide.Node cond = new com.ornnplanner.arena.guide.Guide.Node();
                cond.kind = "condicao";
                cond.cond = new com.ornnplanner.arena.guide.Guide.Condition();
                cond.cond.type = "inimigos_dano";
                cond.cond.value = "magico";
                cond.cond.count = 2;
                cond.then.add(item(alt));
                cond.otherwise.add(item(b.steps.get(i).itemId));
                v.nodes.add(cond);
                continue;
            }
            v.nodes.add(item(b.steps.get(i).itemId));
        }
        return guides.save(v).id;
    }

    private static com.ornnplanner.arena.guide.Guide.Node item(long id) {
        com.ornnplanner.arena.guide.Guide.Node n = new com.ornnplanner.arena.guide.Guide.Node();
        n.decision = "item";
        n.itemId = id;
        return n;
    }

    @Test
    void report() throws Exception {
        ObjectMapper json = com.ornnplanner.seed.NucleoJson.mapper().enable(SerializationFeature.INDENT_OUTPUT);
        int n = Integer.getInteger("winprob.matches", 0);
        if (n > 0) {
            long t0 = System.nanoTime();
            service.runGenerate(n);
            double secs = (System.nanoTime() - t0) / 1e9;
            System.out.printf("geradas %d partidas (%d decididas) em %.0f s (%.2f s por partida, %d núcleos)%n", n, service.status().kept, secs,
                    secs / n, Runtime.getRuntime().availableProcessors());
        }
        System.out.println("dados: " + service.data());
        Map<String, Object> fit = service.fit();
        Files.createDirectories(Paths.get("target/winprob"));
        json.writeValue(Paths.get("target/winprob/ajuste.json").toFile(), fit);
        System.out.println("ajuste -> target/winprob/ajuste.json em " + fit.get("segundos") + " s");
        String guideOf = System.getProperty("winprob.guide");
        if (guideOf != null) {
            long t0 = System.nanoTime();
            Map<String, Object> out = forks.guideBranches(guideFor(guideOf));
            json.writeValue(Paths.get("target/winprob/guia-" + guideOf.replaceAll("[^A-Za-z]", "") + ".json").toFile(), out);
            System.out.printf("ramos da guia de %s: %.0f s%n", guideOf, (System.nanoTime() - t0) / 1e9);
        }
        String fork = System.getProperty("winprob.fork", "nada");
        if (!"nada".equals(fork)) {
            for (String champion : forks.thesisChampions()) {
                if (System.getProperty("winprob.champion") != null && !System.getProperty("winprob.champion").equals(champion)) {
                    continue;
                }
                long t0 = System.nanoTime();
                Map<String, Object> over = new java.util.LinkedHashMap<>();
                if (System.getProperty("winprob.drafts") != null) {
                    over.put("drafts_por_adversario", Integer.parseInt(System.getProperty("winprob.drafts")));
                }
                if (System.getProperty("winprob.split") != null) {
                    over.put("separar_vida", Boolean.parseBoolean(System.getProperty("winprob.split")));
                }
                Map<String, Object> out = forks.thesisCase(champion, over);
                String file = "target/winprob/tese-" + champion.replaceAll("[^A-Za-z]", "") + ".json";
                json.writeValue(Paths.get(file).toFile(), out);
                System.out.printf("caso da tese, %s: %.0f s -> %s%n", champion, (System.nanoTime() - t0) / 1e9, file);
            }
        }
    }
}
