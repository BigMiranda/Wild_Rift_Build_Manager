package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Action;
import com.ornnplanner.arena.ArenaModel.FighterStats;
import com.ornnplanner.arena.ArenaModel.Frame;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ArenaModel.Use;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 25: healing and shields are credited to who gave them, split between itself and allies (part 1: the game's
 * "Total de cura e Escudo" counts the giver), and the effects on allies of part 2 (ally targets, heals of the allies
 * near, rebirth, stasis of the allies in a zone, the brain's thresholds, wasted heal).
 */
class ArenaCareTest {

    /** The kits' map with the thresholds of the brain (uso_em_aliados). */
    private static final Map<String, Object> MAP = withCare();

    private static Map<String, Object> withCare() {
        Map<String, Object> m = new LinkedHashMap<>(ArenaScenarios.MAP == null ? Map.of() : ArenaScenarios.MAP);
        m.put("uso_em_aliados", Map.of("salvar_abaixo", 0.35, "cura_abaixo", 0.8, "escudo_abaixo", 0.9, "sob_ataque", 0.03));
        return m;
    }

    private static Map<String, Object> kit(Map<String, Object> abilities) {
        return Map.of("raio", 65, "alcance", 550, "habilidades", abilities);
    }

    /** A support (0), its ally (1) and an enemy (2) that beats the ally; the support casts by the orders. */
    private static Result fight(Map<String, Object> supportKit, List<Action> casts, double allyHp, double enemyAd, double seconds) {
        Arena.Input support = ArenaScenarios.champion("Ornn", 0, 900, 0, 3000, 1, 90);
        Arena.Input ally = ArenaScenarios.champion("Ornn", 0, 1100, 0, allyHp, 1, 90);
        Arena.Input enemy = ArenaScenarios.champion("Ornn", 1, 1300, 0, 50000, enemyAd, 90);
        support.kit = supportKit;
        ally.kit = kit(Map.of());
        enemy.kit = kit(Map.of());
        support.autoAbilities = false;
        ally.autoAbilities = false;
        enemy.autoAbilities = false;
        List<Action> orders = new ArrayList<>(List.of(ArenaScenarios.order(0, 0, "stop", null, null),
                ArenaScenarios.order(1, 0, "stop", null, null), ArenaScenarios.order(2, 0, "attack", null, 1)));
        orders.addAll(casts);
        return new Arena(ArenaScenarios.CATALOG, MAP).run(List.of(support, ally, enemy), orders, seconds);
    }

    /** A support with an ally shield (1) and an ally heal (2), its ally being beaten by an enemy. */
    private static Result fight() {
        return fight(kit(Map.of(
                "1", Map.of("nome", "Escudo no aliado", "forma", "proprio", "alvo", "aliado", "alcance", 800, "recarga", List.of(60),
                        "duracao", 5, "escudo", Map.of("base", 300)),
                "2", Map.of("nome", "Cura no aliado", "forma", "proprio", "alvo", "aliado", "alcance", 800, "recarga", List.of(60),
                        "cura", Map.of("base", 200)))),
                List.of(ArenaScenarios.order(0, 2, "ability", "1", null), ArenaScenarios.order(0, 3, "ability", "2", null)), 3000, 160, 6);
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

    @Test
    void anotherAllyIsNobodyWhenAloneAndTheAllyWhenThere() {
        Map<String, Object> shield = Map.of("1", Map.of("nome", "Escudo em outro", "forma", "proprio", "alvo", "outro_aliado", "alcance", 800,
                "recarga", List.of(60), "duracao", 5, "escudo", Map.of("base", 250)));
        Result r = fight(kit(shield), List.of(ArenaScenarios.order(0, 1, "ability", "1", null)), 3000, 160, 3);
        assertEquals(250, r.fighters.get(0).care.shieldGivenAllies, 1e-6);
        assertEquals(0, r.fighters.get(0).care.shieldGivenSelf, 1e-9);
        // alone, the auto brain never casts it (nobody to reach)
        Arena.Input alone = ArenaScenarios.champion("Ornn", 0, 900, 0, 3000, 1, 90);
        Arena.Input enemy = ArenaScenarios.champion("Ornn", 1, 1200, 0, 50000, 160, 90);
        alone.kit = kit(shield);
        enemy.kit = kit(Map.of());
        enemy.autoAbilities = false;
        Result solo = new Arena(ArenaScenarios.CATALOG, MAP).run(List.of(alone, enemy),
                List.of(ArenaScenarios.order(1, 0, "attack", null, 0)), 4);
        assertTrue(solo.fighters.get(0).uses.stream().noneMatch(u -> "1".equals(u.key)), "cast with nobody to reach");
    }

    @Test
    void theBrainHealsOnlyWhenTheAllyNeedsIt() {
        Map<String, Object> heal = Map.of("1", Map.of("nome", "Cura no aliado", "forma", "proprio", "alvo", "aliado", "alcance", 800,
                "recarga", List.of(1), "cura", Map.of("base", 150)));
        Arena.Input support = ArenaScenarios.champion("Ornn", 0, 900, 0, 3000, 1, 90);
        Arena.Input ally = ArenaScenarios.champion("Ornn", 0, 1100, 0, 3000, 1, 90);
        Arena.Input enemy = ArenaScenarios.champion("Ornn", 1, 1300, 0, 50000, 120, 90);
        support.kit = kit(heal);
        ally.kit = kit(Map.of());
        enemy.kit = kit(Map.of());
        ally.autoAbilities = false;
        enemy.autoAbilities = false;
        Result r = new Arena(ArenaScenarios.CATALOG, MAP).run(List.of(support, ally, enemy),
                List.of(ArenaScenarios.order(1, 0, "stop", null, null), ArenaScenarios.order(2, 0, "attack", null, 1)), 12);
        List<Use> casts = new ArrayList<>();
        for (Use u : r.fighters.get(0).uses) {
            if ("1".equals(u.key)) {
                casts.add(u);
            }
        }
        assertFalse(casts.isEmpty(), "never healed the ally");
        for (Use u : casts) {
            double share = Double.NaN;
            for (Frame f : r.frames) {
                if (f.t <= u.t + 1e-9) {
                    share = Math.min(f.units.get(0).hp / f.units.get(0).maxHp, f.units.get(1).hp / f.units.get(1).maxHp);
                }
            }
            assertTrue(share <= 0.8 + 0.02, "healed at " + u.t + " s with everyone at " + share);
        }
    }

    @Test
    void rebirthBringsTheAllyBackWithTheGiversHeal() {
        Map<String, Object> rune = Map.of("R", Map.of("nome", "Runa", "forma", "proprio", "alvo", "aliado", "alcance", 900,
                "recarga", List.of(100), "duracao", 5, "renasce", Map.of("estase", 2, "cura", Map.of("base", 600))));
        Result r = fight(kit(rune), List.of(ArenaScenarios.order(0, 0.5, "ability", "R", null)), 900, 400, 10);
        FighterStats ally = r.fighters.get(1);
        assertTrue(ally.events.getOrDefault("renasceu", 0.0) >= 1, "no rebirth: " + ally.events);
        assertTrue(r.fighters.get(0).care.healAllies >= 599, "the giver's heal: " + r.fighters.get(0).care.healAllies);
        boolean stasis = false;
        for (Frame f : r.frames) {
            stasis |= "stasis".equals(f.units.get(1).state);
        }
        assertTrue(stasis);
    }

    @Test
    void aDamagingAbilityHealsTheAlliesNearButNotItsCaster() {
        Map<String, Object> bolt = Map.of("1", Map.of("nome", "Raio", "forma", "alvo", "alcance", 800, "recarga", List.of(60),
                "dano", Map.of("tipo", "magico", "base", 50), "cura_aliados", Map.of("base", 120, "raio", 600)));
        Result r = fight(kit(bolt), List.of(ArenaScenarios.order(0, 1.5, "ability", "1", 2)), 3000, 160, 3);
        assertTrue(r.fighters.get(0).care.healAllies > 0, "healed nobody");
        assertEquals(0, r.fighters.get(0).care.healSelf, 1e-9);
        assertEquals(r.fighters.get(0).care.healAllies, r.fighters.get(1).healed, 1e-6);
    }

    @Test
    void theAlliesInTheZoneGoIntoStasis() {
        Map<String, Object> zone = Map.of("R", Map.of("nome", "Estase", "forma", "zonas", "origem", "ponto", "alcance", 3000,
                "recarga", List.of(100), "zonas", List.of(Map.of("forma", "circulo", "raio", 350)), "efeitos", Map.of("atordoa", 2.0),
                "estase_aliados", 2.0));
        Result r = fight(kit(zone), List.of(ArenaScenarios.order(0, 1, "ability", "R", 2)), 3000, 160, 3);
        boolean allyStasis = false;
        for (Frame f : r.frames) {
            allyStasis |= "stasis".equals(f.units.get(1).state);
        }
        assertTrue(allyStasis);
    }

    @Test
    void healOverFullHealthIsWastedAndBonusHealthReachesTheAlly() {
        Map<String, Object> kit = kit(Map.of(
                "1", Map.of("nome", "Cura", "forma", "proprio", "alvo", "aliado", "alcance", 800, "recarga", List.of(60),
                        "cura", Map.of("base", 500)),
                "R", Map.of("nome", "Crescer", "forma", "proprio", "alvo", "outro_aliado", "alcance", 800, "recarga", List.of(60),
                        "duracao", 4, "vida_extra", 400)));
        Result r = fight(kit, List.of(ArenaScenarios.order(0, 0.2, "ability", "1", null), ArenaScenarios.order(0, 0.4, "ability", "R", null)),
                3000, 1, 2);
        assertTrue(r.fighters.get(0).care.healWasted > 400, "wasted: " + r.fighters.get(0).care.healWasted);
        double maxHp = 0;
        for (Frame f : r.frames) {
            maxHp = Math.max(maxHp, f.units.get(1).maxHp);
        }
        assertEquals(3400, maxHp, 1e-6);
    }
}
