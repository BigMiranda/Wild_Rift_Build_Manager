package com.ornnplanner.arena;

import com.ornnplanner.arena.ArenaSetup.Scenario;
import com.ornnplanner.arena.ArenaSetup.Slot;
import com.ornnplanner.arena.ai.ActionSpace;
import com.ornnplanner.arena.ai.Observation;
import com.ornnplanner.arena.ai.Policy;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.fight.Fighter;
import com.ornnplanner.arena.fight.FighterForge;
import com.ornnplanner.arena.fight.ItemEffect;
import com.ornnplanner.arena.rift.RiftMap;
import com.ornnplanner.arena.style.GamePlan;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.engine.BuildTimeline;
import com.ornnplanner.engine.Stats;
import com.ornnplanner.seed.RuneBook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 38: a scenario's fighters, ready for the {@link Arena} (each champion from a build at a minute, with its ability
 * sheet, brain, plan and level; the ragdolls). The app's {@code ArenaService.prepare} and the browser run this same
 * code; what each one reads elsewhere (a saved build, a guide, the brains and combos of the database, the automatic
 * brain) comes through the methods a subclass gives.
 */
public class ArenaPrep {

    /** Up to 5 per side, 6 with clones (Wukong). */
    public static final int MAX_TEAM = 6;
    /** The automatic brain (it looks at the whole scenario, so it is chosen after every fighter is ready). */
    public static final String AUTO = "auto";

    /** Cooldowns of item actives the combat file does not carry (s). */
    private static final Map<String, Double> ITEM_COOLDOWNS = Map.of(
            "Ampulheta de Zhonya", 90.0, "Armaguarda da Caçadora", 150.0, "Placa Gargolítica", 60.0,
            "Medalhão dos Solari de Ferro", 60.0, "Bênção de Mikael", 120.0, "Cimitarra Mercurial", 90.0,
            "Bandana de Mercúrio", 90.0);

    /** Game minute at which a test ragdoll holds its items (every item bought, the shop's 10:00 rule passed). */
    public static final double DUMMY_ITEMS_MINUTE = 30;

    protected final FighterForge combat;
    protected final Map<String, Object> kits;
    protected final Map<String, Object> map;
    protected final RiftMap rift;
    protected final RuneBook runes;
    /** The game plans' seed (planos_), or null: no slot may ask for a plan. */
    protected final Map<String, Object> plans;

    public ArenaPrep(FighterForge combat, Map<String, Object> kits, Map<String, Object> map, RiftMap rift, RuneBook runes,
                     Map<String, Object> plans) {
        this.combat = combat;
        this.kits = kits;
        this.map = map;
        this.rift = rift;
        this.runes = runes;
        this.plans = plans;
    }

    // ------------------------------------------------------------------ what a subclass gives

    /** A request that cannot be served (the app turns it into a 400). */
    protected RuntimeException fail(String message) {
        return new IllegalArgumentException(message);
    }

    /** A saved build by id (the core knows none). */
    protected BuildData.Build build(Long id) {
        throw fail("Build " + id + " não existe.");
    }

    /** The XP a level starts at (a moment of a whole match), or null. */
    protected Double xpAt(int level) {
        return null;
    }

    /** What a guide gives an Arena slot: the build, its plan, the branch read. */
    public static class Guided {
        public BuildData.Build build;
        public String plan;
        /** The branch read, in words. */
        public List<String> when = new ArrayList<>();
        /** The exit taken (its name; null = the guide has none). */
        public String exit;
    }

    /** A slot's guide read against the scenario; null = no guide reader (the slot plays its build). */
    protected Guided guide(Scenario sc, Slot slot, BuildData.Build base) {
        return null;
    }

    /** The library's active combos of a champion, best first (a level's set when given). */
    protected List<ArenaModel.Combo> combos(String champion, String level) {
        return new ArrayList<>();
    }

    /** The policy of a brain (null = the scripted autopilot); the automatic one is chosen at the end. */
    protected Policy policy(String brain, Arena.Input in) {
        if (brain == null || brain.isBlank() || "script".equals(brain)) {
            return null;
        }
        if ("tactical".equals(brain) || AUTO.equals(brain)) {
            return new com.ornnplanner.arena.ai.TacticalPolicy(in.priority);
        }
        if ("tactical_stand".equals(brain)) {
            return new com.ornnplanner.arena.ai.StandPolicy(in.priority);
        }
        throw fail("Cérebro desconhecido: " + brain + ".");
    }

