package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Action;
import com.ornnplanner.arena.ArenaModel.FighterStats;
import com.ornnplanner.arena.ArenaModel.Result;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 25, part 1: healing and shields are credited to who gave them, split between itself and allies (the game's
 * "Total de cura e Escudo" counts the giver), next to what each one got.
 */
class ArenaCareTest {

    /** A support with an ally shield (1) and an ally heal (2), its ally being beaten by an enemy. */
    private static Result fight() {
        Arena.Input support = ArenaScenarios.champion("Ornn", 0, 900, 0, 3000, 1, 90);
        Arena.Input ally = ArenaScenarios.champion("Ornn", 0, 1100, 0, 3000, 1, 90);
        Arena.Input enemy = ArenaScenarios.champion("Ornn", 1, 1300, 0, 50000, 160, 90);
        support.kit = Map.of("raio", 65, "alcance", 550, "habilidades", Map.of(
                "1", Map.of("nome", "Escudo no aliado", "forma", "proprio", "alvo", "aliado", "alcance", 800, "recarga", List.of(60),
                        "duracao", 5, "escudo", Map.of("base", 300)),
                "2", Map.of("nome", "Cura no aliado", "forma", "proprio", "alvo", "aliado", "alcance", 800, "recarga", List.of(60),
                        "cura", Map.of("base", 200))));
        ally.kit = Map.of("raio", 65, "alcance", 175, "habilidades", Map.of());
        enemy.kit = Map.of("raio", 65, "alcance", 175, "habilidades", Map.of());
        support.autoAbilities = false;
        ally.autoAbilities = false;
        enemy.autoAbilities = false;
        List<Action> orders = List.of(ArenaScenarios.order(0, 0, "stop", null, null), ArenaScenarios.order(1, 0, "stop", null, null),
                ArenaScenarios.order(2, 0, "attack", null, 1), ArenaScenarios.order(0, 2, "ability", "1", null),
                ArenaScenarios.order(0, 3, "ability", "2", null));
        return new Arena(ArenaScenarios.CATALOG, ArenaScenarios.MAP).run(List.of(support, ally, enemy), orders, 6);
    }

    @Test
    void theGiverGetsTheCredit() {
        Result r = fight();
        FighterStats support = r.fighters.get(0);
        FighterStats ally = r.fighters.get(1);
        assertEquals(300, support.care.shieldGivenAllies, 1e-6);
        assertTrue(support.care.shieldAllies > 0, "absorbed on the ally: " + support.care.shieldAllies);
        assertTrue(support.care.shieldAllies <= 300 + 1e-6);
        assertTrue(support.care.healAllies > 0, "healed the ally: " + support.care.healAllies);
        assertEquals(0, support.care.healSelf, 1e-9);
        assertEquals(0, support.care.shieldGivenSelf, 1e-9);
        // the ally got them, and gave nothing
        assertEquals(support.care.shieldAllies, ally.shieldAbsorbed, 1e-6);
        assertEquals(support.care.healAllies, ally.healed, 1e-6);
        assertEquals(0, ally.care.shieldAllies + ally.care.healAllies + ally.care.shieldSelf + ally.care.healSelf, 1e-9);
    }
}
