package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.repo.BuildRepository;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Rodada 22, parts 5 and 7 (opt-in): the report and the note of a saved build read as a guide, on a copy of the database.
 * {@code -Dguide.report=data/ornn-planner.db -Dguide.build=56 [-Dguide.budget=padrao] [-Dguide.out=target/relatorio-guia.json]}
 */
@SpringBootTest(properties = {"server.port=0"})
class GuideReportTest {

    static Path copy;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String src = System.getProperty("guide.report");
        Path dir = Files.createDirectories(Path.of("target", "guia-relatorio"));
        copy = dir.resolve("copia.db");
        if (src != null) {
            Files.copy(Path.of(src), copy, StandardCopyOption.REPLACE_EXISTING);
        }
        r.add("planner.db-path", () -> src == null ? dir.resolve("vazio.db").toString() : copy.toString());
    }

    @Autowired
    GuideMeasureService measure;
    @Autowired
    RealCaseService cases;
    @Autowired
    BuildRepository builds;

    @Test
    void reportOfASavedBuild() throws Exception {
        Assumptions.assumeTrue(System.getProperty("guide.report") != null, "opt-in: -Dguide.report=<db>");
        long id = Long.getLong("guide.build", 56L);
        String budget = System.getProperty("guide.budget", "padrao");
        GuideService.View g = measure.guideOrBuild(null, id);
        BuildData.Build base = builds.findBuild(id).orElseThrow();
        GuideMeasureService.GuideReport rep = measure.report(g, base, cases.budget(budget), budget, 1, null);
        StringBuilder sb = new StringBuilder("# Relatório de " + rep.guide + " (" + rep.champion + ")\n");
        sb.append(String.format(java.util.Locale.ROOT, "nota %.1f, P20 %.1f, %d lutas, %.0f s%n", rep.matrix.note, rep.matrix.p20,
                rep.matrix.fights, rep.seconds));
        for (GuideMeasureService.Section s : rep.sections) {
            sb.append("\n## ").append(s.title).append('\n');
            s.sentences.forEach(x -> sb.append("- ").append(x).append('\n'));
        }
        sb.append("\nPiores casos:\n");
        rep.matrix.worst.forEach(w -> sb.append("- ").append(w).append('\n'));
        sb.append("\nPor adversário: ").append(rep.matrix.report.byOpponent).append('\n');
        sb.append("Por tipo: ").append(rep.matrix.report.byType).append('\n');
        sb.append("Por ritmo: ").append(rep.matrix.report.byPace).append('\n');
        String out = System.getProperty("guide.out", "target/relatorio-guia.md");
        Files.writeString(Path.of(out), sb.toString(), StandardCharsets.UTF_8);
        com.ornnplanner.seed.NucleoJson.mapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(new File(out.replace(".md", ".json")), rep);
        System.out.println(sb);
    }
}
