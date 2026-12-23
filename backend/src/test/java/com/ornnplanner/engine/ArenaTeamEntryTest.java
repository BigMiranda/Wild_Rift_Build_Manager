package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ai.TacticalPolicy;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 39: a fragile melee champion of a team fight goes in after its front line; alone or in small fights, at once. */
class ArenaTeamEntryTest {

    private static final String ENTERED = "entrou_depois_da_frente";

    private static Map<String, Object> map(boolean rule) {
        Map<String, Object> m = new LinkedHashMap<>(ArenaScenarios.MAP == null ? Map.of() : ArenaScenarios.MAP);
        m.remove("entrada_em_equipe");
        if (rule) {
            m.put("entrada_em_equipe", Map.of("raio", 1500, "minimo", 3, "alcance_curto", 400, "frente", 2, "atraso", 1.5,
                    "limite", 5, "alvo_abaixo", 0.4, "folga", 250));
        }
        return m;
    }

    private static Arena.Input fighter(int team, double x, double y, double health, double range) {
        Arena.Input in = ArenaScenarios.champion("Ornn", team, x, y, health, 150, 60);
        in.kit = Map.of("raio", 65, "alcance", range, "habilidades", Map.of());
        in.policy = new TacticalPolicy(in.priority);
        return in;
    }

    /** The fragile one (0) starts ahead of its allies; {@code perSide} champions of each side. */
    private static Result fight(boolean rule, int perSide, double enemyRange) {
        List<Arena.Input> all = new ArrayList<>();
        all.add(fighter(0, 4700, 0, 1500, 150));
        for (int i = 1; i < perSide; i++) {
            all.add(fighter(0, 4550, i % 2 == 0 ? -150 : 150, 6000, 150));
        }
        for (int i = 0; i < perSide; i++) {
            all.add(fighter(1, 5400, 150 * (i - 1), 6000, enemyRange));
        }
        return new Arena(ArenaScenarios.CATALOG, map(rule)).run(all, List.of(), 20);
    }

    private static double death(Result r) {
        return r.fighters.get(0).deathTime == null ? r.duration : r.fighters.get(0).deathTime;
    }

    @Test
    void theFragileOneWaitsForItsFrontLineAndThenFights() {
        Result before = fight(false, 3, 550);
        Result after = fight(true, 3, 550);
        assertTrue(after.fighters.get(0).events.getOrDefault(ENTERED, 0.0) > 0, "never held: " + after.fighters.get(0).events);
        assertTrue(death(after) > death(before) + 1, "died at " + death(after) + " s, before the rule at " + death(before) + " s");
        assertTrue(after.fighters.get(0).dealt > before.fighters.get(0).dealt,
                "dealt " + after.fighters.get(0).dealt + ", before the rule " + before.fighters.get(0).dealt);
        assertEquals(0.0, after.fighters.get(1).events.getOrDefault(ENTERED, 0.0), "the front line does not wait");
    }

    @Test
    void aSmallFightIsTheSameFight() {
        Result before = fight(false, 2, 550);
        Result after = fight(true, 2, 550);
        assertEquals(0.0, after.fighters.get(0).events.getOrDefault(ENTERED, 0.0));
        assertEquals(before.duration, after.duration);
        for (int i = 0; i < before.fighters.size(); i++) {
            assertEquals(before.fighters.get(i).dealt, after.fighters.get(i).dealt);
        }
    }
}