    /** A players' level by key, or null. */
    protected SkillLevel level(String key) {
        return null;
    }

    /** The automatic brain's choice for the k-th fighter (every fighter ready); null keeps the tactical rules. */
    protected BrainChoice autoChoice(Scenario sc, List<Arena.Input> inputs, int k) {
        return null;
    }

    // ------------------------------------------------------------------ zero-second readings of a build

    /** A build at a minute across a ragdoll. */
    private List<Arena.Input> alone(BuildData.Build build, Double minute) {
        Slot me = new Slot();
        me.team = 0;
        me.build = build;
        me.minute = minute;
        Slot other = new Slot();
        other.team = 1;
        other.dummy = new ArenaModel.Dummy();
        Scenario sc = new Scenario();
        sc.fighters = List.of(me, other);
        return prepare(sc);
    }

    /** The stats a build (saved or not) starts a fight with at a minute: the zero-second run of {@link SeenBy}. */
    public SeenBy.Base startBase(CombatCatalog catalog, BuildData.Build build, Double minute) {
        List<Arena.Input> in = alone(build, minute);
        return SeenBy.base(catalog, map, in.get(0), in.get(1));
    }

    /**
     * What each item and rune effect of a build is worth at a minute, by the fight's own formulas: a zero-second fight
     * against the ragdoll ({@link Arena#withEffectValues}).
     */
    public List<Map<String, Object>> effectValues(CombatCatalog catalog, BuildData.Build build, Double minute) {
        List<Arena.Input> inputs = alone(build, minute);
        // the stats of the planner's sheet at the minute (the conditional effects as the build switches them)
        FighterForge.Combatant c = new FighterForge.Combatant();
        c.build = build;
        c.minute = minute;
        com.ornnplanner.engine.Model.MinutePoint p = combat.plannerPoint(c);
        inputs.get(0).f.sheet = new LinkedHashMap<>(p.total);
        inputs.get(0).f.sheetBase = new LinkedHashMap<>(p.base);
        return new Arena(catalog, map).withoutFrames().withEffectValues().run(inputs, List.of(), 0).fighters.get(0).effectValues;
    }

    // ------------------------------------------------------------------ the preparation

    /** A champion made from its build at a minute: the costly part of the preparation, not changed by a fight. */
    public static final class Made {
        final FighterForge.ArenaBuild build;
        final Map<String, Map<String, Double>> forms;

        Made(FighterForge.ArenaBuild build, Map<String, Map<String, Double>> forms) {
            this.build = build;
            this.forms = forms;
        }
    }

    /**
     * Where many scenarios that repeat the same champions keep them: the champion of the k-th slot, made by
     * {@code make} when it is not there yet. Everything else (places, brains, the automatic choice) is of each scenario.
     */
    public interface Shelf {
        Made of(int slot, java.util.function.Supplier<Made> make);
    }

    /** The arena's champions for a scenario (builds resolved once; training reuses them for every fight). */
    public List<Arena.Input> prepare(Scenario sc) {
        return prepare(sc, null);
    }

