package com.ornnplanner.nucleo;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaPrep;
import com.ornnplanner.arena.ArenaSetup.Scenario;
import com.ornnplanner.arena.BrainChoice;
import com.ornnplanner.arena.SkillLevel;
import com.ornnplanner.arena.ai.Policy;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.fight.FighterForge;
import com.ornnplanner.arena.rift.RiftMap;
import com.ornnplanner.arena.rift.RiftRules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 38, step 3: the app's {@code POST /api/arena/run} in the browser. A scenario (the Arena screen's JSON) is
 * prepared by the same {@link ArenaPrep} the app runs, over the planner's data ({@link Planejador}), the fight's seeds
 * and the brains the export wrote ({@code /api/caixa/cerebros}), then fought by the same {@link Arena}.
 *
 * <p>What differs from the app: no saved builds by id (the screen sends each build inline), no guide reading, and the
 * automatic brain plays what the app picks with no scenario of its own ({@code AutoBrain.general}), lane or team fight
 * by the app's own rule ({@link ArenaPrep#teamFight}).
 */
public final class ArenaCaixa {

    /** The fight's length limit (s), as the app's. */
    public static final double MAX_DURATION = 180;

    private final ArenaPrep prep;
    private final Map<String, Object> sheets;
    private final CombatCatalog catalog;
    private final Map<String, Object> map;
    private final RiftMap rift;
    private final RiftRules rules;

