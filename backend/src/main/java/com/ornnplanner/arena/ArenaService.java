package com.ornnplanner.arena;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaSetup.Scenario;
import com.ornnplanner.arena.ArenaSetup.Slot;
import com.ornnplanner.arena.ai.NeuralPolicy;
import com.ornnplanner.arena.ai.PolicyRepository;
import com.ornnplanner.arena.ai.TacticalPolicy;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.fight.FighterBuilder;
import com.ornnplanner.arena.fight.Fighter;
import com.ornnplanner.arena.fight.ItemEffect;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.RuneCatalog;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Orchestrated matchups: runs a scenario on the arena (each champion from a saved build at a minute, with its ability
 * sheet from {@code kits_<patch>.yml}) and stores scenarios (table arena_scenario, as JSON).
 */
@Service
public class ArenaService {

    /** Up to 5 per side, 6 with clones (Wukong). */
    public static final int MAX_TEAM = 6;
    public static final double MAX_DURATION = 180;
    /** The brain of the effectiveness fights: the tactical rules without running away. */
    public static final String STAND = "tactical_stand";

    /** Cooldowns of item actives the combat file does not carry (s). */
    private static final Map<String, Double> ITEM_COOLDOWNS = Map.of(
            "Ampulheta de Zhonya", 90.0, "Armaguarda da Caçadora", 150.0, "Placa Gargolítica", 60.0,
            "Medalhão dos Solari de Ferro", 60.0, "Bênção de Mikael", 120.0, "Cimitarra Mercurial", 90.0,
            "Bandana de Mercúrio", 90.0);

    private final FighterBuilder combat;
    private final CombatCatalog catalog;
    private final BuildRepository builds;
    private final RuneCatalog runes;
    private final JdbcTemplate jdbc;
    private final PolicyRepository policies;
    private final ComboRepository combos;
    private final AutoBrain auto;
    private final com.ornnplanner.service.PlannerService planner;
    private final Map<String, Object> kits = new LinkedHashMap<>();
    private final Map<String, Object> map = new LinkedHashMap<>();
    private final com.ornnplanner.arena.rift.RiftMap rift;
    private final com.ornnplanner.arena.rift.RiftRules rules;
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @SuppressWarnings("unchecked")
    /** Rodada 28: the game plans (set by Spring; null in a hand-made service, where no slot asks for a plan). */
    private com.ornnplanner.arena.style.PlanCatalog plans;

    /** Rodada 35: the players' levels (null in a hand-made service, where no slot asks for one). */
    private SkillLevels levels;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setLevels(SkillLevels levels) {
        this.levels = levels;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setPlans(com.ornnplanner.arena.style.PlanCatalog plans) {
        this.plans = plans;
    }

    public com.ornnplanner.arena.style.PlanCatalog plans() {
        return plans;
    }

    /** Rodada 28, part 6: a guide read for an Arena slot (set by Spring; null in a hand-made service). */
    public interface GuideReader {
        /** The build the guide gives against these enemies (champion names; lane opponent among them) and its plan. */
        GuideRead read(long guideId, BuildRepository.Build base, String champion, List<String> enemies, String laneOpponent,
                       List<String> allies);

        /**
         * Rodada 34: the same with the fight's minute (an exit's rules give the plan of the minute) and an exit asked by id
         * (null = the best exit of this match, by its note in context).
         */
        default GuideRead read(long guideId, BuildRepository.Build base, String champion, List<String> enemies, String laneOpponent,
                               List<String> allies, double minute, String exitId) {
            return read(guideId, base, champion, enemies, laneOpponent, allies);
        }
    }

    /** What a guide gives an Arena slot. */
    public static class GuideRead {
        public BuildRepository.Build build;
        public String plan;
        /** The branch read, in words (for the result's notes). */
        public List<String> when = new ArrayList<>();
        /** Rodada 34: the exit taken (its name; null = the guide has none). */
        public String exit;
    }

    private GuideReader guideReader;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setGuideReader(@org.springframework.context.annotation.Lazy GuideReader guideReader) {
        this.guideReader = guideReader;
    }

    public ArenaService(FighterBuilder combat, CombatCatalog catalog, BuildRepository builds, RuneCatalog runes,
                        JdbcTemplate jdbc, PolicyRepository policies, ComboRepository combos, AutoBrain auto,
                        com.ornnplanner.service.PlannerService planner,
                        @Value("${planner.seed.kits:classpath:seed/kits_7_3h.yml}") Resource kitsFile,
                        @Value("${planner.seed.rift:classpath:seed/mapa_7_3d.yml}") Resource riftFile,
                        @Value("${planner.seed.objectives:classpath:seed/objetivos_7_3d.yml}") Resource rulesFile) {
        this.combat = combat;
        this.catalog = catalog;
        this.builds = builds;
        this.runes = runes;
        this.jdbc = jdbc;
        this.policies = policies;
        this.combos = combos;
        this.auto = auto;
        this.planner = planner;
        this.rift = new com.ornnplanner.arena.rift.RiftMap(com.ornnplanner.seed.SeedYaml.load(riftFile));
        this.rules = new com.ornnplanner.arena.rift.RiftRules(com.ornnplanner.seed.SeedYaml.load(rulesFile));
        try (InputStream in = kitsFile.getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            kits.putAll((Map<String, Object>) root.get("campeoes"));
            map.putAll((Map<String, Object>) root.get("mapa"));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + kitsFile, e);
        }
    }

