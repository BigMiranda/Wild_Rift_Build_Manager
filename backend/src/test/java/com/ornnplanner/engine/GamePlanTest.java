package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Frame;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ai.ActionSpace;
import com.ornnplanner.arena.ai.Policy;
import com.ornnplanner.arena.ai.TacticalPolicy;
import com.ornnplanner.arena.style.GamePlan;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 28, part 1: the game plan above the tactical rules. A fighter with a passive shield in "trocar e recuar" does
 * not go in with the shield down and comes back when it recharges; one in "cutucar na janela" never pokes below its mana
 * reserve; the report lists each window, when it opened and closed and why.
 */
class GamePlanTest {

    static final Map<String, Object> PLANS;

    static {
        try (InputStream in = new ClassPathResource("seed/planos_7_3h.yml").getInputStream()) {
            PLANS = new Yaml().load(in);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Attacks only what is already in its reach: never chases (so backing off is enough to stop being hit). */
    static final Policy GUARD = (o, m) -> o.enemy(0).present && o.enemy(0).inAttackReach && m.valid(ActionSpace.attack(0))
            ? Policy.Decision.of(ActionSpace.attack(0)) : Policy.Decision.of(ActionSpace.IDLE);

    private static Map<String, Object> strike(double range, double cooldown, Double cost) {
        Map<String, Object> hit = new LinkedHashMap<>();
        hit.put("nome", "Golpe");
        hit.put("forma", "alvo");
        hit.put("recarga", cooldown);
        hit.put("alcance", range);
        if (cost != null) {
            hit.put("custo", cost);
        }
        hit.put("dano", Map.of("tipo", "verdadeiro", "base", 40));
        return hit;
    }

    private static List<Arena.Input> duel(Map<String, Object> kit, String plan, String keystone, String window) {
        Arena.Input a = ArenaScenarios.champion("Darius", 0, 3000, 0, 2000, 60, 60);
        a.kit = kit;
        a.forms = new LinkedHashMap<>();
        a.f.ranks = new int[] {1, 1, 1, 1};
        a.policy = new TacticalPolicy(a.priority);
        a.plan = GamePlan.resolve(PLANS, plan, kit, keystone, window);
        Arena.Input b = ArenaScenarios.champion("Ornn", 1, 3500, 0, 6000, 60, 60);
        b.f.ranks = new int[4];
        b.autoAbilities = false;
        b.policy = GUARD;
        return new ArrayList<>(List.of(a, b));
    }

    private static Result fight(List<Arena.Input> in, double seconds) {
        return new Arena(ArenaScenarios.CATALOG, ArenaScenarios.MAP).run(in, List.of(), seconds);
    }

    private static Frame at(Result r, double t) {
        return r.frames.stream().filter(f -> f.t >= t - 1e-6).findFirst().orElse(r.frames.get(r.frames.size() - 1));
    }

    private static double num(Object o) {
        return ((Number) o).doubleValue();
    }

    @Test
    void tradeAndBackOffWaitsForThePassiveShield() {
        Map<String, Object> kit = new LinkedHashMap<>();
        kit.put("raio", 80);
        kit.put("alcance", 175);
        kit.put("espera_ataque", 0.25);
        kit.put("escudo_passivo", Map.of("nome", "Escudo", "vida_max", 0.1, "apos_sem_dano", 4));
        kit.put("recurso_de_troca", "escudo_passiva");
        kit.put("habilidades", Map.of("1", strike(300, 6, null)));
        List<Arena.Input> in = duel(kit, "trocar_recuar", null, null);
        assertEquals(GamePlan.FROM_SHIELD, in.get(0).plan.tradeSource);
        Result r = fight(in, 40);
        List<Map<String, Object>> windows = r.fighters.get(0).planWindows;
        assertEquals("Trocar e recuar", r.fighters.get(0).plan);
        assertTrue(windows.size() >= 2, "it went in more than once: " + windows);
        for (Map<String, Object> w : windows) {
            assertNotNull(w.get("abriu"));
            assertNotNull(w.get("ate"), w.toString());
            assertNotNull(w.get("fechou"), w.toString());
            String why = String.valueOf(w.get("abriu"));
            assertTrue(why.startsWith("o escudo da passiva está de pé") || why.startsWith("encurralado"), "opened with the shield: " + w);
        }
        assertTrue(r.fighters.get(0).events.getOrDefault("escudo_passiva_recarregou", 0.0) >= 1, "the shield came back");
        // between windows (from 0.5 s after one closes to the next), it stays out of the opponent's reach
        double reach = 175 + 80 + 80;
        for (int i = 0; i + 1 < windows.size(); i++) {
            double from = num(windows.get(i).get("ate")) + 0.6;
            double to = num(windows.get(i + 1).get("de"));
            assertTrue(to - num(windows.get(i).get("ate")) >= 1.5 - 1e-9, "it waits at least the back-off time");
            for (double t = from; t < to; t += 0.5) {
                Frame f = at(r, t);
                double d = Math.abs(f.units.get(0).x - f.units.get(1).x);
                assertTrue(d > reach, "out of the window at " + t + " s it keeps away: " + d);
            }
        }
    }

    @Test
    void pokeInTheWindowNeverGoesUnderTheManaReserve() {
        Map<String, Object> dash = new LinkedHashMap<>();
        dash.put("nome", "Fuga");
        dash.put("forma", "avanco");
        dash.put("recarga", 10);
        dash.put("alcance", 400);
        dash.put("velocidade", 1000);
        dash.put("custo", 100);
        dash.put("sem_dano", true);
        Map<String, Object> kit = new LinkedHashMap<>();
        kit.put("raio", 80);
        kit.put("alcance", 525);
        kit.put("espera_ataque", 0.25);
        kit.put("recurso", Map.of("tipo", "mana", "max", 300));
        kit.put("mobilidade", Map.of("3", "avanco"));
        kit.put("habilidades", Map.of("1", strike(700, 2, 100.0), "3", dash));
        List<Arena.Input> in = duel(kit, "cutucar_janela", null, null);
        GamePlan p = in.get(0).plan;
        assertEquals("1", p.pokeSlot);
        assertEquals(List.of("3"), p.reserveSlots);
        Result r = fight(in, 20);
        long pokes = r.fighters.get(0).uses.stream().filter(u -> "1".equals(u.key)).count();
        assertEquals(2, pokes, "300 of mana, 100 a poke, 100 kept for the escape: two pokes");
        assertFalse(r.fighters.get(0).planWindows.isEmpty());
        assertTrue(String.valueOf(r.fighters.get(0).planWindows.get(0).get("fechou")).startsWith("cutucou"),
                r.fighters.get(0).planWindows.toString());
    }

    @Test
    void theSameFightTwiceGivesTheSameWindows() {
        Map<String, Object> kit = new LinkedHashMap<>();
        kit.put("raio", 80);
        kit.put("alcance", 175);
        kit.put("escudo_passivo", Map.of("vida_max", 0.1, "apos_sem_dano", 4));
        kit.put("recurso_de_troca", "escudo_passiva");
        kit.put("habilidades", Map.of("1", strike(300, 6, null)));
        assertEquals(fight(duel(kit, "trocar_recuar", null, null), 25).fighters.get(0).planWindows,
                fight(duel(kit, "trocar_recuar", null, null), 25).fighters.get(0).planWindows);
    }

    /**
     * Rodada 34, part 3: "punir o recurso". The opponent has a dash and spends it at 6 s (10 s of cooldown); the fighter
     * never opens a window while the dash is up, and opens one while it is on cooldown, saying what it punishes.
     */
    @Test
    void punishWaitsForTheDashAndGoesInWhileItIsOnCooldown() {
        Map<String, Object> kit = new LinkedHashMap<>();
        kit.put("raio", 80);
        kit.put("alcance", 175);
        kit.put("espera_ataque", 0.25);
        kit.put("habilidades", Map.of("1", strike(300, 4, null)));
        List<Arena.Input> in = duel(kit, "punir_recurso", null, null);
        assertEquals(GamePlan.PUNISH, in.get(0).plan.resource);
        Map<String, Object> dash = new LinkedHashMap<>();
        dash.put("nome", "Avanço");
        dash.put("forma", "avanco");
        dash.put("recarga", 10);
        dash.put("alcance", 1500);
        dash.put("velocidade", 1000);
        dash.put("sem_dano", true);
        Map<String, Object> rival = new LinkedHashMap<>();
        rival.put("raio", 80);
        rival.put("alcance", 175);
        rival.put("mobilidade", Map.of("3", "avanco"));
        rival.put("habilidades", Map.of("3", dash));
        Arena.Input b = in.get(1);
        b.kit = rival;
        b.forms = new LinkedHashMap<>();
        b.f.ranks = new int[] {0, 0, 1, 0};
        b.autoAbilities = true;
        int cast = ActionSpace.cast(ActionSpace.slotIndex("3"), 0);
        b.policy = (o, m) -> o.time() >= 6 && m.valid(cast) ? Policy.Decision.of(cast) : GUARD.decide(o, m);
        Result r = fight(in, 14);
        double dashAt = r.fighters.get(1).uses.stream().filter(u -> "3".equals(u.key)).mapToDouble(u -> u.t)
                .min().orElse(Double.NaN);
        assertTrue(dashAt >= 6 - 1e-9 && dashAt < 7, "the opponent dashed at 6 s: " + r.fighters.get(1).uses);
        List<Map<String, Object>> windows = r.fighters.get(0).planWindows;
        assertFalse(windows.isEmpty(), "it went in after the dash");
        for (Map<String, Object> w : windows) {
            assertTrue(num(w.get("de")) >= dashAt - 1e-9, "no window while the dash is up: " + w);
        }
        Map<String, Object> first = windows.get(0);
        assertTrue(num(first.get("de")) < dashAt + 10, "it went in while the dash was on cooldown: " + first);
        assertTrue(String.valueOf(first.get("abriu")).contains("em recarga"), first.toString());
        assertTrue(String.valueOf(first.get("abriu")).contains("avanço"), first.toString());
    }
}
