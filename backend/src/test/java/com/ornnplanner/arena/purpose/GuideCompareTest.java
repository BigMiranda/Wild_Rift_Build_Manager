package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rodada 22, part 7 (opt-in): the user's case of the Heartsteel against damage by % of max health. Three Ornn guides on
 * the same cases and seeds: A the standard Heartsteel guide; B = A + "an enemy with % max health damage" -> kill first
 * (Heartsteel + Sunfire + anti-heal); C = A + the same branch -> shields that scale with health (Rookern + the evolved
 * armor boots). Also the time of one guide in the quick and the complete budget.
 * {@code -Dguide.compare=data/ornn-planner.db [-Dguide.budget=padrao] [-Dguide.time=true]}
 */
@SpringBootTest(properties = {"server.port=0"})
class GuideCompareTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String src = System.getProperty("guide.compare");
        Path dir = Files.createDirectories(Path.of("target", "guia-compara"));
        Path copy = dir.resolve("copia.db");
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
    PlannerService planner;

    private Guide.Node item(String name) {
        Guide.Node n = new Guide.Node();
        var it = planner.itemViews().stream().filter(i -> name.equals(i.name)).findFirst().orElseThrow(() -> new AssertionError(name));
        n.itemId = it.id;
        n.decision = it.tabs.contains("Botas") ? "bota" : "item";
        return n;
    }

    private List<Guide.Node> path(String... names) {
        List<Guide.Node> out = new ArrayList<>();
        for (String n : names) {
            out.add(item(n));
        }
        return out;
    }

    private GuideService.View guide(String name, List<Guide.Node> branch) {
        GuideService.View v = new GuideService.View();
        v.unitCode = "ORNN";
        v.name = name;
        List<Guide.Node> core = path("Coração de Aço", "Passos de Mercúrio", "Desespero Eterno", "Força da Natureza", "Armadura de Espinhos", "Manto da Aurora");
        if (branch == null) {
            v.nodes = core;
            return v;
        }
        Guide.Node c = new Guide.Node();
        c.kind = "condicao";
        c.cond = new Guide.Condition();
        c.cond.type = "inimigos_mecanica";
        c.cond.value = "dano_pct_vida,dano_pct_vida_itens";
        c.cond.count = 1;
        c.then = branch;
        c.otherwise = core;
        v.nodes = Guide.normalize(new ArrayList<>(List.of(c)));
        return v;
    }

    @Test
    void threeOrnnGuidesAgainstPercentHealthDamage() throws Exception {
        Assumptions.assumeTrue(System.getProperty("guide.compare") != null, "opt-in: -Dguide.compare=<db>");
        String budget = System.getProperty("guide.budget", "padrao");
        GuideService.View a = guide("A: Coração de Aço padrão", null);
        GuideService.View b = guide("B: A + matar antes", path("Coração de Aço", "Passos de Mercúrio", "Égide de Fogo Solar", "Armadura de Espinhos", "Desespero Eterno", "Força da Natureza"));
        GuideService.View c = guide("C: A + escudo proporcional à Vida", path("Coração de Aço", "Mobilização Blindada", "Rookern Lamúrico", "Desespero Eterno", "Força da Natureza", "Armadura de Espinhos"));
        BuildData.Build base = new BuildData.Build();
        base.unitCode = "ORNN";
        base.name = "Ornn (base das guias)";
        base.goldPerMin = 650;
        base.xpPerMin = 650;
        StringBuilder sb = new StringBuilder("# Três guias do Ornn contra dano em % da Vida máxima (orçamento " + budget + ")\n\n");
        GuideMeasureService.Comparison cmp = measure.compare(List.of(a, b, c), base, cases.budget(budget), 1, null);
        assertEquals(3, cmp.matrices.size());
        sb.append("| guia | nota | P20 | núcleo sozinho | ramo escolhido em | ramo melhor que o núcleo | falta ramo | casos que vence |\n|---|---|---|---|---|---|---|---|\n");
        for (GuideMeasureService.Matrix m : cmp.matrices) {
            sb.append(String.format(Locale.ROOT, "| %s | %.1f | %.1f | %s | %d | %d | %d | %d |%n", m.guide, m.note, m.p20,
                    m.coreNote == null ? "—" : String.format(Locale.ROOT, "%.1f", m.coreNote), m.branchCases, m.branchBetter, m.missing,
                    cmp.wins.getOrDefault(m.guide, 0)));
        }
        sb.append("\nPor caminho:\n");
        for (GuideMeasureService.Matrix m : cmp.matrices) {
            sb.append("- ").append(m.guide).append(": ").append(m.byPath).append(" (casos ").append(m.casesByPath).append(")\n");
            m.suggestions.forEach(s -> sb.append("  - ").append(s).append('\n'));
        }
        sb.append("\nOnde mais diferem:\n");
        cmp.differ.forEach(d -> sb.append("- ").append(d).append('\n'));
        sb.append(String.format(Locale.ROOT, "%n%.0f s no total%n", cmp.seconds));
        if (Boolean.getBoolean("guide.time")) {
            for (String bn : List.of("rapido", "completo")) {
                long t0 = System.nanoTime();
                GuideMeasureService.Matrix m = measure.matrix(a, base, null, null, cases.budget(bn), 7, false, null);
                sb.append(String.format(Locale.ROOT, "Tempo da guia A no orçamento %s: %d lutas em %.0f s (nota %.1f)%n", bn, m.fights,
                        (System.nanoTime() - t0) / 1e9, m.note));
            }
        }
        Files.writeString(Path.of("target/guias-ornn.md"), sb.toString(), StandardCharsets.UTF_8);
        System.out.println(sb);
    }
}
