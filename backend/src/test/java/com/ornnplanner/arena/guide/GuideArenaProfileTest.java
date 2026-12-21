package com.ornnplanner.arena.guide;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.arena.ArenaSetup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 28, part 8: the same guide in the Arena against two lane opponents of different threat profiles reads two
 * branches (and its pre-match line only against the one it names); the same build without the guide reads the same
 * against both. The profiles come from a table here (the test database has no profile fights).
 */
@SpringBootTest(properties = {"server.port=0"})
class GuideArenaProfileTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("guia-arena-perfil");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    ArenaService arena;

    @Autowired
    GuideService guides;

    @Autowired
    BuildRepository builds;

    @Autowired
    com.ornnplanner.service.PlannerService planner;

    @AfterEach
    void back() {
        guides.profileOverride(null);
    }

    private long build(long folder, String unit, List<String> items, Map<String, Long> ids) {
        BuildData.Build b = new BuildData.Build();
        b.folderId = folder;
        b.name = unit + " de teste";
        b.unitCode = unit;
        b.goldPerMin = 400;
        b.xpPerMin = 500;
        b.steps = new ArrayList<>();
        for (String n : items) {
            b.steps.add(new BuildData.Step(ids.get(n), true));
        }
        return builds.insertBuild(b);
    }

    private static Guide.Node item(long id) {
        Guide.Node n = new Guide.Node();
        n.decision = "item";
        n.itemId = id;
        return n;
    }

    private ArenaModel.FighterStats fight(long mine, Long guide, long rival) {
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.duration = 4;
        ArenaSetup.Slot a = new ArenaSetup.Slot();
        a.team = 0;
        a.buildId = mine;
        a.minute = 12.0;
        a.brain = "tactical";
        a.guideId = guide;
        ArenaSetup.Slot b = new ArenaSetup.Slot();
        b.team = 1;
        b.buildId = rival;
        b.minute = 12.0;
        b.brain = "tactical";
        sc.fighters.add(a);
        sc.fighters.add(b);
        return arena.run(sc).fighters.get(0);
    }

    @Test
    void theSameGuideReadsTwoBranchesAgainstTwoProfilesAndABuildReadsTheSame() {
        Map<String, Long> ids = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        long folder = builds.insertFolder("Guia na Arena");
        long ornn = build(folder, "ORNN", List.of("Coração de Aço", "Força da Natureza"), ids);
        long trader = build(folder, "DARIUS", List.of("Cutelo Negro"), ids);
        long poker = build(folder, "ZIGGS", List.of("Eco de Luden"), ids);
        guides.profileOverride(c -> "Darius".equals(c) ? List.of("contato_repetitivo", "físico")
                : "Ziggs".equals(c) ? List.of("cutucada", "mágico") : List.of());

        Guide.Node poke = new Guide.Node();
        poke.kind = "condicao";
        poke.cond = new Guide.Condition();
        poke.cond.type = "adversario_perfil";
        poke.cond.value = "cutucada";
        poke.then.add(item(ids.get("Força da Natureza")));
        poke.otherwise.add(item(ids.get("Égide de Fogo Solar")));
        GuideService.View g = new GuideService.View();
        g.unitCode = "ORNN";
        g.name = "Ornn por perfil";
        g.nodes = new ArrayList<>(List.of(item(ids.get("Coração de Aço")), poke));
        Guide.PreMatch line = new Guide.PreMatch();
        line.cond = new Guide.Condition();
        line.cond.type = "adversario_perfil";
        line.cond.value = "contato_repetitivo";
        line.spells = new ArrayList<>(List.of("Flash", "Fantasma"));
        g.prePartida = new ArrayList<>(List.of(line));
        long guide = guides.save(g).id;

        ArenaModel.FighterStats vsTrader = fight(ornn, guide, trader);
        ArenaModel.FighterStats vsPoker = fight(ornn, guide, poker);
        assertTrue(vsTrader.guide.contains("cutucada: não"), vsTrader.guide);
        assertTrue(vsPoker.guide.contains("cutucada: sim"), vsPoker.guide);
        // Rodada 38: the saved pre-match line is the top of the tree now, read as any condition
        assertTrue(vsTrader.guide.contains("contato repetitivo: sim"), vsTrader.guide);
        assertTrue(vsPoker.guide.contains("contato repetitivo: não"), vsPoker.guide);
        assertNotEquals(vsTrader.guide, vsPoker.guide);
        assertTrue(vsTrader.build.contains("guia"), vsTrader.build);

        // the build alone: nothing read, the same build against both
        ArenaModel.FighterStats plainTrader = fight(ornn, null, trader);
        ArenaModel.FighterStats plainPoker = fight(ornn, null, poker);
        assertNull(plainTrader.guide);
        assertNull(plainPoker.guide);
        assertEquals(plainTrader.build, plainPoker.build);
    }
}