    @SuppressWarnings("unchecked")
    private ArenaCaixa(Planejador planner, Pedido seeds, Map<String, Object> levelsTree, Map<String, Object> brains) {
        this.catalog = seeds.catalog;
        Map<String, Object> kits = planner.seed("kits");
        this.map = kits == null ? seeds.map : (Map<String, Object>) kits.get("mapa");
        Map<String, Object> rm = planner.seed("mapa_rift");
        this.rift = rm == null ? null : new RiftMap(rm);
        Map<String, Object> ob = planner.seed("objetivos");
        this.rules = ob == null ? null : new RiftRules(ob);
        Map<String, SkillLevel> levels = new LinkedHashMap<>();
        if (levelsTree != null) {
            levelsTree.forEach((k, v) -> levels.put(k, FightCodec.decSkillLevel(v)));
        }
        Map<String, Object> automatic = brains == null ? Map.of() : (Map<String, Object>) brains.getOrDefault("automatico", Map.of());
        Map<String, Object> ais = brains == null ? Map.of() : (Map<String, Object>) brains.getOrDefault("ias", Map.of());
        Map<String, Object> combos = brains == null ? Map.of() : (Map<String, Object>) brains.getOrDefault("combos", Map.of());
        Map<String, Object> rule = brains == null ? null : (Map<String, Object>) brains.get("luta_em_equipe");
        double radius = rule == null ? 1500 : ((Number) rule.get("raio")).doubleValue();
        int minimum = rule == null ? 3 : ((Number) rule.get("minimo")).intValue();
        FighterForge forge = new FighterForge(planner, planner.champions(), catalog, planner.itemEffects(), planner.runes());
        Map<String, Object> sheets = kits == null ? new LinkedHashMap<>() : (Map<String, Object>) kits.get("campeoes");
        this.sheets = sheets;
        this.prep = new ArenaPrep(forge, sheets, map, rift, planner.runes(), planner.seed("planos")) {
            @Override
            protected com.ornnplanner.engine.BuildData.Build build(Long id) {
                com.ornnplanner.engine.BuildData.Build b = given.get(String.valueOf(id));
                if (b == null) {
                    throw fail("Build " + id + " não existe.");
                }
                return b;
            }

            @Override
            protected Double xpAt(int level) {
                return planner.xpAt(level);
            }

            @Override
            protected List<ArenaModel.Combo> combos(String champion, String level) {
                return comboList(combos, level == null ? "todos" : level, champion);
            }

            @Override
            protected Policy policy(String brain, Arena.Input in) {
                if (brain == null || !brain.startsWith("ai:")) {
                    return super.policy(brain, in);
                }
                Map<String, Object> ai = (Map<String, Object>) ais.get(brain.substring(3));
                if (ai == null) {
                    throw fail("A IA " + brain.substring(3) + " não está no site.");
                }
                String owner = String.valueOf(ai.get("dono"));
                if (!owner.equalsIgnoreCase(in.f.champion) && !owner.startsWith("class:")) {
                    throw fail("A IA v" + ai.get("versao") + " é de " + owner + ", não de " + in.f.champion + ".");
                }
                Object level = ai.get("nivel");
                in.combos = "descobertos".equals(level) ? comboList(combos, "descobertos", in.f.champion)
                        : "dicas".equals(level) ? comboList(combos, "todos", in.f.champion) : new ArrayList<>();
                return FightCodecBase.decPolicy(ai.get("politica"), in.priority);
            }

            @Override
            protected SkillLevel level(String key) {
                return levels.get(key);
            }

            @Override
            protected BrainChoice autoChoice(Scenario sc, List<Arena.Input> inputs, int k) {
                boolean team = ArenaPrep.teamFight(inputs, k, radius, minimum);
                Map<String, Object> pair = (Map<String, Object>) automatic.get(inputs.get(k).f.champion);
                Object c = pair == null ? null : pair.get(team ? "equipe" : "rota");
                BrainChoice choice = c == null ? null : FightCodec.decBrainChoice(c);
                if (choice == null) {
                    choice = new BrainChoice();
                    choice.kind = "tatico";
                    choice.brain = "tactical";
                    choice.fight = team ? "equipe" : "rota";
                }
                choice.fighter = k;
                return choice;
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static List<ArenaModel.Combo> comboList(Map<String, Object> combos, String kind, String champion) {
        Map<String, Object> byChampion = (Map<String, Object>) combos.get(kind);
        Object list = byChampion == null ? null : byChampion.get(champion);
        List<ArenaModel.Combo> out = FightCodecBase.toList(list, FightCodec::decArenaModelCombo);
        return out == null ? new ArrayList<>() : out;
    }

    /** The box's Arena: the planner, the fight's seeds ({@code catalogo}, {@code mapa}), the levels and the brains. */
    @SuppressWarnings("unchecked")
    public static ArenaCaixa of(Planejador planner, Pedido seeds, Object levels, Object brains) {
        return new ArenaCaixa(planner, seeds, (Map<String, Object>) levels, (Map<String, Object>) brains);
    }

    /** A scenario, as the app's {@code ArenaService.run} fights it. */
    public ArenaModel.Result run(Scenario sc) {
        List<Arena.Input> inputs = prep.prepare(sc);
        Arena a = new Arena(catalog, map).withSafeZone(sc.safeZone).withRift(rift, rules, sc.rift)
                .withObjectives(rules, sc.objectives).withPrecaution(!Boolean.FALSE.equals(sc.precaution));
        double duration = Math.max(5, Math.min(MAX_DURATION, sc.duration <= 0 ? 60 : sc.duration));
        ArenaModel.Result r = a.run(inputs, sc.actions == null ? new ArrayList<>() : sc.actions, duration);
        for (Arena.Input in : inputs) {
            if (in.autoChoice != null) {
                r.brainChoices.add(in.autoChoice);
            }
        }
        return r;
    }

    /** Builds a scenario names by id (a ragdoll wearing one): {@code construcoes} beside the scenario, id -> build. */
    private final Map<String, com.ornnplanner.engine.BuildData.Build> given = new LinkedHashMap<>();

    /**
     * The same from and to the JSON (the screen's scenario, every fighter's build inline, the builds a ragdoll wears in
     * {@code construcoes}; the result as the core writes it).
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> run(Object scenarioTree) {
        given.clear();
        Object worn = scenarioTree instanceof Map ? ((Map<String, Object>) scenarioTree).get("construcoes") : null;
        if (worn instanceof Map) {
            ((Map<String, Object>) worn).forEach((id, b) -> given.put(id, PlannerCodec.decBuildDataBuild(b)));
        }
        return FightCodec.encArenaModelResult(run(PlannerCodec.decArenaSetupScenario(scenarioTree)));
    }

    /** The sheets' duel (Admin › Fichas), as the app's {@code GET /api/arena/kits/duel}. */
    public Map<String, Object> duel(String champion, String rival) {
        String other = rival == null || rival.isEmpty() ? "Ornn" : rival;
        if (!sheets.containsKey(champion) || !sheets.containsKey(other)) {
            throw new IllegalArgumentException("sem ficha: " + (sheets.containsKey(champion) ? other : champion));
        }
        return ArenaPrep.kitDuel(catalog, map, sheets, champion, other);
    }

    /** What a build starts a fight with at a minute, as the app's {@code ArenaService.startBase}. */
    public com.ornnplanner.arena.SeenBy.Base startBase(com.ornnplanner.engine.BuildData.Build build, Double minute) {
        return prep.startBase(catalog, build, minute);
    }

    /** What each effect of a build is worth at a minute, as the app's {@code ArenaService.effectValues}. */
    public List<Map<String, Object>> effectValues(com.ornnplanner.engine.BuildData.Build build, Double minute) {
        return prep.effectValues(catalog, build, minute);
    }

    /** The prepared fighters of a scenario (the sheets' duel and the tests). */
    public List<Arena.Input> prepare(Scenario sc) {
        return prep.prepare(sc);
    }
}
