package com.ornnplanner.arena.draft;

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
 * Rodada 25 (report style, opt-in): the calibration against the real matches on a <b>copy</b> of a database, one set
 * (ajuste by default: the test set is fought once, at the end of the round), with the ruler and, when asked, the noise
 * of a second set of seeds. The whole result goes to a JSON file for the round's analysis.
 *
 * <pre>./mvnw test -Dtest=RealCalibrationReportTest -Dcalib.report=data/ornn-planner.db [-Dcalib.set=ajuste
 * -Dcalib.seeds=3 -Dcalib.noise=true -Dcalib.variant=A|B|C -Dcalib.out=target/calib/ajuste.json]</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "calib.report", matches = ".+")
class RealCalibrationReportTest {

    static final Path COPY = Paths.get("target/calib/copy.db");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Files.createDirectories(COPY.getParent());
        Files.copy(Paths.get(System.getProperty("calib.report")), COPY, StandardCopyOption.REPLACE_EXISTING);
        r.add("planner.db-path", COPY::toString);
    }

    @Autowired
    RealCalibrationService calibration;

    @Test
    void report() throws Exception {
        String set = System.getProperty("calib.set", "ajuste");
        if (System.getProperty("calib.variant") != null) {
            calibration.useVariant(System.getProperty("calib.variant"));
        }
        long t0 = System.nanoTime();
        Map<String, Object> out = calibration.calibrate(Integer.getInteger("calib.seeds", 3), set, Boolean.getBoolean("calib.noise"), null);
        out.put("segundos", Math.round((System.nanoTime() - t0) / 1e9));
        Path p = Paths.get(System.getProperty("calib.out", "target/calib/" + set + ".json"));
        Files.createDirectories(p.toAbsolutePath().getParent());
        com.ornnplanner.seed.NucleoJson.mapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(p.toFile(), out);
        System.out.println("calibração " + set + ": " + out.get("partidas") + " partidas em " + out.get("segundos") + " s -> " + p);
        System.out.println("parcelas: " + out.get("parcelas"));
        System.out.println("régua: " + out.get("regua"));
    }
}
