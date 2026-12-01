package com.ornnplanner.arena.purpose;

import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 22, part 1: a build's purpose, on the real catalog (a fresh database). */
@SpringBootTest(properties = {"server.port=0"})
class PurposeTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("purpose").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    PurposeService purposes;
    @Autowired
    PlannerService planner;
    @Autowired
    ChampionProfiles profiles;

    private long id(String name) {
        return planner.itemViews().stream().filter(i -> name.equals(i.name)).findFirst().orElseThrow(() -> new AssertionError(name)).id;
    }

    private List<Long> ids(String... names) {
        List<Long> out = new ArrayList<>();
        for (String n : names) {
            out.add(id(n));
        }
        return out;
    }

    /** The marksman who attacks the most and the mage who attacks the least (chosen by the profile, not by name). */
    private String marksman() {
        return profiles.all().stream().filter(p -> p.mainClasses.contains("Atirador") && p.attackDps + p.abilityDps > 0)
                .max(Comparator.comparingDouble(p -> p.attackDps / (p.attackDps + p.abilityDps))).orElseThrow().name;
    }

    private String mage() {
        return profiles.all().stream().filter(p -> p.mainClasses.contains("Mago") && p.attackDps + p.abilityDps > 0)
                .min(Comparator.comparingDouble(p -> p.attackDps / (p.attackDps + p.abilityDps))).orElseThrow().name;
    }

    @Test
    void ornnIsAFrontlineInitiator() {
        List<String> keys = new ArrayList<>();
        purposes.purposesOf("Ornn").forEach(f -> keys.add(f.key));
        assertTrue(keys.contains("linha_de_frente_que_inicia"), keys.toString());
    }

    @Test
    void aMarksmanGetsNoDefensiveFirstItemWithoutAContextThatAsks() {
        String adc = marksman();
        List<String> keys = new ArrayList<>();
        purposes.purposesOf(adc).forEach(f -> keys.add(f.key));
        assertTrue(keys.contains("dano_sustentado_ataques"), adc + " " + keys);
        PurposeModel.Coherence normal = purposes.coherence(adc, ids("Gume do Infinito", "Mata-Cráquens", "Anjo Guardião"), Set.of());
        PurposeModel.Coherence angelFirst = purposes.coherence(adc, ids("Anjo Guardião", "Gume do Infinito", "Mata-Cráquens"), Set.of());
        assertNotNull(normal);
        assertTrue(angelFirst.score < normal.score, angelFirst.score + " vs " + normal.score);
        assertTrue(angelFirst.flags.stream().anyMatch(f -> f.startsWith("1º item")), angelFirst.flags.toString());
        assertTrue(normal.flags.stream().noneMatch(f -> f.startsWith("1º item")), normal.flags.toString());
        // the search: equal measured scores, the Angel-first kit goes behind (and stays out of purpose if incoherent)
        assertTrue(normal.coherent, "IE first is coherent: " + normal.score);
    }

    @Test
    void terminusIsWorthLessOnAChampionThatBarelyAttacks() {
        PurposeModel model = purposes.model();
        PurposeModel.Item terminus = purposes.order(List.of(id("Terminus"))).get(0);
        PurposeModel.Champion adc = purposes.champion(marksman());
        PurposeModel.Champion mage = purposes.champion(mage());
        double onAdc = model.read(adc, "dano_sustentado_ataques", terminus, purposes.prices()).efficiency;
        double onMage = model.read(mage, "dano_continuo_habilidades", terminus, purposes.prices()).efficiency;
        assertTrue(onMage < 0.5 * onAdc, onMage + " vs " + onAdc);
        // the raw stats are the same: only what the champion converts changes
        assertEquals(model.read(adc, "dano_sustentado_ataques", terminus, purposes.prices()).raw,
                model.read(mage, "dano_continuo_habilidades", terminus, purposes.prices()).raw, 1e-6);
    }

    @Test
    void theSearchPutsAnIncoherentBuildAheadOnlyByAMargin() {
        class K implements PurposeModel.Ranked {
            final String name;
            final double s;
            final boolean c;

            K(String name, double s, boolean c) {
                this.name = name;
                this.s = s;
                this.c = c;
            }

            public double score() {
                return s;
            }

            public boolean coherent() {
                return c;
            }
        }
        double m = purposes.model().margin();
        List<K> ranked = List.of(new K("fora, pouco melhor", 60 + m / 2, false), new K("coerente", 60, true),
                new K("fora, muito melhor", 70 + 2 * m, false));
        List<K> out = PurposeModel.rank(ranked, m);
        assertEquals("fora, muito melhor", out.get(0).name);
        assertEquals("coerente", out.get(1).name);
        assertEquals("fora, pouco melhor", out.get(2).name);
        assertFalse(out.get(2).c);
    }
}
