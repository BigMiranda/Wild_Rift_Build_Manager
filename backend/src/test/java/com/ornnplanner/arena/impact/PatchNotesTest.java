package com.ornnplanner.arena.impact;

import com.ornnplanner.seed.SeedYaml;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The patch notes in words (seed notas_patches.yml) against what changed in the seeds. */
class PatchNotesTest {

    private static final List<String> IGNORED = List.of("fonte", "marcador", "atualizado", "patch");

    @SuppressWarnings("unchecked")
    private static Set<String> changed(String base, String section, Map<String, Object> note) {
        Set<String> out = new TreeSet<>();
        Map<String, Object> before = section(base, section, String.valueOf(note.get("anterior")));
        Map<String, Object> after = section(base, section, String.valueOf(note.get("patch")));
        for (String name : after.keySet()) {
            if (!SeedDiff.diff(base, Map.of(section, Map.of(name, before.getOrDefault(name, Map.of()))),
                    Map.of(section, Map.of(name, after.get(name))), new SeedDiff.Names(), IGNORED).isEmpty()) {
                out.add(name);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(String base, String section, String patch) {
        return (Map<String, Object>) SeedYaml.load(new ClassPathResource("seed/" + base + "_" + patch.replace('.', '_') + ".yml")).get(section);
    }

    @SuppressWarnings("unchecked")
    private static Set<String> named(Map<String, Object> note, String key) {
        Set<String> out = new TreeSet<>();
        for (Map<String, Object> x : (List<Map<String, Object>>) note.get(key)) {
            out.add(String.valueOf(x.get("nome")));
            List<Map<String, Object>> lines = (List<Map<String, Object>>) x.get("linhas");
            assertFalse(lines.isEmpty());
            for (Map<String, Object> l : lines) {
                assertEquals(2, ((List<?>) l.get("o")).size(), x.get("nome") + ": pt e en");
                assertTrue(List.of("bom", "ruim", "misto").contains(l.get("lado")), String.valueOf(l));
                assertTrue(l.get("de") != null && l.get("para") != null, String.valueOf(l));
            }
        }
        return out;
    }

    @Test
    void theNotesNameWhatChangedInTheSeeds() {
        List<Map<String, Object>> notes = PatchNotes.seed();
        for (Map<String, Object> n : notes) {
            assertEquals(changed("campeoes", "campeoes", n), named(n, "campeoes"));
            assertEquals(changed("loja", "itens", n), named(n, "itens"));
        }
    }

    @Test
    void theNewestNoteIsTheAppsPatch() {
        assertEquals(SeedYaml.load(new ClassPathResource("seed/loja_7_3i.yml")).get("patch"), PatchNotes.seed().get(0).get("patch"));
    }
}
