package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.SkillLevel;
import com.ornnplanner.arena.ai.GuidedPolicy;
import com.ornnplanner.arena.ai.Network;
import com.ornnplanner.arena.ai.NeuralPolicy;
import com.ornnplanner.arena.ai.StandPolicy;
import com.ornnplanner.arena.ai.TacticalPolicy;
import com.ornnplanner.arena.style.GamePlan;
import com.ornnplanner.nucleo.Pedido;
import org.springframework.core.io.ClassPathResource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Rodada 36: the fights the core is checked on, as requests ({@link Pedido}): the recorded ones of
 * {@link ArenaScenarios} (scripted autopilot, their golden fingerprints) and fights with every brain the core writes
 * (tactical, standing, a network with weights, a guided one), the levels of Rodada 35 and a game plan.
 */
final class NucleoCases {
    private NucleoCases() {
    }

    static Pedido request(List<Arena.Input> inputs, List<com.ornnplanner.arena.ArenaModel.Action> actions, double duration) {
        Pedido p = new Pedido();
        p.catalog = ArenaScenarios.CATALOG;
        p.map = ArenaScenarios.MAP;
        p.inputs = inputs;
        p.actions = actions;
        p.duration = duration;
        return p;
    }

    /** The recorded fights (golden fingerprints), by their names. */
    static Map<String, Supplier<Pedido>> golden() {
        Map<String, Supplier<Pedido>> out = new LinkedHashMap<>();
        for (ArenaScenarios.Scenario s : ArenaScenarios.all()) {
            out.put(s.name, () -> request(s.inputs.get(), s.actions.get(), s.duration));
        }
        return out;
    }

    /** Deterministic weights of a network (a small LCG), so a learned brain decides something else than its base. */
    static double[] weights(int n, long seed, double scale) {
        double[] w = new double[n];
        long x = seed;
        for (int i = 0; i < n; i++) {
            x = x * 6364136223846793005L + 1442695040888963407L;
            w[i] = ((x >>> 11) / (double) (1L << 53) - 0.5) * 2 * scale;
        }
        return w;
    }

    @SuppressWarnings("unchecked")
    static SkillLevel level(String key, long seed) {
        Map<String, Object> root = com.ornnplanner.seed.SeedYaml.load(new ClassPathResource("seed/niveis_ia_7_3h.yml"));
        return SkillLevel.of(key, (Map<String, Object>) ((Map<String, Object>) root.get("niveis")).get(key)).withSeed(seed);
    }

    static GamePlan plan(String key, Map<String, Object> kit) {
        return GamePlan.resolve(com.ornnplanner.seed.SeedYaml.load(new ClassPathResource("seed/planos_7_3h.yml")), key, kit, null, null);
    }

    /** Fights with brains, levels and a plan (no golden: the core through its JSON must give what it gives directly). */
    static Map<String, Supplier<Pedido>> brains() {
        Map<String, Supplier<Pedido>> out = new LinkedHashMap<>();
        out.put("tatico Ornn x Darius", () -> {
            Arena.Input a = ArenaScenarios.champion("Ornn", 0, 1000, 0, 3200, 140, 120);
            Arena.Input b = ArenaScenarios.champion("Darius", 1, 1900, 60, 2800, 165, 90);
            a.policy = new TacticalPolicy(a.priority);
            b.policy = new TacticalPolicy(b.priority);
            return request(new ArrayList<>(List.of(a, b)), new ArrayList<>(), 60);
        });
        out.put("parado Vayne x Rumble", () -> {
            Arena.Input a = ArenaScenarios.champion("Vayne", 0, 1000, 0, 2400, 180, 60);
            Arena.Input b = ArenaScenarios.champion("Rumble", 1, 1800, 0, 2800, 120, 80);
            a.policy = new StandPolicy(a.priority);
            b.policy = new TacticalPolicy(b.priority, 0);
            return request(new ArrayList<>(List.of(a, b)), new ArrayList<>(), 60);
        });
        out.put("rede Darius x K'Sante", () -> {
            Arena.Input a = ArenaScenarios.champion("Darius", 0, 1000, 80, 2900, 165, 90);
            Arena.Input b = ArenaScenarios.champion("K'Sante", 1, 1900, -80, 3400, 130, 150);
            Network n = Network.league();
            a.policy = NeuralPolicy.everyStep(n.withWeights(weights(n.size(), 7, 0.08)), a.priority);
            a.style = "agressivo";
            b.policy = new NeuralPolicy(Network.zeros(Network.DEFAULT_LAYERS).withWeights(weights(Network.count(Network.DEFAULT_LAYERS), 11, 0.05)), b.priority);
            return request(new ArrayList<>(List.of(a, b)), new ArrayList<>(), 60);
        });
        out.put("guiada Renekton x Ornn", () -> {
            Arena.Input a = ArenaScenarios.champion("Renekton", 0, 1000, 0, 3000, 170, 90);
            Arena.Input b = ArenaScenarios.champion("Ornn", 1, 1900, 0, 3400, 130, 140);
            Network n = Network.league();
            a.policy = new GuidedPolicy(NeuralPolicy.everyStep(n.withWeights(weights(n.size(), 3, 0.05)), a.priority),
                    GuidedPolicy.dontOverwriteMarks());
            b.policy = new TacticalPolicy(b.priority);
            return request(new ArrayList<>(List.of(a, b)), new ArrayList<>(), 60);
        });
        out.put("niveis Lux x Ziggs", () -> {
            Arena.Input a = ArenaScenarios.champion("Lux", 0, 1000, 0, 2200, 90, 60);
            Arena.Input b = ArenaScenarios.champion("Ziggs", 1, 1900, 0, 2200, 90, 60);
            a.f.total.put(Stats.ABILITY_POWER, 300.0);
            b.f.total.put(Stats.ABILITY_POWER, 300.0);
            a.policy = new TacticalPolicy(a.priority);
            b.policy = new TacticalPolicy(b.priority);
            a.skill = level("medio", 101);
            b.skill = level("facil", 202);
            return request(new ArrayList<>(List.of(a, b)), new ArrayList<>(), 45);
        });
        out.put("plano Darius x Vayne", () -> {
            Arena.Input a = ArenaScenarios.champion("Darius", 0, 1000, 0, 2900, 165, 90);
            Arena.Input b = ArenaScenarios.champion("Vayne", 1, 1900, 0, 2400, 180, 60);
            a.policy = new TacticalPolicy(a.priority);
            a.plan = plan("trocar_recuar", a.kit);
            b.policy = new TacticalPolicy(b.priority);
            return request(new ArrayList<>(List.of(a, b)), new ArrayList<>(), 60);
        });
        out.put("2x2 sem quadros", () -> {
            List<Arena.Input> in = new ArrayList<>(List.of(ArenaScenarios.champion("Ornn", 0, 1000, -150, 3400, 130, 140),
                    ArenaScenarios.champion("Vayne", 0, 800, 150, 2300, 185, 55), ArenaScenarios.champion("Darius", 1, 1900, -150, 2900, 165, 90),
                    ArenaScenarios.champion("Lux", 1, 2100, 150, 2100, 90, 55)));
            for (Arena.Input i : in) {
                i.policy = new TacticalPolicy(i.priority);
            }
            Pedido p = request(in, new ArrayList<>(), 60);
            p.frames = false;
            p.stopWhenQuiet = 6.0;
            return p;
        });
        return out;
    }

    static Map<String, Supplier<Pedido>> all() {
        Map<String, Supplier<Pedido>> out = new LinkedHashMap<>(golden());
        out.putAll(brains());
        return out;
    }
}
