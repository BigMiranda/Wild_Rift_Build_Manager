package com.ornnplanner.nucleo;

import com.ornnplanner.seed.ChampionBook;
import com.ornnplanner.seed.SeedYaml;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 38: the core's accent stripper ({@link Plain}, the browser has no {@code java.text.Normalizer}) gives what the
 * JDK gives on every name of the seeds the timeline reads, and the champion codes and rune slugs built from it are the
 * ones of the regular-expression way they had before.
 */
class PlainTest {

    private static final String[] SEEDS = {"seed/campeoes_7_3h.yml", "seed/runas_7_3h.yml", "seed/feiticos_7_3h.yml",
            "seed/efeitos_itens_7_3h.yml", "seed/loja_7_3h.yml", "seed/kits_7_3h.yml"};

    @Test
    void theSameAsTheJdkOnEveryNameOfTheSeeds() {
        List<String> names = new ArrayList<>();
        for (String seed : SEEDS) {
            collect(SeedYaml.load(new ClassPathResource(seed)), names);
        }
        assertTrue(names.size() > 1000, "names: " + names.size());
        int accented = 0;
        for (String n : names) {
            String jdk = Normalizer.normalize(n, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            assertEquals(jdk, Plain.strip(n), n);
            accented += jdk.equals(n) ? 0 : 1;
            String code = jdk.replace("'", "").replaceAll("[^A-Za-z0-9]+", "_").replaceAll("^_|_$", "").toUpperCase();
            assertEquals(code, ChampionBook.code(n), n);
        }
        assertTrue(accented > 50, "names with accents: " + accented);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theRuneSlugsAreTheOnesOfTheCompatibilityForm() {
        Map<String, Object> runes = SeedYaml.load(new ClassPathResource("seed/runas_7_3h.yml"));
        List<String> names = new ArrayList<>(((Map<String, Object>) runes.get("fundamentais")).keySet());
        names.addAll(((Map<String, Object>) runes.get("runas")).keySet());
        for (String n : names) {
            String jdk = Normalizer.normalize(n, Normalizer.Form.NFKD).replaceAll("\\p{M}", "");
            assertEquals(jdk, Plain.strip(n), n);
        }
    }

    /** Every key and string value of the tree (names are keys, texts are values: both go through). */
    @SuppressWarnings("unchecked")
    private static void collect(Object node, List<String> out) {
        if (node instanceof Map) {
            for (Map.Entry<Object, Object> e : ((Map<Object, Object>) node).entrySet()) {
                out.add(String.valueOf(e.getKey()));
                collect(e.getValue(), out);
            }
        } else if (node instanceof List) {
            for (Object x : (List<Object>) node) {
                collect(x, out);
            }
        } else if (node instanceof String) {
            out.add((String) node);
        }
    }
}