    /** As above, with the champions other scenarios already made (null = none). */
    @SuppressWarnings("unchecked")
    public List<Arena.Input> prepare(Scenario sc, Shelf shelf) {
        if (sc.fighters == null || sc.fighters.isEmpty()) {
            throw fail("O cenário não tem campeões.");
        }
        int blue = 0;
        for (Slot s : sc.fighters) {
            if (s.team == 0) {
                blue++;
            }
        }
        int red = sc.fighters.size() - blue;
        if (blue == 0 || red == 0) {
            throw fail("Cada lado precisa de ao menos 1 campeão.");
        }
        if (blue > MAX_TEAM || red > MAX_TEAM) {
            throw fail("No máximo " + MAX_TEAM + " por lado.");
        }
        List<Arena.Input> inputs = new ArrayList<>();
        int[] perTeam = new int[2];
        int[] ofTeam = {blue, red};
        for (Slot slot : sc.fighters) {
            if (slot.dummy != null) {
                Arena.Input in = dummyInput(slot.dummy);
                in.f.team = slot.team;
                in.target = slot.target;
                in.team = plan(sc, slot.team);
                in.followTeam = slot.followTeam;
                double[] start = start(slot.team, perTeam[slot.team]++, ofTeam[slot.team]);
                in.x = slot.x != null ? slot.x : start[0];
                in.y = slot.y != null ? slot.y : start[1];
                if ("reage".equals(slot.dummy.behavior)) {
                    in.policy = new ComboBench.ReactPolicy(in.priority);
                } else {
                    in.policy = (o, m) -> Policy.Decision.of(ActionSpace.IDLE);
                }
                inputs.add(in);
                continue;
            }
            if (slot.buildId == null && slot.build == null) {
                throw fail("Escolha uma build para cada campeão.");
            }
            BuildData.Build found = slot.build != null ? slot.build : build(slot.buildId);
            String guidePlan = null;
            String guideWhen = null;
            if (slot.guideId != null) {
                Guided gr = guide(sc, slot, found);
                if (gr != null && gr.build != null) {
                    found = gr.build;
                    guidePlan = gr.plan;
                    guideWhen = (gr.when.isEmpty() ? "—" : String.join(" · ", gr.when)) + (gr.exit == null ? "" : " → saída " + gr.exit);
                }
            }
            boolean guided = found != slot.build && slot.guideId != null;
            BuildData.Build build = slot.matchSteps != null ? matchBuild(found, slot) : found;
            FighterForge.Combatant c = new FighterForge.Combatant();
            c.buildId = slot.matchSteps != null || guided ? null : slot.buildId;
            c.build = slot.matchSteps != null ? build : guided ? found : slot.build;
            c.minute = slot.minute;
            c.activations = slot.activations;
            c.excludeItems = slot.excludeItems;
            c.replaceItems = slot.replaceItems;
            c.edits = slot.edits;
            c.holdItems = slot.holdItems;
            c.extraItems = slot.extraItems;
            // The champion's name decides its sheet; the sheet's form effects are switched by the arena itself.
            Map<String, Object> kit = (Map<String, Object>) kits.get(combat.championName(build));
            Set<String> forms = new LinkedHashSet<>();
            if (kit != null && kit.get("efeitos_de_forma") instanceof Map) {
                forms.addAll(((Map<String, Object>) kit.get("efeitos_de_forma")).keySet());
            }
            java.util.function.Supplier<Made> make = () -> {
                FighterForge.ArenaBuild x = combat.arenaBuild(c, forms);
                x.fighter.team = slot.team;
                return new Made(x, forms.isEmpty() ? new LinkedHashMap<>() : combat.formDeltas(x, forms));
            };
            Made made = shelf == null ? make.get() : shelf.of(inputs.size(), make);
            FighterForge.ArenaBuild ab = made.build;
            Fighter f = ab.fighter;
            Arena.Input in = new Arena.Input();
            in.f = f;
            in.triggers = ab.triggers;
            in.build = build.name;
            in.kit = kit;
            in.forms = made.forms;
            in.target = slot.target;
            in.team = plan(sc, slot.team);
            in.followTeam = slot.followTeam;
            in.autoAbilities = slot.autoAbilities;
            in.objectives = build.objectives;
            in.startHealth = slot.startHealth;
            in.permanentStacks = slot.permanentStacks;
            if (slot.priority != null && !slot.priority.isEmpty()) {
                in.priority = new ArrayList<>(slot.priority);
            }
            in.combos = combos(in.f.champion, null);   // the library's active combos, best first
            in.policy = policy(slot.brain, in);
            String askedPlan = slot.plan != null && !slot.plan.isBlank() ? slot.plan : guidePlan;
            if (askedPlan != null) {
                if (!knownPlan(askedPlan)) {
                    throw fail("Plano de jogo desconhecido: " + askedPlan + ".");
                }
                in.plan = resolvePlan(askedPlan, kit, f.runes.isEmpty() ? null : f.runes.get(0));
            }
            if (slot.style != null && Observation.STYLES.contains(slot.style)) {
                in.style = slot.style;
            }
            if (slot.skill != null && !slot.skill.isBlank()) {
                SkillLevel lv = level(slot.skill);
                if (lv == null) {
                    throw fail("Nível desconhecido: " + slot.skill + ".");
                }
                in.skill = lv.withSeed(fighterSeed(slot.skillSeed, sc.fighters.indexOf(slot)));
            }
            in.delivery = slot.delivery;
            in.guide = guideWhen;
            in.baseAttackSpeed = f.baseAttackSpeed > 0 ? f.baseAttackSpeed : 0.7;
            in.attackSpeedRatio = f.baseAttackSpeed > 0 ? f.attackSpeedRatio : 0;
            double[] start = sc.rift != null ? riftStart(slot.team, perTeam[slot.team]++) : start(slot.team, perTeam[slot.team]++, ofTeam[slot.team]);
            in.x = slot.x != null ? slot.x : start[0];
            in.y = slot.y != null ? slot.y : start[1];
            for (String item : f.items.keySet()) {
                Double cd = ITEM_COOLDOWNS.get(item);
                for (ItemEffect e : f.effects) {
                    if (e.item.equals(item) && "ativo".equals(e.kind())) {
                        cd = ((Number) e.p.getOrDefault("recarga", 60)).doubleValue();
                    }
                }
                if (cd != null) {
                    in.activeCooldowns.put(item, cd);
                }
            }
            for (String spell : f.spells) {
                for (RuneBook.Spell s : runes.catalog().spells) {
                    if (s.name.equals(spell) && s.cooldown != null) {
                        in.activeCooldowns.put(spell, s.cooldown.doubleValue());
                        break;
                    }
                }
            }
            inputs.add(in);
        }
        // the automatic brain looks at the whole scenario: every fighter must be ready
        for (int k = 0; k < inputs.size(); k++) {
            if (AUTO.equals(sc.fighters.get(k).brain) && sc.fighters.get(k).dummy == null) {
                Arena.Input in = inputs.get(k);
                BrainChoice choice = autoChoice(sc, inputs, k);
                if (choice != null) {
                    in.autoChoice = choice;
                    in.policy = policy(choice.brain, in);
                }
            }
        }
        return inputs;
    }

