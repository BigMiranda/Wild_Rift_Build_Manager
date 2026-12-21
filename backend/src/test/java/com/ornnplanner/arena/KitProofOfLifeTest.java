package com.ornnplanner.arena;

import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.seed.ChampionCatalog;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 21.d, part 1: the proof of life of every sheet ({@link KitProofOfLife}). What fails today is "known"
 * ({@code src/test/resources/arena/prova-de-vida-conhecidos.txt}, "champion|part" a line): a fix takes its line out, a new
 * failure breaks the build. {@code -Dkit.proof.write=true} writes the known list again and the matrix to
 * {@code docs/fichas/prova-de-vida.md} (after an intended change).
 */
class KitProofOfLifeTest {

    static final Path KNOWN = Path.of("src/test/resources/arena/prova-de-vida-conhecidos.txt");
    static final Path MATRIX = Path.of("../docs/fichas/prova-de-vida.md");

    private static KitProofOfLife proof;
    private static Map<String, Object> kits;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void load() throws Exception {
        CombatCatalog catalog = new CombatCatalog(com.ornnplanner.seed.SeedYaml.load(new ClassPathResource("seed/combate_7_3h.yml")));
        Map<String, Object> map;
        try (InputStream in = new ClassPathResource("seed/kits_7_3h.yml").getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            kits = (Map<String, Object>) root.get("campeoes");
            map = (Map<String, Object>) root.get("mapa");
        }
        ChampionCatalog champions = new ChampionCatalog(new ClassPathResource("seed/campeoes_7_3h.yml"),
                new ClassPathResource("seed/precos_status.yml"));
        proof = new KitProofOfLife(catalog, map, kits, name -> champions.find(ChampionCatalog.code(name)).orElse(null));
    }

    @Test
    void noFailureOutsideTheKnownList() throws Exception {
        List<KitProofOfLife.Row> rows = proof.all();
        assertEquals(kits.size(), rows.size());
        Set<String> failing = new LinkedHashSet<>();
        for (KitProofOfLife.Row r : rows) {
            r.cells.forEach((part, c) -> {
                if (KitProofOfLife.FAIL.equals(c.mark)) {
                    failing.add(r.champion + "|" + part);
                }
            });
        }
        if (Boolean.getBoolean("kit.proof.write")) {
            List<String> lines = new ArrayList<>();
            lines.add("# Rodada 21.d: falhas conhecidas da prova de vida (KitProofOfLifeTest). Uma correção tira a linha.");
            lines.addAll(failing);
            Files.createDirectories(KNOWN.getParent());
            Files.write(KNOWN, lines, StandardCharsets.UTF_8);
            Files.writeString(MATRIX, "# Prova de vida das fichas (Rodada 21.d)\n\nGerada por `KitProofOfLifeTest` "
                    + "(`-Dkit.proof.write=true`): cada parte do kit em três cenários de " + (int) KitProofOfLife.SECONDS
                    + " s no piloto automático (boneco parado, boneco que anda de lado, 2 x 2 com um aliado). ✔ funciona; "
                    + "⚠ conjura, mas algo falta (acertar, o dano do texto ±5%, o sinal visível, a passiva); ✖ não conjura, não "
                    + "existe, ou declara um efeito que não aplica. 🚩 = assinalado pelo usuário (`data/revisao-fichas.json`), "
                    + "à frente na fila.\n\n" + KitProofOfLife.matrix(rows, flagged()), StandardCharsets.UTF_8);
        }
        Set<String> known = new LinkedHashSet<>();
        if (Files.exists(KNOWN)) {
            for (String l : Files.readAllLines(KNOWN, StandardCharsets.UTF_8)) {
                if (!l.isBlank() && !l.startsWith("#")) {
                    known.add(l.trim());
                }
            }
        }
        List<String> fresh = new ArrayList<>();
        for (String f : failing) {
            if (!known.contains(f)) {
                fresh.add(f);
            }
        }
        List<String> fixed = new ArrayList<>();
        for (String k : known) {
            if (!failing.contains(k)) {
                fixed.add(k);
            }
        }
        if (!fixed.isEmpty()) {
            System.out.println("Prova de vida: corrigidos (tire da lista): " + fixed);
        }
        assertTrue(fresh.isEmpty(), "falhas novas na prova de vida: " + fresh);
    }

    /** The champions the user flagged on Admin › Fichas (the local marks file; none when it is not there). */
    @SuppressWarnings("unchecked")
    static Set<String> flagged() throws java.io.IOException {
        Path file = Path.of("data/revisao-fichas.json");
        Set<String> out = new LinkedHashSet<>();
        if (!Files.exists(file)) {
            return out;
        }
        Map<String, Object> root = new com.fasterxml.jackson.databind.ObjectMapper().readValue(file.toFile(), Map.class);
        Map<String, Object> champions = (Map<String, Object>) root.getOrDefault("campeoes", Map.of());
        champions.forEach((name, v) -> {
            Map<String, Object> m = (Map<String, Object>) v;
            boolean any = Boolean.TRUE.equals(m.get("revisar"));
            Object abs = m.get("habilidades");
            if (abs instanceof Map) {
                for (Object h : ((Map<String, Object>) abs).values()) {
                    any |= h instanceof Map && Boolean.TRUE.equals(((Map<String, Object>) h).get("revisar"));
                }
            }
            if (any) {
                out.add(name);
            }
        });
        return out;
    }

    @Test
    void theProofIsDeterministic() {
        KitProofOfLife.Row a = proof.check("Ornn");
        KitProofOfLife.Row b = proof.check("Ornn");
        for (String p : KitProofOfLife.PARTS) {
            assertEquals(a.cells.get(p).mark, b.cells.get(p).mark, p);
            assertEquals(a.cells.get(p).damage, b.cells.get(p).damage, 1e-9, p);
        }
    }
}