    /** The ability sheets and the map, for the screen (ranges to draw, shapes, sources). */
    public Map<String, Object> kits() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mapa", map);
        out.put("campeoes", kits);
        return out;
    }

    /**
     * Admin › Fichas (Rodada 18): every sheet with what the validator says about it and how many of its numbers are
     * estimates, for reviewing and fixing the sheets champion by champion.
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> kitReview() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, Object> e : kits.entrySet()) {
            Map<String, Object> kit = (Map<String, Object>) e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("champion", e.getKey());
            row.put("quality", kit.get("qualidade"));
            row.put("gaps", kit.getOrDefault("lacunas", List.of()));
            row.put("note", kit.get("nota"));
            row.put("problems", com.ornnplanner.arena.fight.SheetValidator.check(e.getKey(), kit));
            int abilities = 0;
            int estimated = 0;
            Object habs = kit.get("habilidades");
            if (habs instanceof Map) {
                for (Object a : ((Map<String, Object>) habs).values()) {
                    abilities++;
                    Object src = a instanceof Map ? ((Map<String, Object>) a).get("fontes") : null;
                    if (src != null && String.valueOf(src).contains("EST")) {
                        estimated++;
                    }
                }
            }
            row.put("abilities", abilities);
            row.put("estimated", estimated);
            row.put("kit", kit);
            out.add(row);
        }
        return out;
    }

    /**
     * A test duel of a sheet (Admin › Fichas): 30 s on autopilot on the single lane against a rival with a sheet, both
     * with the same plain stats (level 13, 3000 health, 150 AD, 90 armor), as in FichasBaraoTest. What each source dealt
     * tells whether the abilities fire and hit.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> kitDuel(String champion, String rival) {
        String other = rival == null || rival.isBlank() ? "Ornn" : rival;
        if (!kits.containsKey(champion) || !kits.containsKey(other)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "sem ficha: " + (kits.containsKey(champion) ? other : champion));
        }
        List<Arena.Input> inputs = new ArrayList<>();
        inputs.add(duelist(champion, 0, 1000, (Map<String, Object>) kits.get(champion)));
        inputs.add(duelist(other, 1, 1900, (Map<String, Object>) kits.get(other)));
        ArenaModel.Result r = new Arena(catalog, map).sampleKind("ficha").withoutFrames().run(inputs, List.of(), 30);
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

    /** Rodada 21.d: the proof of life of every sheet (cached until the sheets change, i.e. the backend restarts). */
    private volatile List<KitProofOfLife.Row> proof;

    public List<KitProofOfLife.Row> kitProof() {
        List<KitProofOfLife.Row> p = proof;
        if (p == null) {
            synchronized (this) {
                if (proof == null) {
                    proof = proofOfLife().all();
                }
                p = proof;
            }
        }
        return p;
    }

    /** The proof of life of one sheet, run now (after a fix in the sheet file, on a restarted backend). */
    public KitProofOfLife.Row kitProof(String champion) {
        if (!kits.containsKey(champion)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "sem ficha: " + champion);
        }
        return proofOfLife().check(champion);
    }

    private KitProofOfLife proofOfLife() {
        com.ornnplanner.seed.ChampionCatalog champions = combat.champions();
        return new KitProofOfLife(catalog, map, kits,
                name -> champions.find(com.ornnplanner.seed.ChampionCatalog.code(name)).orElse(null));
    }

    private static Arena.Input duelist(String name, int team, double x, Map<String, Object> kit) {
        Fighter f = new Fighter();
        f.name = name + (team == 0 ? " (azul)" : " (vermelho)");
        f.champion = name;
        f.team = team;
        f.level = 13;
        f.minute = 14;
        for (Map<String, Double> m : List.of(f.total, f.base)) {
            m.put(com.ornnplanner.engine.Stats.MAX_HEALTH, 3000.0);
            m.put(com.ornnplanner.engine.Stats.ATTACK_DAMAGE, 150.0);
            m.put(com.ornnplanner.engine.Stats.ARMOR, 90.0);
            m.put(com.ornnplanner.engine.Stats.MAGIC_RESIST, 63.0);
            m.put(com.ornnplanner.engine.Stats.MOVE_SPEED, 350.0);
        }
        f.total.put(com.ornnplanner.engine.Stats.ABILITY_HASTE, 20.0);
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

    public ArenaModel.Result run(Scenario sc) {
        return run(sc, "tela");
    }

    /** The fight, written to the history of the AIs that played it. */
    public ArenaModel.Result run(Scenario sc, String source) {
        List<Arena.Input> inputs = prepare(sc);
        ArenaModel.Result r = arena(sc).run(inputs, sc.actions == null ? List.of() : sc.actions, duration(sc));
        for (Arena.Input in : inputs) {
            if (in.autoChoice != null) {
                r.brainChoices.add(in.autoChoice);
            }
        }
        auto.record(sc, inputs, r, source);
        return r;
    }

    /**
     * A build at a moment of a whole match: only its first purchases, all held, at the level the match says. The planner
     * makes the fighter, with gold to spare and the experience of that level at the minute.
     */
    private BuildRepository.Build matchBuild(BuildRepository.Build b, Slot slot) {
        BuildRepository.Build copy = JSON.convertValue(b, BuildRepository.Build.class);
        copy.id = null;
        copy.steps = new ArrayList<>(b.steps.subList(0, Math.min(b.steps.size(), slot.matchSteps)));
        double minute = slot.minute == null ? 10 : Math.max(1, slot.minute);
        copy.goldPerMin = 1e6;
        Double need = planner.referenceData().xpTable.get(slot.matchLevel == null ? 1 : slot.matchLevel);
        copy.xpPerMin = ((need == null ? 0 : need) + 1) / minute;
        copy.matchEnd = minute;
        return copy;
    }

    /**
     * Rodada 28, part 6: a slot's guide read against the scenario's other side: their champions, the lane opponent the
     * one in the same place on its side (else the first). Ragdolls are not champions and are left out.
     */
    private GuideRead readGuide(Scenario sc, Slot slot, BuildRepository.Build base) {
        List<String> enemies = new ArrayList<>();
        List<String> allies = new ArrayList<>();
        int mine = 0;
        int at = 0;
        for (Slot s : sc.fighters) {
            if (s == slot) {
                mine = at;
            }
            if (s.team == slot.team) {
                at++;
            }
        }
        String lane = null;
        int k = 0;
        for (Slot s : sc.fighters) {
            if (s == slot || s.dummy != null || s.buildId == null && s.build == null) {
                continue;
            }
            FighterBuilder.Combatant e = new FighterBuilder.Combatant();
            e.buildId = s.buildId;
            e.build = s.build;
            String name = combat.championName(e);
            if (s.team == slot.team) {
                allies.add(name);
                continue;
            }
            enemies.add(name);
            if (k++ == mine) {
                lane = name;
            }
        }
        if (lane == null && !enemies.isEmpty()) {
            lane = enemies.get(0);
        }
        FighterBuilder.Combatant me = new FighterBuilder.Combatant();
        me.build = base;
        try {
            return guideReader.read(slot.guideId, base, combat.championName(me), enemies, lane, allies, slot.minute, slot.guideExit);
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A guia " + slot.guideId + " não pôde ser lida: " + e.getMessage());
        }
    }

    /** The champion of a combatant. */
    public String championOf(FighterBuilder.Combatant c) {
        return combat.championName(c);
    }

    /** The seeds the fight core takes once (Rodada 37, the box's Arena): the combat catalog and the lane's map. */
    public Map<String, Object> coreSeeds() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("catalogo", catalog.tree());
        m.put("mapa", map);
        return m;
    }

    /** The prepared champions of a scenario, for who keeps them apart and runs many fights on them. */
    public List<Arena.Input> prepareSlots(Scenario sc) {
        return prepare(sc);
    }

    /** A fight on the single lane of prepared champions, numbers only, until a side falls. */
    public ArenaModel.Result runPlain(List<Arena.Input> inputs, double duration) {
        return new Arena(catalog, map).sampleKind("luta").withObjectives(rules, null).withoutFrames().run(new ArrayList<>(inputs), List.of(), duration);
    }

    /** A fight of a whole match: prepared champions, on the full map, ended by a few seconds of quiet. */
    public ArenaModel.Result matchFight(List<Arena.Input> inputs, Scenario sc, double quiet) {
        return arena(sc).sampleKind("partida").withoutFrames().stopWhenQuiet(quiet).run(inputs, List.of(), sc.duration);
    }

    /** The arena of a scenario: its map, safe zone and objectives. */
    private Arena arena(Scenario sc) {
        return new Arena(catalog, map).withSafeZone(sc.safeZone).withRift(rift, rules, sc.rift).withObjectives(rules, sc.objectives)
                .withPrecaution(!Boolean.FALSE.equals(sc.precaution));
    }

    public com.ornnplanner.arena.rift.RiftMap riftMap() {
        return rift;
    }

    public com.ornnplanner.arena.rift.RiftRules riftRules() {
        return rules;
    }

    /** What the automatic brain would pick for each slot that has it, without running the fight. */
    public List<BrainChoice> autoChoices(Scenario sc) {
        List<BrainChoice> out = new ArrayList<>();
        for (Arena.Input in : prepare(sc)) {
            if (in.autoChoice != null) {
                out.add(in.autoChoice);
            }
        }
        return out;
    }

    /**
     * What each item and rune effect of a build (saved or not) is worth at a minute, by the fight's own formulas: a
     * zero-second fight against the ragdoll ({@link Arena#withEffectValues}).
     */
    public List<Map<String, Object>> effectValues(BuildRepository.Build build, Double minute) {
        Scenario sc = new Scenario();
        Slot me = new Slot();
        me.team = 0;
        me.build = build;
        me.minute = minute;
        Slot other = new Slot();
        other.team = 1;
        other.dummy = new ArenaModel.Dummy();
        sc.fighters = List.of(me, other);
        List<Arena.Input> inputs = prepare(sc);
        // the stats of the planner's sheet at the minute (the conditional effects as the build switches them)
        FighterBuilder.Combatant c = new FighterBuilder.Combatant();
        c.build = build;
        c.minute = minute;
        com.ornnplanner.engine.Model.MinutePoint p = combat.plannerPoint(c);
        inputs.get(0).f.sheet = new LinkedHashMap<>(p.total);
        inputs.get(0).f.sheetBase = new LinkedHashMap<>(p.base);
        return new Arena(catalog, map).withoutFrames().withEffectValues().run(inputs, List.of(), 0).fighters.get(0).effectValues;
    }

    /**
     * The champion's passive and abilities of a build at a minute, by the fight's own formulas and against a target
     * (a ragdoll; null = the lab's, 10000 health and 100 / 100): a zero-second fight ({@link Arena#withAbilityValues}).
     */
    public List<Map<String, Object>> abilityValues(BuildRepository.Build build, Double minute, ArenaModel.Dummy target) {
        Scenario sc = new Scenario();
        Slot me = new Slot();
        me.team = 0;
        me.build = build;
        me.minute = minute;
        Slot other = new Slot();
        other.team = 1;
        other.dummy = target != null ? target : new ArenaModel.Dummy();
        sc.fighters = List.of(me, other);
        return new Arena(catalog, map).withoutFrames().withAbilityValues().run(prepare(sc), List.of(), 0).fighters.get(0).abilityValues;
    }

    /** The stats a build (saved or not) starts a fight with at a minute: the zero-second run of {@link SeenBy}. */
    public SeenBy.Base startBase(BuildRepository.Build build, Double minute) {
        Slot me = new Slot();
        me.team = 0;
        me.build = build;
        me.minute = minute;
        Slot other = new Slot();
        other.team = 1;
        other.dummy = new ArenaModel.Dummy();
        Scenario sc = new Scenario();
        sc.fighters = List.of(me, other);
        List<Arena.Input> in = prepare(sc);
        return SeenBy.base(catalog, map, in.get(0), in.get(1));
    }

    /** A fight of prepared champions without frames (numbers only): the effectiveness tests reuse their inputs. */
    public ArenaModel.Result runInputs(List<Arena.Input> inputs, double duration) {
        return runInputs(inputs, List.of(), duration);
    }

    /** The same with orders of the timeline. */
    public ArenaModel.Result runInputs(List<Arena.Input> inputs, List<ArenaModel.Action> actions, double duration) {
        return new Arena(catalog, map).sampleKind("efetividade").withObjectives(rules, null).withoutFrames().stopWhenDead(0).run(inputs, actions, duration);
    }

    /**
     * What fighter 0 decides over the whole fight, as orders of the timeline: it holds at 1 health, so the orders also
     * cover a fight that lasts longer than this one would.
     */
    public List<ArenaModel.Action> recordOrders(List<Arena.Input> inputs, double duration) {
        List<ArenaModel.Action> out = new ArrayList<>();
        for (ArenaModel.Action a : new Arena(catalog, map).withObjectives(rules, null).withoutFrames().recordOrders().holdAtOne(0).run(inputs, List.of(), duration).policyOrders) {
            if (a.fighter == 0) {
                out.add(a);
            }
        }
        return out;
    }

    /**
     * Rodada 22: a scenario without frames whose rows (one per champion, with the behavior's measures) go to
     * {@code listener}; the inputs prepared once can be run again with another seed by {@link #runMeasured(List, Scenario,
     * java.util.function.Consumer)}.
     */
    public ArenaModel.Result runMeasured(Scenario sc, java.util.function.Consumer<com.ornnplanner.learn.Samples.Fight> listener) {
        return runMeasured(prepare(sc), sc, listener);
    }

    public ArenaModel.Result runMeasured(List<Arena.Input> inputs, Scenario sc,
                                         java.util.function.Consumer<com.ornnplanner.learn.Samples.Fight> listener) {
        return arena(sc).sampleKind("caso").withoutFrames().measured(listener)
                .run(new ArrayList<>(inputs), sc.actions == null ? List.of() : sc.actions, duration(sc));
    }

    /** The same fight without frames (numbers only). */
    public ArenaModel.Result runQuiet(Scenario sc) {
        List<Arena.Input> inputs = prepare(sc);
        return arena(sc).withoutFrames().run(inputs, sc.actions == null ? List.of() : sc.actions, duration(sc));
    }

    /**
     * The value of each item of each champion in the scenario: the same fight without the item (no frames, the runs in
     * parallel). One fight per item, so it is asked for, not run with every fight.
     */
    public List<ArenaModel.ItemValue> itemValues(Scenario sc) {
        return itemValues(sc, null);
    }

    /** The same, only for the items of one slot (null = every slot). */
    public List<ArenaModel.ItemValue> itemValues(Scenario sc, Integer onlySlot) {
        List<Arena.Input> base = prepare(sc);
        List<ArenaModel.ItemValue> rows = new ArrayList<>();
        List<java.util.concurrent.Callable<ArenaModel.Result>> runs = new ArrayList<>();
        for (int k = 0; k < sc.fighters.size(); k++) {
            Slot slot = sc.fighters.get(k);
            if (slot.dummy != null || slot.buildId == null || onlySlot != null && onlySlot != k) {
                continue;
            }
            for (Map.Entry<String, Long> item : base.get(k).f.items.entrySet()) {
                Scenario without = JSON.convertValue(sc, Scenario.class);
                Slot s = without.fighters.get(k);
                s.excludeItems = new LinkedHashSet<>(slot.excludeItems == null ? Set.of() : slot.excludeItems);
                s.excludeItems.add(item.getValue());
                List<Arena.Input> inputs = prepare(without);   // builds (and the database) on this thread
                ArenaModel.ItemValue v = new ArenaModel.ItemValue();
                v.fighter = k;
                v.item = item.getKey();
                v.itemId = item.getValue();
                rows.add(v);
                runs.add(() -> arena(without).withoutFrames()
                        .run(inputs, without.actions == null ? List.of() : without.actions, duration(without)));
            }
        }
        List<ArenaModel.Result> results = parallel(runs);
        for (int i = 0; i < rows.size(); i++) {
            fill(rows.get(i), results.get(i));
        }
        return rows;
    }

    /** The numbers of a fight without the item, for the champion it was taken from. */
    static void fill(ArenaModel.ItemValue v, ArenaModel.Result alt) {
        ArenaModel.FighterStats me = alt.fighters.get(v.fighter);
        v.winner = alt.winner;
        v.duration = alt.duration;
        v.dealt = me.dealt;
        v.alive = me.deathTime != null ? me.deathTime : alt.duration;
        for (ArenaModel.FighterStats f : alt.fighters) {
            if (f.team == me.team) {
                v.teamHealth += Math.max(0, f.health);
            } else {
                v.enemyHealth += Math.max(0, f.health);
            }
        }
    }

    /** Runs fights on all cores; results in the order given (each fight is deterministic on its own). */
    public static <T> List<T> parallel(List<java.util.concurrent.Callable<T>> runs) {
        if (runs.isEmpty()) {
            return List.of();
        }
        int threads = Math.max(1, Math.min(runs.size(), Runtime.getRuntime().availableProcessors()));
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        try {
            List<T> out = new ArrayList<>();
            for (java.util.concurrent.Future<T> f : pool.invokeAll(runs)) {
                out.add(f.get());
            }
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw e.getCause() instanceof RuntimeException ? (RuntimeException) e.getCause() : new IllegalStateException(e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }

    static double duration(Scenario sc) {
        return Math.max(5, Math.min(MAX_DURATION, sc.duration <= 0 ? 60 : sc.duration));
    }

    /** The arena's champions for a scenario (builds resolved once; training reuses them for every fight). */
    @SuppressWarnings("unchecked")
    List<Arena.Input> prepare(Scenario sc) {
        if (sc.fighters == null || sc.fighters.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O cenário não tem campeões.");
        }
        long blue = sc.fighters.stream().filter(f -> f.team == 0).count();
        long red = sc.fighters.size() - blue;
        if (blue == 0 || red == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada lado precisa de ao menos 1 campeão.");
        }
        if (blue > MAX_TEAM || red > MAX_TEAM) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No máximo " + MAX_TEAM + " por lado.");
        }
        List<Arena.Input> inputs = new ArrayList<>();
        int[] perTeam = new int[2];
        int[] ofTeam = {(int) blue, (int) red};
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
                    in.policy = (o, m) -> com.ornnplanner.arena.ai.Policy.Decision.of(com.ornnplanner.arena.ai.ActionSpace.IDLE);
                }
                inputs.add(in);
                continue;
            }
            if (slot.buildId == null && slot.build == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha uma build para cada campeão.");
            }
            BuildRepository.Build found = slot.build != null ? slot.build : builds.findBuild(slot.buildId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Build " + slot.buildId + " não existe."));
            String guidePlan = null;
            String guideWhen = null;
            if (slot.guideId != null && guideReader != null) {
                GuideRead gr = readGuide(sc, slot, found);
                if (gr != null && gr.build != null) {
                    found = gr.build;
                    guidePlan = gr.plan;
                    guideWhen = (gr.when.isEmpty() ? "—" : String.join(" · ", gr.when)) + (gr.exit == null ? "" : " → saída " + gr.exit);
                }
            }
            boolean guided = found != slot.build && slot.guideId != null;
            BuildRepository.Build build = slot.matchSteps != null ? matchBuild(found, slot) : found;
            FighterBuilder.Combatant c = new FighterBuilder.Combatant();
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
            Map<String, Object> kit = (Map<String, Object>) kits.get(combat.championName(c));
            Set<String> forms = new LinkedHashSet<>();
            if (kit != null && kit.get("efeitos_de_forma") instanceof Map) {
                forms.addAll(((Map<String, Object>) kit.get("efeitos_de_forma")).keySet());
            }
            FighterBuilder.ArenaBuild ab = combat.arenaBuild(c, forms);
            Fighter f = ab.fighter;
            f.team = slot.team;
            Arena.Input in = new Arena.Input();
            in.f = f;
            in.triggers = ab.triggers;
            in.build = build.name;
            in.kit = kit;
            in.forms = forms.isEmpty() ? new LinkedHashMap<>() : combat.formDeltas(c, forms);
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
            in.combos = combos.forPolicy(in.f.champion, null);   // the library's active combos, best first
            in.policy = policy(slot.brain, in);
            String askedPlan = slot.plan != null && !slot.plan.isBlank() ? slot.plan : guidePlan;
            if (askedPlan != null) {
                if (plans == null || !plans.known(askedPlan)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Plano de jogo desconhecido: " + askedPlan + ".");
                }
                in.plan = plans.resolve(askedPlan, kit, f.runes.isEmpty() ? null : f.runes.get(0));
            }
            if (slot.style != null && com.ornnplanner.arena.ai.Observation.STYLES.contains(slot.style)) {
                in.style = slot.style;
            }
            if (slot.skill != null && !slot.skill.isBlank()) {
                SkillLevel lv = levels == null ? null : levels.get(slot.skill);
                if (lv == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nível desconhecido: " + slot.skill + ".");
                }
                in.skill = lv.withSeed(SkillLevels.fighterSeed(slot.skillSeed, sc.fighters.indexOf(slot)));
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
                runes.catalog().spells.stream().filter(s -> s.name.equals(spell) && s.cooldown != null)
                        .findFirst().ifPresent(s -> in.activeCooldowns.put(spell, s.cooldown.doubleValue()));
            }
            inputs.add(in);
        }
        // the automatic brain looks at the whole scenario: every fighter must be ready
        for (int k = 0; k < inputs.size(); k++) {
            if (AutoBrain.AUTO.equals(sc.fighters.get(k).brain) && sc.fighters.get(k).dummy == null) {
                Arena.Input in = inputs.get(k);
                in.autoChoice = auto.choose(sc, inputs, k);
                in.policy = policy(in.autoChoice.brain, in);
            }
        }
        return inputs;
    }

    /** A side's plan (null when the scenario has none, as the ones saved before plans). */
    private static ArenaModel.TeamPlan plan(Scenario sc, int team) {
        ArenaModel.TeamPlan p = sc.teams != null && team < sc.teams.length ? sc.teams[team] : null;
        if (p != null && p.focus != null && !ArenaModel.TeamPlan.FOCUS.contains(p.focus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Critério de foco desconhecido: " + p.focus + ".");
        }
        return p;
    }

    /** Rodada 20: a prepared fighter playing with another brain (a copy; the automatic one needs a whole preparation). */
    public Arena.Input withBrain(Arena.Input in, String brain) {
        Arena.Input c = in.copy();
        c.policy = policy(brain, c);
        return c;
    }

    /**
     * The policy of a brain: script (null), tactical, or ai:&lt;id&gt; (a saved learned policy of that champion, with
     * weights of the current observation and action layout).
     */
    com.ornnplanner.arena.ai.Policy policy(String brain, Arena.Input in) {
        if (brain == null || brain.isBlank() || "script".equals(brain)) {
            return null;
        }
        if ("tactical".equals(brain)) {
            return new TacticalPolicy(in.priority);
        }
        if (STAND.equals(brain)) {
            return new com.ornnplanner.arena.ai.StandPolicy(in.priority);
        }
        if (AutoBrain.AUTO.equals(brain)) {
            return new TacticalPolicy(in.priority);   // replaced by the automatic's choice at the end of prepare
        }
        if (brain.startsWith("ai:")) {
            long id;
            try {
                id = Long.parseLong(brain.substring(3));
            } catch (NumberFormatException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cérebro desconhecido: " + brain + ".");
            }
            PolicyRepository.Record r = policies.find(id).orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A IA " + id + " não existe mais."));
            if (!r.compatible()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A IA v" + r.version + " de " + r.champion
                        + " foi treinada para outra versão da arena; treine de novo.");
            }
            if (!r.champion.equalsIgnoreCase(in.f.champion) && !r.champion.startsWith(AutoBrain.CLASS_PREFIX)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A IA v" + r.version + " é de " + r.champion
                        + ", não de " + in.f.champion + ".");
            }
            // migrated when read, on the tactical rules it was trained over; its level decides its combos and guidelines
            in.combos = levelCombos(r.level, in.f.champion);
            NeuralPolicy n = r.policy(in.priority);
            return ArenaTraining.LEVEL_HINTS.equals(r.level) && r.guidelines != null && !r.guidelines.isEmpty()
                    ? new com.ornnplanner.arena.ai.GuidedPolicy(n, r.guidelines) : n;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cérebro desconhecido: " + brain + ".");
    }

    public ComboRepository combos() {
        return combos;
    }

    /** The combos a champion's AI of a help level may run: none alone, the found ones, or found and manual (hints). */
    public List<ArenaModel.Combo> levelCombos(String level, String champion) {
        if (ArenaTraining.LEVEL_FOUND.equals(level)) {
            return combos.forPolicy(champion, List.of("descoberto"));
        }
        if (ArenaTraining.LEVEL_HINTS.equals(level)) {
            return combos.forPolicy(champion, null);
        }
        return List.of();
    }

    /** A champion of a saved build at a minute, alone (the lab): as a scenario's slot of the blue side. */
    public Arena.Input labInput(long buildId, Double minute) {
        return labInput(buildId, minute, null);
    }

    /** The same for a build that is not saved here (the public version's builds live in the visitor's browser). */
    public Arena.Input labInput(BuildRepository.Build build, Double minute, java.util.Set<Long> without) {
        Scenario sc = new Scenario();
        Slot me = new Slot();
        me.team = 0;
        me.build = build;
        me.minute = minute;
        me.excludeItems = without;
        Slot other = new Slot();
        other.team = 1;
        other.dummy = new ArenaModel.Dummy();
        sc.fighters = List.of(me, other);
        return prepare(sc).get(0);
    }

    /** The same without some of its items (null = all of them). */
    public Arena.Input labInput(long buildId, Double minute, java.util.Set<Long> without) {
        Scenario sc = new Scenario();
        Slot me = new Slot();
        me.team = 0;
        me.buildId = buildId;
        me.minute = minute;
        me.excludeItems = without;
        Slot other = new Slot();
        other.team = 1;
        other.dummy = new ArenaModel.Dummy();
        sc.fighters = List.of(me, other);
        return prepare(sc).get(0);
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
        BuildRepository.Build worn = builds.findBuild(d.wearBuildId).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Build " + d.wearBuildId + " não existe."));
        BuildRepository.Build b = JSON.convertValue(worn, BuildRepository.Build.class);
        b.id = null;
        b.unitCode = com.ornnplanner.seed.ReferenceSeeder.RAGDOLL;
        b.championSetup = null;
        b.ragdollStats = new LinkedHashMap<>();
        b.ragdollStats.put(com.ornnplanner.engine.Stats.MAX_HEALTH, ragdoll(d.health));
        b.ragdollStats.put(com.ornnplanner.engine.Stats.ARMOR, ragdoll(d.armor));
        b.ragdollStats.put(com.ornnplanner.engine.Stats.MAGIC_RESIST, ragdoll(d.magicResist));
        b.ragdollStats.put(com.ornnplanner.engine.Stats.MOVE_SPEED, ragdoll(d.moveSpeed));
        FighterBuilder.Combatant c = new FighterBuilder.Combatant();
        c.build = b;
        c.minute = d.wearMinute;
        FighterBuilder.ArenaBuild ab = combat.arenaBuild(c, java.util.Set.of());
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
            f.total.put(com.ornnplanner.engine.Stats.ATTACK_DAMAGE, f.total.getOrDefault(com.ornnplanner.engine.Stats.ATTACK_DAMAGE, 0.0)
                    + d.attackDamage);
        }
        in.kit = ComboBench.dummyKit(d);
        ComboBench.withSpells(in, d);
        in.dummy = d;
        return in;
    }

    /** Game minute at which a test ragdoll holds its items (every item bought, the shop's 10:00 rule passed). */
    static final double DUMMY_ITEMS_MINUTE = 30;

    /**
     * A ragdoll wearing shop items (the effectiveness tests' attackers and allies): the planner's ragdoll unit at level
     * 15 with its stats as base and the items bought at once, so their stats, passives and fight effects count as for a
     * champion; then its other stats on top.
     */
    private Arena.Input itemsDummy(ArenaModel.Dummy d) {
        BuildRepository.Build b = new BuildRepository.Build();
        b.name = d.name == null ? "Boneco de pano" : d.name;
        b.unitCode = com.ornnplanner.seed.ReferenceSeeder.RAGDOLL;
        b.goldPerMin = 1e6;
        b.xpPerMin = 13100 / DUMMY_ITEMS_MINUTE;   // level 15 well before the minute
        b.matchEnd = DUMMY_ITEMS_MINUTE;
        b.steps = new ArrayList<>();
        for (Long id : d.items) {
            if (id != null) {
                b.steps.add(new BuildRepository.Step(id, true));
            }
        }
        b.ragdollStats = new LinkedHashMap<>();
        b.ragdollStats.put(com.ornnplanner.engine.Stats.MAX_HEALTH, ragdoll(d.health));
        b.ragdollStats.put(com.ornnplanner.engine.Stats.ARMOR, ragdoll(d.armor));
        b.ragdollStats.put(com.ornnplanner.engine.Stats.MAGIC_RESIST, ragdoll(d.magicResist));
        b.ragdollStats.put(com.ornnplanner.engine.Stats.MOVE_SPEED, ragdoll(d.moveSpeed));
        Map<String, Double> extra = d.stats == null ? Map.of() : d.stats;
        b.ragdollStats.put(com.ornnplanner.engine.Stats.ATTACK_DAMAGE,
                ragdoll(d.attackDamage + extra.getOrDefault(com.ornnplanner.engine.Stats.ATTACK_DAMAGE, 0.0)));
        for (String stat : com.ornnplanner.engine.Stats.UNIT_STATS) {
            if (!b.ragdollStats.containsKey(stat) && extra.containsKey(stat)) {
                b.ragdollStats.put(stat, ragdoll(extra.get(stat)));
            }
        }
        FighterBuilder.Combatant c = new FighterBuilder.Combatant();
        c.build = b;
        c.minute = DUMMY_ITEMS_MINUTE;
        FighterBuilder.ArenaBuild ab = combat.arenaBuild(c, java.util.Set.of());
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

    private static BuildRepository.RagdollStat ragdoll(double base) {
        BuildRepository.RagdollStat s = new BuildRepository.RagdollStat();
        s.base = base;
        s.growth = 0.0;
        return s;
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

    // ------------------------------------------------------------------ stored scenarios

    public List<Map<String, Object>> list() {
        return jdbc.queryForList("SELECT id, name, updated_at AS updatedAt FROM arena_scenario ORDER BY name COLLATE NOCASE");
    }

    public Scenario find(long id) {
        List<String> data = jdbc.queryForList("SELECT data FROM arena_scenario WHERE id = ?", String.class, id);
        if (data.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            Scenario sc = JSON.readValue(data.get(0), Scenario.class);
            sc.id = id;
            return sc;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cenário " + id + " inválido", e);
        }
    }

    public Scenario save(Scenario sc) {
        String name = sc.name == null || sc.name.isBlank() ? "Cenário" : sc.name.trim();
        String now = Instant.now().toString();
        String data;
        try {
            sc.name = name;
            data = JSON.writeValueAsString(sc);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
        if (sc.id == null) {
            KeyHolder kh = new GeneratedKeyHolder();
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO arena_scenario (name, data, created_at, updated_at) VALUES (?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS);
                ps.setString(1, name);
                ps.setString(2, data);
                ps.setString(3, now);
                ps.setString(4, now);
                return ps;
            }, kh);
            sc.id = kh.getKey().longValue();
        } else if (jdbc.update("UPDATE arena_scenario SET name = ?, data = ?, updated_at = ? WHERE id = ?",
                name, data, now, sc.id) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return sc;
    }

    public void delete(long id) {
        jdbc.update("DELETE FROM arena_scenario WHERE id = ?", id);
    }
}
