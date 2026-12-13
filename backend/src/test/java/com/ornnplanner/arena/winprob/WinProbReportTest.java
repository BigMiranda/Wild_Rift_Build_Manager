package com.ornnplanner.arena.winprob;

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
 * -Dwinprob.fork=tese|custo|nada]</pre>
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

    @Test
    void report() throws Exception {
        ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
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
    }
}