    /**
     * Rodada 30: whether the fight around {@code slot} is a team fight: at least {@code minimum} living champions of each
     * side within {@code radius} of it (itself counts on its side). Ragdolls and summons do not count.
     */
    public static boolean teamFight(List<Arena.Input> inputs, int slot, double radius, int minimum) {
        Arena.Input me = inputs.get(slot);
        int mine = 0;
        int theirs = 0;
        for (Arena.Input in : inputs) {
            if (in.dummy != null || in.f == null || in.f.champion == null) {
                continue;
            }
            if (com.ornnplanner.nucleo.DetMath.hypot(in.x - me.x, in.y - me.y) > radius + 1e-9) {
                continue;
            }
            if (in.f.team == me.f.team) {
                mine++;
            } else {
                theirs++;
            }
        }
        return mine >= minimum && theirs >= minimum;
    }

    /** The players' level's seed of the k-th fighter (a scenario's seed spread over its fighters). */
    public static long fighterSeed(long seed, int index) {
        long z = seed * 0x9E3779B97F4A7C15L + (index + 1) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private boolean knownPlan(String key) {
        Object p = plans == null ? null : plans.get("planos");
        return p instanceof Map && ((Map<?, ?>) p).containsKey(key);
    }

    private GamePlan resolvePlan(String key, Map<String, Object> kit, String keystone) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String window = null;
        if (keystone != null) {
            RuneBook.Rune r = runes.find(keystone).orElse(null);
            window = r == null ? null : r.window;
        }
        return GamePlan.resolve(plans, key, kit, keystone, window);
    }

    /** A side's plan (null when the scenario has none, as the ones saved before plans). */
    private ArenaModel.TeamPlan plan(Scenario sc, int team) {
        ArenaModel.TeamPlan p = sc.teams != null && team < sc.teams.length ? sc.teams[team] : null;
        if (p != null && p.focus != null && !ArenaModel.TeamPlan.FOCUS.contains(p.focus)) {
            throw fail("Critério de foco desconhecido: " + p.focus + ".");
        }
        return p;
    }

    /** A moment of a whole match: the build's first steps, the level's XP by the minute, gold enough. */
    private BuildData.Build matchBuild(BuildData.Build b, Slot slot) {
        BuildData.Build copy = copy(b);
        copy.id = null;
        copy.steps = new ArrayList<>(b.steps.subList(0, Math.min(b.steps.size(), slot.matchSteps)));
        double minute = slot.minute == null ? 10 : Math.max(1, slot.minute);
        copy.goldPerMin = 1e6;
        Double need = xpAt(slot.matchLevel == null ? 1 : slot.matchLevel);
        copy.xpPerMin = ((need == null ? 0 : need) + 1) / minute;
        copy.matchEnd = minute;
        return copy;
    }

