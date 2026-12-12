package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Action;
import com.ornnplanner.arena.ArenaModel.Result;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 25, part 3: a sheet's {@code ao_atacar} (damage on each attack, at once or as a poison), and who hit whom. */
class ArenaOnAttackTest {

    /** An attacker with the given on-attack passive beating a still, sturdy target for the given seconds. */
    private static Result fight(Object onAttack, double seconds) {
        return fight(onAttack == null ? Map.of("raio", 65, "alcance", 175, "habilidades", Map.of())
                : Map.of("raio", 65, "alcance", 175, "habilidades", Map.of(), "ao_atacar", onAttack), List.of(), seconds);
    }

    private static Result fight(Map<String, Object> kit, List<Action> extra, double seconds) {
        Arena.Input a = ArenaScenarios.champion("Ornn", 0, 1000, 0, 3000, 100, 0);
        Arena.Input b = ArenaScenarios.champion("Ornn", 1, 1150, 0, 400000, 1, 0);
        a.kit = kit;
        b.kit = Map.of("raio", 65, "alcance", 175, "habilidades", Map.of());
        a.autoAbilities = false;
        b.autoAbilities = false;
        List<Action> orders = new java.util.ArrayList<>(List.of(ArenaScenarios.order(0, 0, "attack", null, 1),
                ArenaScenarios.order(1, 0, "stop", null, null)));
        orders.addAll(extra);
        return new Arena(ArenaScenarios.CATALOG, ArenaScenarios.MAP).run(List.of(a, b), orders, seconds);
    }

    private static double attacks(Result r) {
        return r.fighters.get(0).events.getOrDefault("ataque_acertou", 0.0);
    }

    @Test
    void eachAttackAddsThePassivesDamage() {
        Result plain = fight(null, 5);
        Result with = fight(Map.of("nome", "Passiva", "dano", Map.of("tipo", "magico", "base", 40)), 5);
        assertTrue(attacks(with) >= 3, "attacks landed: " + attacks(with));
        assertEquals(attacks(plain), attacks(with), 1e-9);
        double extra = with.fighters.get(0).dealt - plain.fighters.get(0).dealt;
        assertEquals(40 * attacks(with), extra, 1e-6);   // no magic resist: the raw damage
        assertEquals(40 * attacks(with), with.fighters.get(0).damageByType.get("magico"), 1e-6);
        assertEquals(with.fighters.get(0).dealt, with.fighters.get(0).dealtTo.get("Ornn"), 1e-6);
    }

    @Test
    void aPoisonIsRenewedNotStackedUnlessItSays() {
        Map<String, Object> poison = Map.of("nome", "Veneno", "dano", Map.of("tipo", "magico", "base", 40), "ao_longo", 4);
        Result once = fight(poison, 0.6);   // one attack, its poison runs out after the fight: a part of it
        Result renewed = fight(poison, 8);
        double magic = renewed.fighters.get(0).damageByType.getOrDefault("magico", 0.0);
        // renewed by every attack: never more than 40 every 4 s from one poison
        assertTrue(magic <= 40.0 / 4 * 8 + 1e-6, "renewed poison dealt " + magic);
        assertTrue(magic > 0);
        Map<String, Object> stacking = Map.of("nome", "Veneno", "dano", Map.of("tipo", "verdadeiro", "base", 40), "ao_longo", 4, "acumula", 5);
        Result stacked = fight(stacking, 8);
        assertTrue(stacked.fighters.get(0).damageByType.getOrDefault("verdadeiro", 0.0) > magic * 1.5, "stacks add up");
        assertTrue(once.fighters.get(0).damageByType.getOrDefault("magico", 0.0) <= 40 + 1e-6);
    }

    @Test
    void anAbilitysOnAttackHoldsOnlyWhileItLasts() {
        Map<String, Object> ability = Map.of("nome", "Estilo", "forma", "proprio", "recarga", List.of(60), "duracao", 2,
                "ao_atacar", Map.of("nome", "Estilo", "dano", Map.of("tipo", "verdadeiro", "base", List.of(25, 50))));
        Map<String, Object> kit = Map.of("raio", 65, "alcance", 175, "habilidades", Map.of("3", ability));
        Result never = fight(kit, List.of(), 8);
        assertEquals(0, never.fighters.get(0).damageByType.getOrDefault("verdadeiro", 0.0), 1e-9);
        Result cast = fight(kit, List.of(ArenaScenarios.order(0, 3, "ability", "3", null)), 8);
        double extra = cast.fighters.get(0).damageByType.getOrDefault("verdadeiro", 0.0);
        assertTrue(extra > 0, "no true damage after the cast");
        assertEquals(0, extra % 25, 1e-6);   // whole hits at rank 1
        assertTrue(extra <= 25 * 4, "only the attacks of its 2 s: " + extra);
    }
}
