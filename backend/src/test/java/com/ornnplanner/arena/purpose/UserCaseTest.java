package com.ornnplanner.arena.purpose;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 22, part 6: the user's case of the screenshot (docs/casos/caso-ornn-21min-akshan.yml) as a fixed test. With the
 * same seeds, the order of the candidates does not change between runs unless the sheets or the AIs change; then the
 * test shows the difference for review ({@code -Dcase.write=true} records the new order, saying so). No meta: the "?"
 * champions are resolved the same way everywhere.
 */
@SpringBootTest(properties = {"server.port=0", "planner.meta-path=./target/sem-meta/meta.json"})
class UserCaseTest {

    static final Path CASE = Path.of("../docs/casos/caso-ornn-21min-akshan.yml");
    static final Path ORDER = Path.of("src/test/resources/casos/caso-ornn-akshan-ordem.txt");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("user-case").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    UserCaseService cases;

    @Test
    void theCandidatesKeepTheirOrder() throws Exception {
        Assumptions.assumeTrue(Files.exists(CASE), "o caso do usuário não está no repositório");
        UserCaseService.Settings set = new UserCaseService.Settings();
        set.seeds = 2;
        set.search = false;
        set.later = false;
        UserCaseService.Report rep = cases.run(CASE, set);
        assertEquals(2, rep.candidates.size());
        assertTrue(rep.allies.stream().anyMatch(p -> "Ornn".equals(p.champion)));
        List<String> lines = new ArrayList<>();
        StringBuilder detail = new StringBuilder();
        for (UserCaseService.Candidate k : rep.candidates) {
            lines.add(k.label);
            detail.append(String.format(Locale.ROOT, "%s %.3f %s; ", k.label, k.score, k.now));
        }
        if (Boolean.getBoolean("case.write") || !Files.exists(ORDER)) {
            Files.createDirectories(ORDER.getParent());
            Files.write(ORDER, lines, StandardCharsets.UTF_8);
        }
        List<String> saved = Files.readAllLines(ORDER, StandardCharsets.UTF_8);
        assertEquals(saved, lines, "a ordem dos candidatos mudou (fichas ou IAs?): " + detail);
    }

    /** The whole case with the search and the enemies' progression (opt-in: -Dcase.report=true), written for the doc. */
    @Test
    void theWholeCase() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean("case.report"), "opt-in: -Dcase.report=true");
        UserCaseService.Report rep = cases.run(CASE, new UserCaseService.Settings());
        StringBuilder sb = new StringBuilder("# Caso do usuário: Ornn aos 21:36 contra o Akshan\n\n");
        sb.append("Campeões a confirmar: ").append(rep.toConfirm).append("\n\n");
        sb.append("| candidato | bota e 2 últimos | nota | vivo 1x2 (s) | segura | inicia | vitória 5x5 | vivo aos 25 | vitória aos 25 |\n|---|---|---|---|---|---|---|---|---|\n");
        for (UserCaseService.Candidate k : rep.candidates) {
            sb.append(String.format(Locale.ROOT, "| %s | %s | %.0f | %.1f | %.2f | %.0f%% | %.0f%% | %s | %s |%n", k.label, String.join(", ", k.free),
                    100 * k.score, k.now.get("vivo_2x1"), k.now.get("segura"), 100 * k.now.get("inicia"), 100 * k.now.get("vitoria"),
                    k.later.isEmpty() ? "—" : String.format(Locale.ROOT, "%.1f", k.later.get("vivo_2x1")),
                    k.later.isEmpty() ? "—" : String.format(Locale.ROOT, "%.0f%%", 100 * k.later.get("vitoria"))));
        }
        sb.append("\nPrimeira compra: ").append(rep.firstPurchase).append("\n\n");
        rep.sentences.forEach(s -> sb.append("- ").append(s).append('\n'));
        rep.notes.forEach(s -> sb.append("- ").append(s).append('\n'));
        sb.append(String.format(Locale.ROOT, "%n%d lutas, %.0f s%n", rep.fights, rep.seconds));
        Files.writeString(Path.of("target/caso-ornn.md"), sb.toString(), StandardCharsets.UTF_8);
        System.out.println(sb);
    }
}
