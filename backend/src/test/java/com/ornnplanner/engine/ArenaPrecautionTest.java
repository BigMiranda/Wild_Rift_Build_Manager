package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Action;
import com.ornnplanner.arena.ArenaModel.Frame;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ArenaModel.Use;
import com.ornnplanner.arena.fight.FighterBuilder;
import com.ornnplanner.arena.fight.Triggered;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 31, part 3: the support's shield before any damage (an enemy surging near the carry), not spent with no threat,
 * the peel kept only above the mana reserve, and the item that rides on the shield (Turíbulo) reaching the ally even when
 * the shield absorbs nothing.
 */
class ArenaPrecautionTest {

    private static final Map<String, Object> MAP = withCare();

    private static Map<String, Object> withCare() {
        Map<String, Object> m = new LinkedHashMap<>(ArenaScenarios.MAP == null ? Map.of() : ArenaScenarios.MAP);
        Map<String, Object> care = new LinkedHashMap<>();
        care.put("salvar_abaixo", 0.35);
        care.put("cura_abaixo", 0.8);
        care.put("escudo_abaixo", 0.9);
        care.put("sob_ataque", 0.03);
        care.put("precaucao", Map.of("alcance_ameaca", 650, "surge_em", 1.0, "mira", 250, "sob_controle", true, "carregador", true));
        care.put("peel", Map.of("distancia", 900, "reserva_mana", 0.3));
        care.put("velocidade", Map.of("distancia", 1000));
        m.put("uso_em_aliados", care);
        return m;
    }

    private static Map<String, Object> shieldKit(Object cost) {
        Map<String, Object> ab = new LinkedHashMap<>();
        ab.put("nome", "Escudo no aliado");
        ab.put("forma", "proprio");
        ab.put("alvo", "aliado");
        ab.put("alcance", 800);
        ab.put("recarga", List.of(8));
        ab.put("duracao", 2);
        ab.put("escudo", Map.of("base", 200));
        Map<String, Object> kit = new LinkedHashMap<>();
        kit.put("raio", 65);
        kit.put("alcance", 550);
        kit.put("habilidades", Map.of("1", ab));
        if (cost != null) {
            ab.put("custo", List.of(cost));
            kit.put("recurso", Map.of("tipo", "mana", "max", 300, "por_s", 0));
        }
        return kit;
    }

    private static Map<String, Object> plain() {
        return Map.of("raio", 65, "alcance", 550, "habilidades", Map.of());
    }

    /** A melee assassin: it has to walk to the carry before its first hit. */
    private static Map<String, Object> melee() {
        return Map.of("raio", 65, "alcance", 150, "habilidades", Map.of());
    }

    /** The support holds a Turíbulo Ardente: 25% attack speed on helping an ally (it and the ally). */
    private static void censer(Arena.Input in) {
        Triggered t = new Triggered();
        t.key = "Turíbulo Ardente|Turíbulo";
        t.source = "Turíbulo Ardente";
        t.effect = "Turíbulo";
        t.kind = "item";
        t.spec = ArenaScenarios.CATALOG.trigger(t.key);
        assertNotNull(t.spec, "no Turíbulo trigger in the combat catalog");
        t.mode = String.valueOf(t.spec.get("quando"));
        t.delta.put("% Attack Speed", 25.0);
        in.triggers.add(t);
    }

    /** Support (0) behind its carry (1); an enemy (2) at enemyX that attacks the carry or stands still. */
    private static Result fight(Map<String, Object> supportKit, double enemyX, boolean enemyAttacks, double seconds, boolean withCenser) {
        Arena.Input support = ArenaScenarios.champion("Ornn", 0, 900, 0, 3000, 40, 90);
        Arena.Input carry = ArenaScenarios.champion("Ornn", 0, 1100, 0, 2500, 300, 60);
        Arena.Input enemy = ArenaScenarios.champion("Ornn", 1, enemyX, 0, 50000, 200, 90);
        support.kit = supportKit;
        carry.kit = plain();
        enemy.kit = melee();
        carry.autoAbilities = false;
        enemy.autoAbilities = false;
        if (withCenser) {
            censer(support);
        }
        List<Action> orders = new ArrayList<>(List.of(ArenaScenarios.order(1, 0, "stop", null, null),
                ArenaScenarios.order(2, 0, enemyAttacks ? "attack" : "stop", null, enemyAttacks ? 1 : null)));
        return new Arena(ArenaScenarios.CATALOG, MAP).run(List.of(support, carry, enemy), orders, seconds);
    }

