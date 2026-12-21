package com.ornnplanner.arena.purpose;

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
 * Rodada 34, part 6 (report style, opt-in): the guide proof on a <b>copy</b>: the champion's AI guide built on the
 * training seed and measured on the proof seed, with the four points, the exits and the branches, written as JSON.
 *
 * <pre>./mvnw test -Dtest=GuideProofReportTest -Dguide.proof=data/ornn-planner.db
 *   [-Dguide.proof.champion=Ornn -Dguide.proof.out=target/guias/prova.json]</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "guide.proof", matches = ".+")
class GuideProofReportTest {

    static final Path COPY = Paths.get("target/guias/copy.db");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Files.createDirectories(COPY.getParent());
        Files.copy(Paths.get(System.getProperty("guide.proof")), COPY, StandardCopyOption.REPLACE_EXISTING);
        r.add("planner.db-path", COPY::toString);
    }

    @Autowired
    GuideCampaignService campaign;

    @Test
    void proof() throws IOException {
        String champion = System.getProperty("guide.proof.champion", campaign.proofChampion());
        long t0 = System.nanoTime();
        Map<String, Object> out = campaign.proof(champion, null);
        Path file = Paths.get(System.getProperty("guide.proof.out", "target/guias/prova.json"));
        Files.createDirectories(file.toAbsolutePath().getParent());
        com.ornnplanner.seed.NucleoJson.mapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(file.toFile(), out);
        System.out.println("PROVA " + champion + ": passou=" + out.get("passou") + " em " + (System.nanoTime() - t0) / 1e9 + " s");
        System.out.println("PONTOS " + out.get("pontos"));
        System.out.println("RAMOS " + out.get("ramos"));
        if (!Boolean.TRUE.equals(out.get("passou"))) {
            // part 6: the guide the campaign gives when the proof does not pass (style exits, no branches)
            Map<String, Object> fallback = campaign.build(champion, 1, null, true);
            fallback.remove("base");
            Path f2 = Paths.get(System.getProperty("guide.proof.fallback", "target/guias/reserva.json"));
            com.ornnplanner.seed.NucleoJson.mapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(f2.toFile(), fallback);
            System.out.println("RESERVA " + champion + ": " + ((com.ornnplanner.arena.guide.GuideService.View) fallback.get("guia")).saidas.size() + " saídas");
        }
    }
}
