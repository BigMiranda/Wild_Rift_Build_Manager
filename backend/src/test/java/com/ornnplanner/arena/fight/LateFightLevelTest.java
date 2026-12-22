package com.ornnplanner.arena.fight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.engine.Model;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A fight after the end of the build's timeline (3 minutes past its last purchase, or its end of match) is fought at the
 * level of its own minute: a base build without purchases ended at minute 3, and every later fight was at level 5.
 */
@SpringBootTest(properties = {"server.port=0"})
class LateFightLevelTest {

    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("nivel-da-luta");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    FighterBuilder builder;

    @Autowired
    PlannerService planner;

    @Autowired
    LeagueService league;

    private BuildData.Build base() {
        BuildData.Build b = JSON.convertValue(league.base("Yuumi"), BuildData.Build.class);
        b.id = null;
        return b;
    }

    /** The level the planner gives the same gold and experience when the match goes on to the minute. */
    private int expected(BuildData.Build b, double minute) {
        BuildData.Build whole = JSON.convertValue(b, BuildData.Build.class);
        whole.matchEnd = minute;
        List<Model.MinutePoint> s = planner.calculate(whole).series;
        return s.get(s.size() - 1).level;
    }

    private Model.MinutePoint at(BuildData.Build b, double minute, List<Long> hold) {
        FighterForge.Combatant c = new FighterBuilder.Combatant();
        c.build = b;
        c.minute = minute;
        c.holdItems = hold;
        return builder.plannerPoint(c);
    }

    @Test
    void aBuildWithoutPurchasesGrowsWithTheMinute() {
        BuildData.Build b = base();
        assertTrue(b.steps == null || b.steps.isEmpty(), "Yuumi has no saved build in an empty database");
        int before = 0;
        for (double minute : new double[] {2, 6, 12, 20}) {
            int level = at(b, minute, new ArrayList<>()).level;
            assertEquals(expected(b, minute), level, "minute " + minute);
            assertTrue(level > before, "a higher level at minute " + minute);
            before = level;
        }
        assertNull(b.matchEnd, "the build given is not changed");
    }

    @Test
    void aBuildKeepsGrowingAfterItsLastPurchase() {
        BuildData.Build b = base();
        long id = planner.itemViews().stream().filter(i -> "Cajado Aquafluxo".equals(i.name)).findFirst().orElseThrow().id;
        b.steps = new ArrayList<>(List.of(new BuildData.Step(id, true)));
        double last = planner.calculate(b).steps.get(0).minute;
        Model.MinutePoint late = at(b, last + 10, null);
        assertEquals(expected(b, last + 10), late.level);
        assertTrue(late.contributions.stream().anyMatch(i -> i.itemId == id), "it still holds what it bought");
        b.matchEnd = last + 1;
        assertEquals(expected(b, last + 10), at(b, last + 10, null).level, "past the build's own end of match too");
    }

    @Test
    void theFighterHasTheStatsOfThatLevel() {
        FighterForge.Combatant c = new FighterBuilder.Combatant();
        c.build = base();
        c.holdItems = new ArrayList<>();
        c.minute = 6.0;
        double early = builder.arenaBuild(c, java.util.Set.of()).fighter.level;
        c.minute = 20.0;
        double late = builder.arenaBuild(c, java.util.Set.of()).fighter.level;
        assertTrue(late > early + 5, early + " -> " + late);
    }
}
