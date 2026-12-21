package com.ornnplanner.arena;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaSetup.Scenario;
import com.ornnplanner.arena.ArenaSetup.Slot;
import com.ornnplanner.arena.ai.Plateau;
import com.ornnplanner.arena.ai.PolicyRepository;
import com.ornnplanner.arena.fight.CombatCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Trains learned policies in the background, one job at a time (the others wait in line): a single champion
 * ({@link ArenaTraining#trainStage}) or a chain of them ({@link ArenaChain}).
 */
@Service
public class ArenaTrainingService {

    private static final Logger log = LoggerFactory.getLogger(ArenaTrainingService.class);

    public static class TrainRequest {
        public Scenario scenario;
        /** The champion whose policy is trained (index in the scenario). */
        public int fighter;
        /** win_fast | damage | survive | team */
        public String objective = "win_fast";
        public int generations = 30;
        public int population = 32;
        public int episodesPerGeneration = 8;
        public long seed = 1;
        /**
         * Stop rule: generations (all of them, the best by selection) | plateau | victory (when its side wins the
         * scenario's own fight, as the screen shows it) | clean_victory (and the champion ends alive, every enemy dead).
         */
        public String stopWhen = "generations";
        /** Starts from the champion's best AI, else its class's, instead of zero weights. */
        public boolean warmStart;
        /** victory: the champion must also end the fight alive. */
        public boolean aliveToo;
        /** Plateau: least gain in points over the window, after a minimum of generations (0 = off). */
        public double plateauPct = 2;
        public int plateauWindow = 6;
        public int minGenerations = 8;
        /** Help level: sozinha | descobertos | dicas. */
        public String level = ArenaTraining.LEVEL_ALONE;
        /** Share of the training pool that starts from a drill. */
        public double drills = ArenaTraining.DRILLS;
    }

    /** An AI of a class: trained with several champions of the class, on the same scenario's shape. */
    public static class ClassRequest {
        /** The scenario it fights: its slot {@link #fighter} takes each build of {@link #builds} in turn. */
        public Scenario scenario;
        public int fighter;
        /** Tanque, Lutador... */
        public String className;
        public List<Long> builds = new ArrayList<>();
        public String objective = "win_fast";
        public int generations = 30;
        public int population = 32;
        public int episodesPerGeneration = 8;
        public long seed = 1;
    }

    /** "Comparar níveis": the same training (seed, budget) at each level, and the numbers of each on validation. */
    public static class LevelsJob {
        public final String kind = "levels";
        public String id;
        public volatile String status = "queued";
        public String champion;
        public volatile String message;
        public volatile String current;
        public final List<Map<String, Object>> rows = new java.util.concurrent.CopyOnWriteArrayList<>();
        public long startedAt;
        public volatile Long finishedAt;
        @JsonIgnore
        volatile boolean cancel;
    }

    public static class Job {
        public final String kind = "single";
        public String id;
        /** Asked for by "Treinar automaticamente". */
        public boolean auto;
        /** The version it started from, in words (null = zero weights). */
        public volatile String startedFrom;
        /** queued | running | done | failed | cancelled */
        public volatile String status = "queued";
        public String champion;
        public String objective;
        public String scenario;
        public int generations;
        public volatile int generation;
        public final List<ArenaTraining.Point> progress = new java.util.concurrent.CopyOnWriteArrayList<>();
        /** Opponents of the training episodes (script, tactical, ai v2, self...). */
        public volatile List<String> opponents = new ArrayList<>();
        public int episodes = ArenaTraining.POOL;
        public volatile String message;
        /** Stopped by the plateau rule before its last generation. */
        public volatile boolean plateau;
        /** Stopped because its side won the scenario's own fight (the saved version is the winning one). */
        public volatile boolean victory;
        /** The slot trained (the screen puts the winning version there). */
        public int fighter;
        /** The saved version (without weights) when done. */
        public volatile PolicyRepository.Record policy;
        public long startedAt;
        public volatile Long finishedAt;
        @JsonIgnore
        volatile boolean cancel;
    }

    private final ArenaService arena;
    private final PolicyRepository policies;
    private final GuidelineRepository guidelines;
    private final AutoBrain auto;
    private final Map<String, LevelsJob> levelJobs = new ConcurrentHashMap<>();
    private final ArenaTraining training;
    private final ArenaChain chains;
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final Map<String, ArenaChain.Job> chainJobs = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "arena-training");
        t.setDaemon(true);
        return t;
    });

    public ArenaTrainingService(ArenaService arena, PolicyRepository policies, CombatCatalog catalog, GuidelineRepository guidelines,
                                AutoBrain auto) {
        this.auto = auto;
        this.arena = arena;
        this.policies = policies;
        this.guidelines = guidelines;
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) arena.kits().get("mapa");
        this.training = new ArenaTraining(catalog, map, policies);
        this.chains = new ArenaChain(training, policies);
    }

    @PreDestroy
    void stop() {
        jobs.values().forEach(j -> j.cancel = true);
        chainJobs.values().forEach(j -> j.cancel = true);
        runner.shutdownNow();
    }

    // ------------------------------------------------------------------ one champion

    public Job start(TrainRequest req) {
        Scenario sc = req.scenario;
        if (sc == null || sc.fighters == null || req.fighter < 0 || req.fighter >= sc.fighters.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha o campeão a treinar.");
        }
        req.objective = objective(req.objective);
        List<Arena.Input> inputs = arena.prepare(sc);   // checks the scenario now, not in the background
        Job job = new Job();
        job.id = String.valueOf(ids.incrementAndGet());
        job.champion = inputs.get(req.fighter).f.champion;
        job.fighter = req.fighter;
        job.objective = req.objective;
        job.scenario = sc.name;
        job.generations = generations(req.generations);
        job.startedAt = System.currentTimeMillis();
        job.message = "na fila";
        jobs.put(job.id, job);
        runner.submit(() -> {
            try {
                run(job, req, inputs);
            } catch (Throwable e) {
                log.warn("Arena training {} failed", job.id, e);
                job.status = "failed";
                job.message = "falhou: " + e.getMessage();
                job.finishedAt = System.currentTimeMillis();
            }
        });
        return job;
    }

    /** "Treinar automaticamente": the default budget, from the champion's or its class's best AI, until a clean victory. */
    public Job startAuto(Scenario sc, int fighter) {
        TrainRequest req = new TrainRequest();
        req.scenario = sc;
        req.fighter = fighter;
        Map<String, Object> b = auto.budget();
        req.objective = String.valueOf(b.get("objetivo"));
        req.generations = ((Number) b.get("geracoes")).intValue();
        req.population = ((Number) b.get("populacao")).intValue();
        req.episodesPerGeneration = ((Number) b.get("episodios")).intValue();
        req.stopWhen = "clean_victory";
        req.warmStart = true;
        Job job = start(req);
        job.auto = true;
        return job;
    }

    /** Trains an AI of a class: the training's episodes play the builds of its champions in turn. */
    public Job startClass(ClassRequest req) {
        Scenario sc = req.scenario;
        if (sc == null || sc.fighters == null || req.fighter < 0 || req.fighter >= sc.fighters.size() || req.builds.isEmpty()
                || req.className == null || req.className.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha a classe, as builds e o lugar delas no cenário.");
        }
        List<List<Arena.Input>> variants = new ArrayList<>();
        for (Long build : req.builds) {
            Scenario c = com.ornnplanner.seed.NucleoJson.mapper().convertValue(sc, Scenario.class);
            c.fighters.get(req.fighter).buildId = build;
            variants.add(arena.prepare(c));
        }
        String key = AutoBrain.CLASS_PREFIX + req.className;
        Job job = new Job();
        job.id = String.valueOf(ids.incrementAndGet());
        job.champion = key;
        job.fighter = req.fighter;
        job.objective = objective(req.objective);
        job.scenario = sc.name;
        job.generations = generations(req.generations);
        job.startedAt = System.currentTimeMillis();
        job.message = "na fila";
        jobs.put(job.id, job);
        runner.submit(() -> {
            try {
                if (job.cancel) {
                    return;
                }
                job.status = "running";
                ArenaTraining.StageSpec st = new ArenaTraining.StageSpec();
                st.variants = variants;
                st.classKey = key;
                st.actions = sc.actions == null ? List.of() : sc.actions;
                st.duration = ArenaService.duration(sc);
                st.me = req.fighter;
                st.objective = job.objective;
                st.scenario = sc.name;
                st.generations = job.generations;
                st.population = Math.max(4, Math.min(128, req.population));
                st.episodesPerGeneration = Math.max(1, Math.min(ArenaTraining.POOL, req.episodesPerGeneration));
                st.seed = req.seed;
                st.previous = policies.best(key, job.objective).orElse(null);
                finish(job, training.trainStage(st, listener(job)));
            } catch (Throwable e) {
                log.warn("Arena class training {} failed", job.id, e);
                job.status = "failed";
                job.message = "falhou: " + e.getMessage();
                job.finishedAt = System.currentTimeMillis();
            }
        });
        return job;
    }

    public Job job(String id) {
        Job j = jobs.get(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Treino " + id + " não encontrado.");
        }
        return j;
    }

    public Job cancel(String id) {
        Job j = job(id);
        j.cancel = true;
        if ("queued".equals(j.status)) {
            j.status = "cancelled";
            j.message = "cancelado";
        }
        return j;
    }

    /** Single jobs and chains, oldest first. */
    public List<Object> jobs() {
        List<Object> out = new ArrayList<>();
        out.addAll(jobs.values());
        out.addAll(chainJobs.values());
        out.sort(Comparator.comparingLong(o -> o instanceof Job ? ((Job) o).startedAt : ((ArenaChain.Job) o).startedAt));
        return out;
    }

    private void run(Job job, TrainRequest req, List<Arena.Input> base) {
        if (job.cancel) {
            return;
        }
        job.status = "running";
        Scenario sc = req.scenario;
        ArenaTraining.StageSpec st = new ArenaTraining.StageSpec();
        st.variants = variants(sc, base);
        st.actions = sc.actions == null ? List.of() : sc.actions;
        st.duration = ArenaService.duration(sc);
        st.me = req.fighter;
        st.objective = req.objective;
        st.scenario = sc.name;
        st.generations = job.generations;
        st.population = Math.max(4, Math.min(128, req.population));
        st.episodesPerGeneration = Math.max(1, Math.min(ArenaTraining.POOL, req.episodesPerGeneration));
        st.seed = req.seed;
        st.previous = policies.best(job.champion, req.objective).orElse(null);
        st.teamPlan = plan(sc, base.get(req.fighter).f.team);
        st.safeZone = sc.safeZone;
        level(st, req.level, job.champion);
        st.drills = Math.max(0, Math.min(1, req.drills));
        st.stopAtScenarioWin = victory(req.stopWhen);
        st.aliveToo = req.aliveToo;
        st.cleanWin = "clean_victory".equals(req.stopWhen);
        st.plateau = plateau(req.stopWhen, req.plateauPct, req.plateauWindow, req.minGenerations);
        PolicyRepository.Record from = req.warmStart ? auto.warmStart(job.champion) : null;
        if (from != null && ArenaChain.fits(from)) {
            st.start = from.weights.network();
            st.parentId = from.id;
            job.startedFrom = "IA v" + from.version + (from.champion.startsWith(AutoBrain.CLASS_PREFIX)
                    ? " da classe " + from.champion.substring(AutoBrain.CLASS_PREFIX.length()) : " de " + from.champion);
        } else {
            from = null;
        }
        ArenaTraining.StageResult r = training.trainStage(st, listener(job));
        if (r.kept) {
            job.policy = from.withoutWeights();
            job.victory = true;
            job.status = "done";
            job.message = "já vence o cenário: mantida a " + job.startedFrom;
            job.finishedAt = System.currentTimeMillis();
            remember(sc, req.fighter, from.id);
            return;
        }
        finish(job, r);
        if (r.policy != null) {
            remember(sc, req.fighter, r.policy.id);
        }
    }

    private ArenaTraining.Listener listener(Job job) {
        return new ArenaTraining.Listener() {
            @Override
            public void message(String text) {
                job.message = text;
            }

            @Override
            public void opponents(List<String> labels) {
                job.opponents = new ArrayList<>(labels);
            }

            @Override
            public void point(ArenaTraining.Point p) {
                job.progress.add(p);
                job.generation = p.generation;
            }

            @Override
            public boolean cancelled() {
                return job.cancel;
            }
        };
    }

    /** The version trained, in the scenario's own fight: it goes to the history, where the automatic brain finds it. */
    private void remember(Scenario sc, int fighter, long policyId) {
        Slot slot = sc.fighters.get(fighter);
        String brain = slot.brain;
        slot.brain = "ai:" + policyId;
        try {
            arena.run(sc, "treino");
        } catch (RuntimeException e) {
            log.warn("Trained version {} not written to the history: {}", policyId, e.getMessage());
        } finally {
            slot.brain = brain;
        }
    }

    private void finish(Job job, ArenaTraining.StageResult r) {
        if (r.cancelled) {
            job.status = "cancelled";
            job.message = "cancelado na geração " + job.generation;
            job.finishedAt = System.currentTimeMillis();
            return;
        }
        job.plateau = r.plateau;
        job.victory = r.victory;
        job.policy = r.policy.withoutWeights();
        job.status = "done";
        job.message = (r.victory ? "venceu o cenário na geração " + r.generations + "; "
                : r.plateau ? "platô na geração " + r.generations + "; " : "")
                + (r.policy.accepted ? "versão aceita" : "versão salva, mas não aceita (não superou o roteiro e a anterior em 55%)");
        job.finishedAt = System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ chains

    public ArenaChain.Job startChain(ArenaChain.Request req) {
        Scenario sc = req.scenario;
        if (sc == null || sc.fighters == null || sc.fighters.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O cenário não tem campeões.");
        }
        List<Arena.Input> base = arena.prepare(sc);
        List<Integer> slots = new ArrayList<>();
        Set<Integer> seen = new LinkedHashSet<>();
        for (Integer i : req.fighters == null || req.fighters.isEmpty() ? allSlots(sc) : req.fighters) {
            if (i == null || i < 0 || i >= sc.fighters.size()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campeão " + i + " não está no cenário.");
            }
            if (seen.add(i)) {
                slots.add(i);
            }
        }
        ArenaChain.Spec spec = new ArenaChain.Spec();
        spec.actions = sc.actions == null ? List.of() : sc.actions;
        spec.duration = ArenaService.duration(sc);
        spec.scenario = sc.name;
        spec.teams = sc.teams;
        spec.safeZone = sc.safeZone;
        spec.level = level(req.level);
        Map<String, List<ArenaModel.Combo>> cs = new java.util.HashMap<>();
        Map<String, List<ArenaModel.Guideline>> gs = new java.util.HashMap<>();
        Map<String, Map<String, Double>> rs = new java.util.HashMap<>();
        for (Arena.Input in : base) {
            String key = in.f.champion.toLowerCase();
            cs.put(key, arena.levelCombos(spec.level, in.f.champion));
            gs.put(key, ArenaTraining.LEVEL_HINTS.equals(spec.level) ? guidelines.find(in.f.champion).guidelines : List.of());
            rs.put(key, guidelines.rewards(in.f.champion));
        }
        spec.combos = cs;
        spec.guidelines = gs;
        spec.rewards = rs;
        spec.slots = slots;
        spec.objective = objective(req.objective);
        spec.objectives = new java.util.HashMap<>();
        if (req.objectives != null) {
            req.objectives.forEach((slot, o) -> spec.objectives.put(slot, objective(o)));
        }
        spec.generations = generations(req.generations);
        spec.population = Math.max(4, Math.min(128, req.population));
        spec.episodesPerGeneration = Math.max(1, Math.min(ArenaTraining.POOL, req.episodesPerGeneration));
        spec.seed = req.seed;
        spec.maxRounds = Math.max(1, Math.min(20, req.maxRounds));
        spec.stopAtScenarioWin = victory(req.stopWhen);
        spec.aliveToo = req.aliveToo;
        spec.cleanWin = "clean_victory".equals(req.stopWhen);
        spec.plateau = plateau(req.stopWhen, req.plateauPct, req.plateauWindow, req.minGenerations);
        ArenaChain.Job job = new ArenaChain.Job();
        job.id = "c" + ids.incrementAndGet();
        job.scenario = sc.name;
        job.maxRounds = spec.maxRounds;
        job.startedAt = System.currentTimeMillis();
        job.message = "na fila";
        chainJobs.put(job.id, job);
        runner.submit(() -> {
            try {
                spec.variants = variants(sc, base);
                chains.run(job, spec);
                for (ArenaChain.Stage s : job.stages) {
                    if (s.policy != null && ("accepted".equals(s.status) || "won".equals(s.status))) {
                        remember(sc, s.slot, s.policy.id);
                    }
                }
            } catch (Throwable e) {
                log.warn("Arena chain training {} failed", job.id, e);
                job.status = "failed";
                job.message = "falhou: " + e.getMessage();
                job.finishedAt = System.currentTimeMillis();
            }
        });
        return job;
    }

    public ArenaChain.Job chain(String id) {
        ArenaChain.Job j = chainJobs.get(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cadeia " + id + " não encontrada.");
        }
        return j;
    }

    /** Lets the stage under way finish (validated and saved), then stops the chain. */
    public ArenaChain.Job stopAfterCurrent(String id) {
        ArenaChain.Job j = chain(id);
        j.stopAfterCurrent = true;
        if ("running".equals(j.status)) {
            j.status = "stopping";
        }
        return j;
    }

    /** Stops now: the stage under way is thrown away. */
    public ArenaChain.Job cancelChain(String id) {
        ArenaChain.Job j = chain(id);
        j.cancel = true;
        if ("queued".equals(j.status)) {
            j.status = "cancelled";
            j.message = "cancelado";
            j.finishedAt = System.currentTimeMillis();
        }
        return j;
    }

    // ------------------------------------------------------------------ comparing the help levels

    public LevelsJob startLevels(TrainRequest req) {
        Scenario sc = req.scenario;
        if (sc == null || sc.fighters == null || req.fighter < 0 || req.fighter >= sc.fighters.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha o campeão a treinar.");
        }
        req.objective = objective(req.objective);
        List<Arena.Input> inputs = arena.prepare(sc);
        LevelsJob job = new LevelsJob();
        job.id = "n" + ids.incrementAndGet();
        job.champion = inputs.get(req.fighter).f.champion;
        job.startedAt = System.currentTimeMillis();
        job.message = "na fila";
        levelJobs.put(job.id, job);
        runner.submit(() -> {
            try {
                job.status = "running";
                for (String level : ArenaTraining.LEVELS) {
                    if (job.cancel) {
                        break;
                    }
                    job.current = level;
                    job.message = "treinando no nível " + level;
                    ArenaTraining.StageSpec st = new ArenaTraining.StageSpec();
                    st.variants = variants(sc, inputs);
                    st.actions = sc.actions == null ? List.of() : sc.actions;
                    st.duration = ArenaService.duration(sc);
                    st.me = req.fighter;
                    st.objective = req.objective;
                    st.scenario = sc.name;
                    st.generations = generations(req.generations);
                    st.population = Math.max(4, Math.min(128, req.population));
                    st.episodesPerGeneration = Math.max(1, Math.min(ArenaTraining.POOL, req.episodesPerGeneration));
                    st.seed = req.seed;
                    st.previous = policies.best(job.champion, req.objective).orElse(null);
                    st.teamPlan = plan(sc, inputs.get(req.fighter).f.team);
                    st.safeZone = sc.safeZone;
                    st.stopAtScenarioWin = victory(req.stopWhen);
                    st.aliveToo = req.aliveToo;
                    st.plateau = plateau(req.stopWhen, req.plateauPct, req.plateauWindow, req.minGenerations);
                    st.drills = Math.max(0, Math.min(1, req.drills));
                    level(st, level, job.champion);
                    ArenaTraining.StageResult r = training.trainStage(st, new ArenaTraining.Listener() {
                        @Override
                        public boolean cancelled() {
                            return job.cancel;
                        }
                    });
                    if (r.cancelled) {
                        break;
                    }
                    Map<String, Object> row = new java.util.LinkedHashMap<>();
                    row.put("level", level);
                    row.put("policy", r.policy.withoutWeights());
                    row.put("generations", r.generations);
                    row.putAll(r.stats);
                    job.rows.add(row);
                }
                job.status = job.cancel ? "cancelled" : "done";
                job.message = job.cancel ? "cancelado" : "comparação pronta";
            } catch (Throwable e) {
                log.warn("Arena levels {} failed", job.id, e);
                job.status = "failed";
                job.message = "falhou: " + e.getMessage();
            }
            job.finishedAt = System.currentTimeMillis();
        });
        return job;
    }

    public LevelsJob levels(String id) {
        LevelsJob j = levelJobs.get(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comparação " + id + " não encontrada.");
        }
        return j;
    }

    public LevelsJob cancelLevels(String id) {
        LevelsJob j = levels(id);
        j.cancel = true;
        return j;
    }

    public GuidelineRepository guidelines() {
        return guidelines;
    }

    /** A stage's level: its combos (from the library), guidelines (hints only) and reward weights for the champion. */
    private void level(ArenaTraining.StageSpec st, String level, String champion) {
        st.level = level(level);
        st.combos = arena.levelCombos(st.level, champion);
        st.guidelines = ArenaTraining.LEVEL_HINTS.equals(st.level) ? guidelines.find(champion).guidelines : List.of();
        st.rewards = guidelines.rewards(champion);
    }

    private static String level(String level) {
        String l = level == null ? ArenaTraining.LEVEL_ALONE : level;
        if (!ArenaTraining.LEVELS.contains(l)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nível desconhecido: " + l + ".");
        }
        return l;
    }

    // ------------------------------------------------------------------ shared

    private static List<Integer> allSlots(Scenario sc) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < sc.fighters.size(); i++) {
            out.add(i);
        }
        return out;
    }

    private static String objective(String o) {
        String out = o == null ? "win_fast" : o;
        if (!ArenaScore.OBJECTIVES.contains(out)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Objetivo desconhecido: " + out + ".");
        }
        return out;
    }

    private static int generations(int n) {
        return Math.max(1, Math.min(200, n));
    }

    static final List<String> STOP_RULES = List.of("generations", "plateau", "victory", "clean_victory");

    /** Whether the stop rule is a victory in the scenario's own fight (a clean one included). */
    private static boolean victory(String stopWhen) {
        if (stopWhen != null && !STOP_RULES.contains(stopWhen)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Critério de parada desconhecido: " + stopWhen + ".");
        }
        return "victory".equals(stopWhen) || "clean_victory".equals(stopWhen);
    }

    /** The plateau rule, only when the stop rule is the plateau (otherwise off: all the generations run). */
    private static Plateau plateau(String stopWhen, double pct, int window, int min) {
        return "plateau".equals(stopWhen) ? plateau(pct, window, min) : Plateau.off();
    }

    private static Plateau plateau(double pct, int window, int min) {
        return pct <= 0 ? Plateau.off()
                : new Plateau(Math.min(100, pct), Math.max(1, Math.min(100, window)), Math.max(1, Math.min(200, min)));
    }

    private static ArenaModel.TeamPlan plan(Scenario sc, int team) {
        return sc.teams != null && team < sc.teams.length ? sc.teams[team] : null;
    }

    /** The builds at the chosen minute, then 3 minutes before and after (when the scenario has chosen minutes). */
    private List<List<Arena.Input>> variants(Scenario sc, List<Arena.Input> base) {
        List<List<Arena.Input>> out = new ArrayList<>();
        out.add(base);
        for (int d : new int[] {-3, 3}) {
            Scenario shifted = shiftMinutes(sc, d);
            if (shifted != null) {
                try {
                    out.add(arena.prepare(shifted));
                } catch (RuntimeException e) {
                    log.debug("minute variant {} skipped: {}", d, e.getMessage());
                }
            }
        }
        return out;
    }

    /** The scenario with every build's minute moved by d (null when no build has a chosen minute). */
    private static Scenario shiftMinutes(Scenario sc, int d) {
        ObjectMapper json = com.ornnplanner.seed.NucleoJson.mapper();
        Scenario c = json.convertValue(sc, Scenario.class);
        boolean any = false;
        for (Slot s : c.fighters) {
            if (s.minute != null) {
                s.minute = Math.max(1, s.minute + d);
                any = true;
            }
        }
        return any ? c : null;
    }
}
