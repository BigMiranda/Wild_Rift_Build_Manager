package com.ornnplanner.arena.fight;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.repo.BuildRepository;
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
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A trigger's delta is the build with it on minus off; a heal or shield another effect gains from its stats is not its
 * own (Corredeira's AP raised Yuumi's ally heals, and every Corredeira healed allies as if it were its own).
 */
@SpringBootTest(properties = {"server.port=0"})
class TriggerOneShotDeltaTest {

    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("gatilho-instantaneo");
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

    @Test
    void corredeiraGivesItsStatsButNotTheHealsItsAbilityPowerRaises() {
        FighterBuilder.Combatant c = new FighterBuilder.Combatant();
        c.build = JSON.convertValue(league.base("Yuumi"), BuildData.Build.class);
        c.build.id = null;
        c.minute = 18.0;
        c.holdItems = new ArrayList<>();
        for (String name : List.of("Eco Harmônico", "Cajado Aquafluxo", "Bênção de Mikael")) {
            planner.itemViews().stream().filter(i -> name.equals(i.name)).forEach(i -> c.holdItems.add(i.id));
        }
        FighterBuilder.ArenaBuild ab = builder.arenaBuild(c, Set.of());
        Triggered corredeira = ab.triggers.stream()
                .filter(t -> "Cajado Aquafluxo|Corredeira".equals(t.key)).findFirst().orElse(null);
        assertNotNull(corredeira, "Corredeira is a trigger of the build: " + ab.triggers.stream().map(t -> t.key).collect(java.util.stream.Collectors.joining(", ")));
        Map<String, Double> d = corredeira.delta;
        assertTrue(d.getOrDefault("Ability Power", 0.0) >= 40 - 1e-6, "its own AP: " + d);
        assertTrue(d.getOrDefault("Ability Haste", 0.0) > 0, "its own haste: " + d);
        for (String oneShot : Triggered.ONE_SHOT) {
            assertFalse(d.containsKey(oneShot), oneShot + " is not Corredeira's: " + d);
        }
    }
}