    /** A deep copy of a build (its JSON there and back). */
    protected static BuildData.Build copy(BuildData.Build b) {
        return com.ornnplanner.nucleo.PlannerCodec.decBuildDataBuild(com.ornnplanner.nucleo.PlannerCodec.encBuildDataBuild(b));
    }

    /**
     * The ragdoll's fighter: its stats alone, or wearing a saved build's items and runes at a minute (the build as
     * the planner's "Boneco de pano" unit, with the ragdoll's stats as its base).
     */
    public Arena.Input dummyInput(ArenaModel.Dummy d) {
        if (d.wearBuildId == null && (d.items == null || d.items.isEmpty())) {
            return ComboBench.dummyInput(d);
        }
        if (d.wearBuildId == null) {
            return itemsDummy(d);
        }
        BuildData.Build worn = build(d.wearBuildId);
        BuildData.Build b = copy(worn);
        b.id = null;
        b.unitCode = BuildTimeline.RAGDOLL;
        b.championSetup = null;
        b.ragdollStats = new LinkedHashMap<>();
        b.ragdollStats.put(Stats.MAX_HEALTH, ragdoll(d.health));
        b.ragdollStats.put(Stats.ARMOR, ragdoll(d.armor));
        b.ragdollStats.put(Stats.MAGIC_RESIST, ragdoll(d.magicResist));
        b.ragdollStats.put(Stats.MOVE_SPEED, ragdoll(d.moveSpeed));
        FighterForge.Combatant c = new FighterForge.Combatant();
        c.build = b;
        c.minute = d.wearMinute;
        FighterForge.ArenaBuild ab = combat.arenaBuild(c, java.util.Set.of());
        Fighter f = ab.fighter;
        f.name = d.name == null ? "Boneco de pano" : d.name;
        f.champion = "Boneco de pano";
        f.team = 1;
        f.ranks = new int[4];
        f.abilities = new ArrayList<>();
        Arena.Input in = new Arena.Input();
        in.f = f;
        in.triggers = ab.triggers;
        in.build = worn.name;
        in.baseAttackSpeed = ComboBench.dummyAttackSpeed(d);
        if (d.attackDamage > 0) {
            f.total.put(Stats.ATTACK_DAMAGE, f.total.getOrDefault(Stats.ATTACK_DAMAGE, 0.0) + d.attackDamage);
        }
        in.kit = ComboBench.dummyKit(d);
        ComboBench.withSpells(in, d);
        in.dummy = d;
        return in;
    }

    /**
     * A ragdoll wearing shop items (the effectiveness tests' attackers and allies): the planner's ragdoll unit at level
     * 15 with its stats as base and the items bought at once, so their stats, passives and fight effects count as for a
     * champion; then its other stats on top.
     */
    private Arena.Input itemsDummy(ArenaModel.Dummy d) {
        BuildData.Build b = new BuildData.Build();
        b.name = d.name == null ? "Boneco de pano" : d.name;
        b.unitCode = BuildTimeline.RAGDOLL;
        b.goldPerMin = 1e6;
        b.xpPerMin = 13100 / DUMMY_ITEMS_MINUTE;   // level 15 well before the minute
        b.matchEnd = DUMMY_ITEMS_MINUTE;
        b.steps = new ArrayList<>();
        for (Long id : d.items) {
            if (id != null) {
                b.steps.add(new BuildData.Step(id, true));
            }
        }
        b.ragdollStats = new LinkedHashMap<>();
        b.ragdollStats.put(Stats.MAX_HEALTH, ragdoll(d.health));
        b.ragdollStats.put(Stats.ARMOR, ragdoll(d.armor));
        b.ragdollStats.put(Stats.MAGIC_RESIST, ragdoll(d.magicResist));
        b.ragdollStats.put(Stats.MOVE_SPEED, ragdoll(d.moveSpeed));
        Map<String, Double> extra = d.stats == null ? Map.of() : d.stats;
        b.ragdollStats.put(Stats.ATTACK_DAMAGE, ragdoll(d.attackDamage + extra.getOrDefault(Stats.ATTACK_DAMAGE, 0.0)));
        for (String stat : Stats.UNIT_STATS) {
            if (!b.ragdollStats.containsKey(stat) && extra.containsKey(stat)) {
                b.ragdollStats.put(stat, ragdoll(extra.get(stat)));
            }
        }
        FighterForge.Combatant c = new FighterForge.Combatant();
        c.build = b;
        c.minute = DUMMY_ITEMS_MINUTE;
        FighterForge.ArenaBuild ab = combat.arenaBuild(c, java.util.Set.of());
        Fighter f = ab.fighter;
        f.name = b.name;
        f.champion = "Boneco de pano";
        f.team = 1;
        f.ranks = new int[4];
        f.abilities = new ArrayList<>();
        ComboBench.withStats(f, d, false);
        Arena.Input in = new Arena.Input();
        in.f = f;
        in.triggers = ab.triggers;
        in.build = b.name;
        in.baseAttackSpeed = ComboBench.dummyAttackSpeed(d);
        in.kit = ComboBench.dummyKit(d);
        ComboBench.withSpells(in, d);
        in.dummy = d;
        return in;
    }