    private static List<Use> casts(Result r) {
        List<Use> out = new ArrayList<>();
        for (Use u : r.fighters.get(0).uses) {
            if ("1".equals(u.key)) {
                out.add(u);
            }
        }
        return out;
    }

    /** The first second the carry lost health (infinity = never). */
    private static double firstHit(Result r) {
        for (Frame f : r.frames) {
            if (f.units.get(1).hp < f.units.get(1).maxHp - 1e-6) {
                return f.t;
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    @Test
    void theShieldGoesOnTheCarryWhenAnAssassinSurgesBeforeAnyDamageAndTheCenserReachesIt() {
        Result r = fight(shieldKit(null), 1700, true, 5, true);
        List<Use> casts = casts(r);
        assertFalse(casts.isEmpty(), "never shielded the carry");
        double hit = firstHit(r);
        assertTrue(casts.get(0).t < hit, "shield at " + casts.get(0).t + " s, first damage at " + hit + " s");
        assertTrue(r.fighters.get(0).care.byReason.getOrDefault("perigo", 0.0) > 0, "reasons: " + r.fighters.get(0).care.byReason);
        assertTrue(r.fighters.get(0).care.bySource.containsKey("1 · Escudo no aliado"), "by source: " + r.fighters.get(0).care.bySource);
        assertTrue(r.fighters.get(1).events.getOrDefault("recebeu:Turíbulo Ardente", 0.0) >= 1,
                "the carry never got the Turíbulo: " + r.fighters.get(1).events);
    }

    @Test
    void theCenserReachesTheAllyEvenWhenTheShieldAbsorbsNothing() {
        Result r = fight(shieldKit(null), 1700, false, 3, true);
        assertFalse(casts(r).isEmpty(), "never shielded the carry");
        assertEquals(0, r.fighters.get(0).care.shieldAllies, 1e-9, "nothing hit, nothing absorbed");
        assertTrue(r.fighters.get(0).care.shieldGivenAllies > 0);
        assertTrue(r.fighters.get(1).events.getOrDefault("recebeu:Turíbulo Ardente", 0.0) >= 1,
                "the carry never got the Turíbulo: " + r.fighters.get(1).events);
    }

    @Test
    void withNoThreatTheShieldIsNotSpent() {
        Result r = fight(shieldKit(null), 2400, false, 5, false);
        assertTrue(casts(r).isEmpty(), "spent the shield with nobody near: " + casts(r).size());
    }

    @Test
    void thePeelIsKeptOnlyAboveTheManaReserve() {
        // the enemy stands 800 from the carry: past the precaution's reach, inside the peel's
        Result cheap = fight(shieldKit(50), 1900, false, 5, false);
        assertFalse(casts(cheap).isEmpty(), "no peel with mana to spare");
        assertTrue(cheap.fighters.get(0).care.byReason.getOrDefault("peel", 0.0) > 0, "reasons: " + cheap.fighters.get(0).care.byReason);
        Result dear = fight(shieldKit(250), 1900, false, 5, false);
        assertTrue(casts(dear).isEmpty(), "peeled below the reserve: " + casts(dear).size());
    }

    @Test
    void offTheShieldWaitsForDamageAsInRodada25() {
        Arena.Input support = ArenaScenarios.champion("Ornn", 0, 900, 0, 3000, 40, 90);
        Arena.Input carry = ArenaScenarios.champion("Ornn", 0, 1100, 0, 2500, 300, 60);
        Arena.Input enemy = ArenaScenarios.champion("Ornn", 1, 1700, 0, 50000, 200, 90);
        support.kit = shieldKit(null);
        carry.kit = plain();
        enemy.kit = plain();
        carry.autoAbilities = false;
        enemy.autoAbilities = false;
        Result r = new Arena(ArenaScenarios.CATALOG, MAP).withPrecaution(false).run(List.of(support, carry, enemy),
                List.of(ArenaScenarios.order(1, 0, "stop", null, null), ArenaScenarios.order(2, 0, "stop", null, null)), 4);
        assertTrue(casts(r).isEmpty(), "cast with the precaution off and no damage");
    }
}
