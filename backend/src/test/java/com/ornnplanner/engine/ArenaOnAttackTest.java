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

    /** Mordekaiser's passive (campo_por_acumulos): nothing before the third hit, then a second's damage each second. */
    @Test
    void theFieldComesOnAtTheThirdHitAndLastsAfterTheLast() {
        Map<String, Object> field = Map.of("nome", "Campo", "acumulos", 3, "duracao", 5, "raio", 375, "intervalo", 0.5,
                "dano_por_s", Map.of("tipo", "verdadeiro", "base", 10));
        Map<String, Object> kit = Map.of("raio", 65, "alcance", 175, "habilidades", Map.of(), "campo_por_acumulos", field);
        int early = 0;
        boolean seen = false;
        for (double seconds = 0.5; seconds <= 8; seconds += 0.5) {
            Result r = fight(kit, List.of(), seconds);
            double damage = r.fighters.get(0).damageByType.getOrDefault("verdadeiro", 0.0);
            if (attacks(r) < 3) {
                assertEquals(0, damage, 1e-9, "a field with " + attacks(r) + " hits");
                early++;
            }
            assertEquals(0, damage % 5, 1e-6);   // whole ticks of half a second
            assertTrue(damage <= 10 * seconds, "more than 10 a second: " + damage);
            seen |= damage > 0;
        }
        assertTrue(early > 0 && seen, "the field never came on");
        // attacks only for 3 s, then nothing: the field goes on for at most 5 s more
        Result stopped = fight(kit, List.of(ArenaScenarios.order(0, 4, "stop", null, null)), 20);
        double damage = stopped.fighters.get(0).damageByType.getOrDefault("verdadeiro", 0.0);
        assertTrue(damage > 0 && damage <= 10 * 9, "the field did not go out: " + damage);
    }

    /** An ability's passive on the attacks only counts once the ability is learned, at its rank. */
    @Test
    void anAbilitysPassiveFollowsItsRank() {
        Map<String, Object> passive = Map.of("nome", "Lâmina", "habilidade", "2",
                "dano", Map.of("tipo", "verdadeiro", "base", List.of(8, 11, 14, 17)));
        Result r = fight(Map.of("raio", 65, "alcance", 175, "habilidades", Map.of(), "ao_atacar", passive), List.of(), 5);
        int rank = ArenaScenarios.champion("Ornn", 0, 0, 0, 3000, 100, 0).f.ranks[1];
        double each = rank == 0 ? 0 : new double[] {8, 11, 14, 17}[rank - 1];
        assertEquals(each * attacks(r), r.fighters.get(0).damageByType.getOrDefault("verdadeiro", 0.0), 1e-6);
    }
}