    private static BuildData.RagdollStat ragdoll(double base) {
        BuildData.RagdollStat s = new BuildData.RagdollStat();
        s.base = base;
        s.growth = 0.0;
        return s;
    }

    /**
     * A test duel of a sheet (Admin › Fichas): 30 s on autopilot on the single lane against a rival with a sheet, both
     * with the same plain stats (level 13, 3000 health, 150 AD, 90 armor), as in FichasBaraoTest. What each source dealt
     * tells whether the abilities fire and hit. Rodada 38: in the core, so the box's sheets duel in the browser.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> kitDuel(com.ornnplanner.arena.fight.CombatCatalog catalog, Map<String, Object> map,
                                              Map<String, Object> kits, String champion, String other) {
        List<Arena.Input> inputs = new ArrayList<>();
        inputs.add(duelist(champion, 0, 1000, (Map<String, Object>) kits.get(champion)));
        inputs.add(duelist(other, 1, 1900, (Map<String, Object>) kits.get(other)));
        ArenaModel.Result r = new Arena(catalog, map).sampleKind("ficha").withoutFrames().run(inputs, new ArrayList<>(), 30);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("champion", champion);
        out.put("rival", other);
        List<Map<String, Object>> sides = new ArrayList<>();
        for (ArenaModel.FighterStats f : r.fighters) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("champion", f.champion);
            s.put("dealt", f.dealt);
            s.put("taken", f.taken);
            s.put("healed", f.healed);
            s.put("shield", f.shieldAbsorbed);
            s.put("health", f.health);
            s.put("maxHealth", f.maxHealth);
            s.put("deathTime", f.deathTime);
            s.put("bySource", f.damageBySource);
            sides.add(s);
        }
        out.put("sides", sides);
        return out;
    }

    /** A duelist of the sheets' duel: the champion's sheet over plain stats. */
    public static Arena.Input duelist(String name, int team, double x, Map<String, Object> kit) {
        Fighter f = new Fighter();
        f.name = name + (team == 0 ? " (azul)" : " (vermelho)");
        f.champion = name;
        f.team = team;
        f.level = 13;
        f.minute = 14;
        List<Map<String, Double>> both = new ArrayList<>();
        both.add(f.total);
        both.add(f.base);
        for (Map<String, Double> m : both) {
            m.put(Stats.MAX_HEALTH, 3000.0);
            m.put(Stats.ATTACK_DAMAGE, 150.0);
            m.put(Stats.ARMOR, 90.0);
            m.put(Stats.MAGIC_RESIST, 63.0);
            m.put(Stats.MOVE_SPEED, 350.0);
        }
        f.total.put(Stats.ABILITY_HASTE, 20.0);
        f.total.put("% Attack Speed", 30.0);
        f.ranks = new int[] {4, 3, 2, 2};
        Arena.Input in = new Arena.Input();
        in.f = f;
        in.build = name;
        in.kit = kit;
        in.x = x;
        in.y = 0;
        in.baseAttackSpeed = 0.63;
        return in;
    }

    /** Default start on the full map: by the side's fountain. */
    private double[] riftStart(int team, int k) {
        double[] f = team == 0 ? rift.fountainBlue : rift.fountainRed;
        return new double[] {f[0] + (team == 0 ? 1 : -1) * (500 + 120 * k), f[1] + (team == 0 ? 1 : -1) * 300};
    }

    /** Default start: next to the side's Nexus, side by side. */
    private double[] start(int team, int k, int count) {
        List<?> nexus = (List<?>) map.get(team == 0 ? "nexus_azul" : "nexus_vermelho");
        double x = ((Number) nexus.get(0)).doubleValue();
        double y = ((Number) nexus.get(1)).doubleValue() + (k - (count - 1) / 2.0) * 160;
        return new double[] {x, y};
    }
}
