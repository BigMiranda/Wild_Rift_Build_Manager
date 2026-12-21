package com.ornnplanner.engine;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.fight.BuildArchetypes;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Official classes, the profile computed from the sheets and the archetypes of builds (the seed's catalog, a new database). */
@SpringBootTest(properties = {"server.port=0"})
class ClassificationTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("classification").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    private static final Set<String> CLASSES = Set.of("Controlador", "Lutador", "Mago", "Atirador", "Assassino", "Tanque", "Especialista");
    private static final Set<String> ROLES = Set.of("Tanque", "Lutador", "Assassino", "Mago", "Atirador", "Suporte");
    private static final Set<String> LANES = Set.of("Barão", "Selva", "Meio", "Dragão", "Suporte");

    @Autowired
    ChampionProfiles profiles;
    @Autowired
    BuildArchetypes archetypes;
    @Autowired
    PlannerService planner;

    private final Map<String, Long> ids = new LinkedHashMap<>();

    @BeforeEach
    void names() {
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
    }

    private BuildData.Build build(String unit, String... items) {
        BuildData.Build b = new BuildData.Build();
        b.name = "teste";
        b.unitCode = unit;
        b.goldPerMin = 3000;
        b.xpPerMin = 800;
        b.steps = new ArrayList<>();
        for (String i : items) {
            assertNotNull(ids.get(i), i);
            b.steps.add(new BuildData.Step(ids.get(i), true));
        }
        return b;
    }

    /** Every champion has a class, a role, a lane and a source, all from the lists of the game. */
    @Test
    void everyChampionHasItsClassesRolesAndLanes() {
        List<ChampionProfiles.Profile> all = profiles.all();
        assertEquals(144, all.size());   // 7.3f: + Sylas; 7.3g: + Rek'Sai
        for (ChampionProfiles.Profile p : all) {
            assertFalse(p.classes.isEmpty(), p.name);
            assertTrue(CLASSES.containsAll(p.mainClasses), p.name + ": " + p.mainClasses);
            assertTrue(!p.roles.isEmpty() && ROLES.containsAll(p.roles), p.name + ": " + p.roles);
            assertTrue(!p.lanes.isEmpty() && LANES.containsAll(p.lanes), p.name + ": " + p.lanes);
            assertNotNull(p.source, p.name);
            assertTrue(p.attackRange > 0, p.name);
        }
    }

    /** The profile reads the sheet: a tank's health, a marksman's range, a mage's magic damage, the ability ranges of a kit. */
    /** Rodada 25, part 4: with its sheet, Rek'Sai keeps the seed's class (Lutador / Mergulhador): no rule by name. */
    @Test
    void reksaisSheetKeepsTheSeedsClass() {
        ChampionProfiles.Profile p = profiles.of("Rek'Sai");
        assertNotNull(p.abilityRange, "it has a sheet in the arena");
        assertEquals(List.of("Lutador"), p.mainClasses);
        assertTrue(p.subclasses.contains("Mergulhador"), "subclasses: " + p.subclasses);
        assertTrue(p.physical > 0.5, "physical damage: " + p.physical);
    }

    @Test
    void theProfileReadsTheSheets() {
        ChampionProfiles.Profile ornn = profiles.of("Ornn");
        assertTrue(ornn.mainClasses.contains("Tanque"));
        assertTrue(ornn.control.getOrDefault("arremesso", 0) > 0, "knocks up: " + ornn.control);
        assertNotNull(ornn.abilityRange, "it has a sheet in the arena");
        ChampionProfiles.Profile mage = profiles.of("Syndra");
        assertTrue(mage.magic > 0.5, "magic damage: " + mage.magic);
        assertTrue(mage.attackRange > 400);
        assertTrue(profiles.of("Vayne").physical > 0.5);
        assertTrue(ornn.healthLv15 > profiles.of("Vayne").healthLv15);
        assertEquals("Tanque", ornn.suggested);
        assertEquals("Atirador", profiles.of("Caitlyn").suggested);
        assertEquals("Mago", profiles.of("Syndra").suggested);
        assertEquals(List.of("Mago"), profiles.classesOf("Norra"), "a Wild Rift champion, from its WR page");
    }

    /**
     * Rodada 14: every champion has a subclass: the wiki's, "Atirador" for a marksman, or the nearest subclass's by the
     * profile when the wiki gives none.
     */
    @Test
    void everyChampionHasASubclass() {
        StringBuilder derived = new StringBuilder();
        for (ChampionProfiles.Profile p : profiles.all()) {
            assertFalse(p.subclasses.isEmpty(), p.name);
            assertNotNull(p.subclassSource, p.name);
            if ("perfil".equals(p.subclassSource)) {
                derived.append(p.name).append(" ").append(p.classes).append(" -> ").append(p.subclassDistance).append(System.lineSeparator());
            }
        }
        System.out.println("subclasses pelo perfil: " + System.lineSeparator() + derived);
        assertEquals(List.of("Colosso"), profiles.subclassesOf("Aatrox"));
        assertEquals(List.of("Atirador"), profiles.subclassesOf("Caitlyn"));
        assertEquals("wiki", profiles.of("Ornn").subclassSource);
        assertTrue(profiles.subclassesOf("nobody").isEmpty());
    }

    /** By thresholds of stats and kinds of effects. */
    /** The sheets of the first batch: the profile reads them, and matches the official class or says it does not. */
    @Test
    void theFirstBatchSheetsMatchTheirClassOrWarn() {
        StringBuilder report = new StringBuilder();
        for (String c : FichasLote1Test.LOTE) {
            ChampionProfiles.Profile p = profiles.of(c);
            assertNotNull(p, c);
            assertNotNull(p.abilityRange, c + ": the profile reads its sheet");
            boolean matches = p.mainClasses.contains(p.suggested);
            assertNotNull(p.suggested, c);
            assertFalse(matches && p.divergent, c + ": a warning only when the class differs");
            report.append(String.format("%-12s oficial %-24s calculada %-12s %s%n", c, p.mainClasses, p.suggested,
                    matches ? "bate" : p.divergent ? "AVISO (divergente)" : "próxima"));
        }
        System.out.print(report);
    }

    @Test
    void archetypesComeFromTheStatsAndEffects() {
        assertEquals("tanque", archetypes.of(build("ORNN", "Coração de Aço", "Armadura de Espinhos", "Presságio de Randuin"), 25.0).key);
        assertEquals("critico", archetypes.of(build("VAYNE", "Gume do Infinito", "Canhão Fumegante", "Lembranças do Lorde Dominik"), 25.0).key);
        assertEquals("mago_continuo", archetypes.of(build("RUMBLE", "Tormento de Liandry", "Cajado do Vazio"), 25.0).key);
        BuildArchetypes.Archetype tank = archetypes.of(build("ORNN", "Armadura de Espinhos", "Presságio de Randuin"), 25.0);
        assertNotNull(tank.detail, "a tank says what it stacks");
        assertTrue(tank.shares.get("defesa") >= 0.6, "shares: " + tank.shares);
    }

    private String ofItems(String... names) {
        List<Model.ItemDef> defs = new ArrayList<>();
        for (String n : names) {
            assertNotNull(ids.get(n), n);
            defs.add(planner.referenceData().items.get(ids.get(n)));
        }
        return archetypes.ofItems(defs).key;
    }

    /** The user's examples of 18/12/2026: burst and sustained mages, the AD caster and the supports with few healing stats. */
    @Test
    void theUsersExamplesGetTheArchetypeTheySaid() {
        assertEquals("mago_explosivo", ofItems("Aurora e Crepúsculo", "Dente de Na'Shor"));
        assertEquals("mago_explosivo", ofItems("Ápice da Tempestade", "Orbe do Infinito"));
        assertEquals("mago_explosivo", ofItems("Perdição de Lich", "Orbe do Infinito", "Capuz da Morte de Rabadon"));
        assertEquals("mago_explosivo", ofItems("Eco de Luden", "Orbe do Infinito"));
        assertEquals("mago_continuo", ofItems("Bastão das Eras", "Perdição de Lich"), "a partly tank build");
        assertEquals("mago_continuo", ofItems("Bastão das Eras", "Perdição de Lich", "Ampulheta de Zhonya", "Capuz da Morte de Rabadon"));
        assertEquals("mago_continuo", ofItems("Bastão das Eras", "Cajado do Arcanjo"));
        assertEquals("mago_continuo", ofItems("Abraço de Seraph", "Bastão das Eras", "Capuz da Morte de Rabadon"));
        assertEquals("mago_continuo", ofItems("Tocha de Chamas Negras", "Tormento de Liandry"));
        assertEquals("adcaster", ofItems("Muramana", "Força da Trindade"));
        assertEquals("adcaster", ofItems("Muramana", "Força da Trindade", "Rancor de Serylda", "Lança de Shojin"));
        assertEquals("adcaster", ofItems("Muramana", "Colhedor de Essência", "Rancor de Serylda"));
        assertEquals("letalidade", ofItems("Muramana", "Presa da Serpente", "Rancor de Serylda"), "no Spellblade: an assassin's");
        assertEquals("ao_acertar", ofItems("Muramana", "Força da Trindade", "Lâmina da Fúria de Guinsoo", "Espada do Rei Destruído"));
        assertEquals("lutador", ofItems("Muramana", "Força da Trindade", "Quebracascos", "Dança da Morte", "Passos de Mercúrio"));
        assertEquals("suporte", ofItems("Foice da Névoa Negra", "Ecos de Helia"));
        assertEquals("suporte", ofItems("Foice da Névoa Negra", "Ecos de Helia", "Morellonomicon"));
        assertEquals("suporte", ofItems("Bastião da Montanha", "Turíbulo Ardente", "Juramento do Cavaleiro", "Medalhão dos Solari de Ferro"));
        assertEquals("tanque", ofItems("Bastião da Montanha", "Virtude Radiante", "Medalhão dos Solari de Ferro"));
        assertEquals("mago_explosivo", ofItems("Foice da Névoa Negra", "Eco de Luden", "Orbe do Infinito"), "a damage support");
    }

    /** The distance to an archetype is 0 only for a build that is it, with any of its rules. */
    @Test
    void theDistanceIsZeroOnlyForTheBuildsOwnArchetype() {
        for (List<String> names : List.of(List.of("Muramana", "Força da Trindade"), List.of("Foice da Névoa Negra", "Ecos de Helia"),
                List.of("Bastão das Eras", "Perdição de Lich"), List.of("Bastão das Eras", "Cajado do Arcanjo"),
                List.of("Perdição de Lich", "Orbe do Infinito"), List.of("Gume do Infinito", "Canhão Fumegante"),
                List.of("Capuz da Morte de Rabadon", "Cajado do Vazio"), List.of("Coração de Aço", "Armadura de Espinhos"))) {
            List<Model.ItemDef> defs = new ArrayList<>();
            names.forEach(n -> defs.add(planner.referenceData().items.get(ids.get(n))));
            BuildArchetypes.Archetype a = archetypes.ofItems(defs);
            for (String key : archetypes.names().keySet()) {
                double d = archetypes.distance(a, key);
                assertTrue(key.equals(a.key) ? d == 0 : d > 0, names + " is " + a.key + ", distance to " + key + ": " + d);
            }
        }
    }
}
