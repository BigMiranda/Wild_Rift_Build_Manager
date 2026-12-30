package com.ornnplanner.arena.signature;

import com.ornnplanner.seed.SeedYaml;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The measured signatures: every champion at every minute, shares that add up, and the patch and protocol of today. */
class SignatureCatalogTest {

    @Test
    void everyChampionIsMeasuredWithTodaysProtocol() {
        SignatureCatalog catalog = new SignatureCatalog(new ClassPathResource("seed/assinatura_medida_7_3i.yml"));
        Map<String, Object> protocol = SeedYaml.load(new ClassPathResource("seed/assinatura_7_3i.yml"));
        Map<String, Object> champions = SignatureFights.map(SeedYaml.load(new ClassPathResource("seed/campeoes_7_3i.yml")).get("campeoes"));
        assertEquals(champions.keySet(), catalog.champions().keySet());
        for (String c : champions.keySet()) {
            Map<String, Object> s = catalog.of(c);
            assertEquals(protocol.get("patch"), s.get("patch"));
            Map<String, Object> minutes = SignatureFights.map(s.get("minutos"));
            assertEquals(3, minutes.size(), c);
            minutes.forEach((m, v) -> {
                for (String group : new String[]{"tipo", "cresce", "sobrevive"}) {
                    double sum = SignatureFights.map(SignatureFights.map(v).get(group)).values().stream().mapToDouble(SignatureFights::num).sum();
                    assertTrue(Math.abs(sum - 1) < 0.002, c + " " + m + " " + group + " " + sum);
                }
            });
        }
        assertEquals(null, catalog.of("Ninguém"));
    }
}
