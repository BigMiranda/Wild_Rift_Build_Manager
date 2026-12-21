package com.ornnplanner.engine;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.atlas.AtlasCatalog;
import com.ornnplanner.arena.atlas.AtlasModel;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.RuneCatalog;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The shop's exclusive groups on the seed's catalog (item 9b of the queue: the two items with Imolar, which come out of
 * the same component, are one group). The groups live in the seed; the checks here name the items only as test data.
 */
@SpringBootTest(properties = {"server.port=0"})
class ExclusiveGroupsTest {

    static final String AEGIS = "Égide de Fogo Solar";
    static final String HOLLOW = "Resplendor Vazio";

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("exclusive-groups").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    PlannerService planner;
    @Autowired
    BuildRepository builds;
    @Autowired
    CombatCatalog combat;
    @Autowired
    RuneCatalog runes;
    @Autowired
    com.ornnplanner.arena.fight.FighterBuilder fighters;

    private final Map<String, Long> ids = new LinkedHashMap<>();

    @BeforeEach
    void names() {
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
    }

    private BuildData.Build build(String... items) {
        BuildData.Build b = new BuildData.Build();
        b.name = "dois de Imolar";
        b.unitCode = "ORNN";
        b.goldPerMin = 800;
        b.xpPerMin = 700;
        b.steps = new ArrayList<>();
        for (String i : items) {
            b.steps.add(new BuildData.Step(ids.get(i), true));
        }
        return b;
    }

    private static Model.TimelineStep stepOf(Model.TimelineResult t, String item) {
        return t.steps.stream().filter(s -> item.equals(s.itemName) && !s.implied).findFirst().orElseThrow();
    }

    /** The seed puts both in one group, and the component they come from stays out of it (the user did not confirm it). */
    @Test
    void theTwoImolarItemsShareOneGroup() {
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        assertEquals(List.of("Imolar"), items.get(ids.get(AEGIS)).exclusiveGroups);
        assertEquals(List.of("Imolar"), items.get(ids.get(HOLLOW)).exclusiveGroups);
        assertTrue(items.get(ids.get("Brasa de Bami")).exclusiveGroups.isEmpty());
    }

    /**
     * Buying the second after the first breaks the shop's rule, with the reason (the group and the two items). This is
     * the check the shop screen shows, and the one the calculator and the Discovery refuse an order or a kit by.
     */
    @Test
    void theSecondImolarItemIsRefusedWithTheReason() {
        Model.TimelineResult t = planner.calculate(build(AEGIS, HOLLOW));
        assertTrue(stepOf(t, AEGIS).violations.isEmpty());
        List<Model.Violation> v = stepOf(t, HOLLOW).violations;
        assertEquals(1, v.size(), v.toString());
        assertEquals("exclusive", v.get(0).code);
        assertEquals("Imolar", v.get(0).group);
        assertEquals(Set.of(AEGIS, HOLLOW), new HashSet<>(v.get(0).items));
        // one of them with the component is fine
        Model.TimelineResult ok = planner.calculate(build(AEGIS, "Brasa de Bami"));
        ok.steps.forEach(s -> assertTrue(s.violations.isEmpty(), s.itemName + " " + s.violations));
    }

    /** The Atlas never fights the two together: their conditions share the group's tag, which it never pairs. */
    @Test
    void theAtlasNeverPairsThem() {
        AtlasCatalog catalog = new AtlasCatalog(planner, combat, runes);
        List<AtlasModel.Condition> cs = catalog.conditions(build(), List.of("passiva"));
        AtlasModel.Condition a = cs.stream().filter(c -> AEGIS.equals(c.name)).findFirst().orElseThrow();
        AtlasModel.Condition h = cs.stream().filter(c -> HOLLOW.equals(c.name)).findFirst().orElseThrow();
        assertTrue(a.exclusive.contains("grupo:Imolar"), a.exclusive.toString());
        assertTrue(h.exclusive.contains("grupo:Imolar"), h.exclusive.toString());
    }

    /** A saved build holding both still opens, whole and unchanged, with the rule's warning on the second. */
    @Test
    void aSavedBuildWithBothOpensWithTheWarning() {
        BuildData.Build b = build(AEGIS, HOLLOW);
        b.folderId = builds.insertFolder("Pasta");
        long id = builds.insertBuild(b);
        BuildData.Build saved = builds.findBuild(id).orElseThrow();
        assertEquals(List.of(ids.get(AEGIS), ids.get(HOLLOW)), saved.steps.stream().map(s -> s.itemId).collect(java.util.stream.Collectors.toList()));
        Model.TimelineResult t = planner.calculate(saved);
        assertTrue(t.ignored.isEmpty());
        assertFalse(stepOf(t, HOLLOW).violations.isEmpty());
        assertTrue(stepOf(t, HOLLOW).inventory.containsAll(List.of(AEGIS, HOLLOW)));
    }

    /**
     * The user's answer of 21/12/2026: with a Spell Shield item (Anular) the shop sells no other one, not even the
     * component; two Brasas de Bami can be bought, but only the first burns.
     */
    @Test
    void theSpellShieldItemsShareOneGroupWithTheComponent() {
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        for (String n : List.of("Véu da Banshee", "Limiar da Noite", "Barreira Verdejante")) {
            assertEquals(List.of("Anular"), items.get(ids.get(n)).exclusiveGroups, n);
        }
        List<Model.Violation> v = stepOf(planner.calculate(build("Limiar da Noite", "Barreira Verdejante")), "Barreira Verdejante").violations;
        assertEquals(1, v.size(), v.toString());
        assertEquals("Anular", v.get(0).group);
        // the Banshee built from its own Barreira is fine (the component goes into it)
        planner.calculate(build("Barreira Verdejante", "Véu da Banshee")).steps.forEach(s -> assertTrue(s.violations.isEmpty(), s.itemName + " " + s.violations));
    }

    @Test
    void theDeadMansPlateAndYoumuuShareMomentum() {
        List<Model.Violation> v = stepOf(planner.calculate(build("Couraça do Defunto", "Lâmina Fantasma de Youmuu")), "Lâmina Fantasma de Youmuu").violations;
        assertEquals(1, v.size(), v.toString());
        assertEquals("Embalo", v.get(0).group);
    }

    @Test
    void onlyTheFirstBrasaBurns() {
        com.ornnplanner.arena.fight.FighterBuilder.Combatant one = new com.ornnplanner.arena.fight.FighterBuilder.Combatant();
        one.build = build(AEGIS, "Brasa de Bami");
        one.minute = 30.0;
        com.ornnplanner.arena.fight.FighterBuilder.Combatant two = new com.ornnplanner.arena.fight.FighterBuilder.Combatant();
        two.build = build(AEGIS, "Brasa de Bami", "Brasa de Bami");
        two.minute = 30.0;
        long b1 = fighters.arenaBuild(one, Set.of()).fighter.effects.stream().filter(e -> "Brasa de Bami".equals(e.item)).count();
        long b2 = fighters.arenaBuild(two, Set.of()).fighter.effects.stream().filter(e -> "Brasa de Bami".equals(e.item)).count();
        long aegis = fighters.arenaBuild(two, Set.of()).fighter.effects.stream().filter(e -> AEGIS.equals(e.item)).count();
        assertEquals(1, b1, "the Brasa burns beside the Égide");
        assertEquals(1, b2, "a second Brasa does not burn again");
        assertEquals(1, aegis);
    }
}
