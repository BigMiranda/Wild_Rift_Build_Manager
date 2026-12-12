package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Action;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ArenaModel.StatPoint;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 25, part 4: a form's status given by rank follows the rank of the ability that entered the form. Rek'Sai's
 * sheet: burrowed by the W, +25 / +30 / +35 / +40 move speed by the W's rank (the addendum of 08/12/2026: 345 -> 370 at
 * rank 1 and 385 at rank 4 in Practice, on 7.3g; 7.3h's 350 here).
 */
class ArenaFormStatusTest {

    /** The move speed Rek'Sai has at each moment a stat changed: W at t=0.5 (burrow), again at t=3 (surface). */
    private static Result burrowAndSurface(int wRank) {
        Arena.Input a = ArenaScenarios.champion("Rek'Sai", 0, 1000, 0, 3000, 100, 50);
        Arena.Input b = ArenaScenarios.champion("Darius", 1, 4000, 0, 3000, 100, 50);
        a.f.ranks = new int[] {1, wRank, 1, 1};
        b.kit = Map.of("raio", 65, "alcance", 175, "habilidades", Map.of());
        a.autoAbilities = false;
        b.autoAbilities = false;
        List<Action> orders = List.of(ArenaScenarios.order(0, 0, "stop", null, null), ArenaScenarios.order(1, 0, "stop", null, null),
                ArenaScenarios.order(0, 0.5, "ability", "2", null), ArenaScenarios.order(0, 3, "ability", "2", null));
        return new Arena(ArenaScenarios.CATALOG, ArenaScenarios.MAP).run(List.of(a, b), orders, 5);
    }

    /** The last move speed written at or before time t. */
    private static double speedAt(Result r, double t) {
        double v = Double.NaN;
        for (StatPoint p : r.fighters.get(0).statTrack) {
            if (p.t <= t + 1e-9 && p.v.containsKey("moveSpeed")) {
                v = p.v.get("moveSpeed");
            }
        }
        return v;
    }

    @Test
    void theBurrowedSpeedFollowsTheWsRank() {
        Result one = burrowAndSurface(1);
        Result four = burrowAndSurface(4);
        assertEquals(350, speedAt(one, 0.4), 1e-6);
        assertEquals(375, speedAt(one, 2.5), 1e-6);
        assertEquals(390, speedAt(four, 2.5), 1e-6);
        assertEquals(350, speedAt(four, 4.5), 1e-6);   // surfaced: nothing else changes with the form
        assertEquals(1.0, one.fighters.get(0).events.getOrDefault("forma:escavada", 0.0), 1e-9);
        assertEquals(1.0, one.fighters.get(0).events.getOrDefault("forma:emergida", 0.0), 1e-9);
    }

    /** On autopilot (the golden duel) she burrows and surfaces by herself, and the burrowed abilities land. */
    @Test
    void theAutopilotUsesBothForms() {
        ArenaScenarios.Scenario duel = ArenaScenarios.all().stream().filter(s -> s.name.equals("duel Rek'Sai x Darius")).findFirst().orElseThrow();
        Result r = duel.run(false);
        Map<String, Double> ev = r.fighters.get(0).events;
        System.out.println("Rek'Sai x Darius: " + ev.getOrDefault("forma:escavada", 0.0) + " vezes escavada, "
                + ev.getOrDefault("forma:emergida", 0.0) + " emergida; fontes " + r.fighters.get(0).damageBySourceType.keySet());
        assertTrue(ev.getOrDefault("forma:escavada", 0.0) >= 1, "never burrowed: " + ev);
        assertTrue(ev.getOrDefault("forma:emergida", 0.0) >= 1, "never surfaced: " + ev);
    }
}
