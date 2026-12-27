package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.draft.DraftModel;
import com.ornnplanner.arena.draft.MetaStats;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.learn.Samples;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.arena.ArenaSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * Rodada 22, part 2: a build tested against real cases, not archetype ragdolls. The lane opponents by the meta's
 * presence in the lane, the compositions drawn by presence per lane, the league's AIs ({@code auto}) for everyone, the
 * others' builds by the natural progression; four fights (a lane duel on the full map, 2 x 2, a small team fight, an
 * escape), at the key minutes, behind / standard / ahead. Each fight reads the build's purpose's victory measures
 * ({@link RealCaseModel#read}); the note is the mean weighted by presence. Fights run in parallel; each is deterministic
 * by its sample, so the report is the same across threads.
 */
@Service
public class RealCaseService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** One measured case. */
    public static class Cell {
        public RealCaseModel.Case kase;
        /** Which build fought (a guide's path, a candidate): its label. */
        public String build;
        public double score;
        public Map<String, Double> parts = new LinkedHashMap<>();
        public Map<String, Double> measures = new LinkedHashMap<>();
        public double advantage;
        public boolean survived;
        public String error;
    }

    /** A build's report on its real cases. */
    public static class Report {
        public String champion;
        public String lane;
        public String purpose;
        public String purposeName;
        public String budget;
        public long seed;
        public double note;
        /** atras | padrao | frente -> note. */
        public Map<String, Double> byPace = new LinkedHashMap<>();
        public Map<String, Double> byType = new LinkedHashMap<>();
        public Map<String, Double> byOpponent = new LinkedHashMap<>();
        /** The 20th percentile of the cells' scores (0-100): the robustness. */
        public double p20;
        public List<Cell> worst = new ArrayList<>();
        public List<Cell> cells = new ArrayList<>();
        public int fights;
        public double seconds;
        public List<String> notes = new ArrayList<>();
    }

    /** A run in the background. */
    public static class Job {
        public long id;
        public String state = "rodando";
        public int done;
        public int total;
        public Report report;
        public String error;
        public volatile boolean stop;
    }

    /** Goes up when the fights change (the cache of caso_real_luta is then stale). */
    public static final int CACHE_RULES = 3;   // 3: the entry and the brain of team fights

    private final Map<String, Object> seed;
    private final MetaStats meta;
    private org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final ChampionProfiles profiles;
    private final LeagueService league;
    private final ArenaService arena;
    private final PurposeService purposes;
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private String gamePatch;
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "casos-reais");
        t.setDaemon(true);
        return t;
    });

    public RealCaseService(@Value("${planner.seed.realcases:classpath:seed/casos_reais_7_3f.yml}") Resource file, MetaStats meta,
                           ChampionProfiles profiles, @Lazy LeagueService league, ArenaService arena, PurposeService purposes) {
        try (InputStream in = file.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.meta = meta;
        this.profiles = profiles;
        this.league = league;
        this.arena = arena;
        this.purposes = purposes;
    }

    public Map<String, Object> seed() {
        return seed;
    }

    /**
     * Rodada 34: the game plan a build's fights play (a guide exit's), by the build object (a weak map: a build forgotten
     * by its caller goes away). A build without one fights as before, with the same cache key.
     */
    private final Map<BuildData.Build, String> plans = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public BuildData.Build withPlan(BuildData.Build b, String plan) {
        if (plan != null && !plan.isBlank()) {
            plans.put(b, plan);
        }
        return b;
    }

    /** Rodada 22, part 7: the fights' cache (absent in hand-built services). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setJdbc(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The game patch of the catalogs (the cache key): a patch update makes the cached fights stale. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setChampions(com.ornnplanner.seed.ChampionCatalog champions) {
        this.gamePatch = champions.patch();
    }

    /** Forgets the cached fights (after a change in the Arena, the sheets or the AIs). */
    public int clearCache() {
        return jdbc == null ? 0 : jdbc.update("DELETE FROM caso_real_luta");
    }

    private String patch() {
        return gamePatch != null ? gamePatch : String.valueOf(seed.getOrDefault("patch", "7.3f"));
    }

    public PurposeService purposes() {
        return purposes;
    }

    // ------------------------------------------------------------------ the cases

    /** Lane -> champion -> presence: the meta's, or (a lane without meta) every champion with the lane at 1. */
    public Map<String, Map<String, Double>> presence() {
        Map<String, Map<String, Double>> out = new LinkedHashMap<>();
        RealCaseModel.LANES.forEach(l -> out.put(l, new java.util.TreeMap<>()));
        Map<String, Map<String, DraftModel.Meta>> m = meta.of(null);
        m.forEach((champ, lanes) -> lanes.forEach((lane, s) -> {
            if (out.containsKey(lane) && s.presence > 0 && profiles.of(champ) != null) {
                out.get(lane).put(champ, s.presence);
            }
        }));
        for (String lane : RealCaseModel.LANES) {
            if (out.get(lane).isEmpty()) {
                for (ChampionProfiles.Profile p : profiles.all()) {
                    if (p.lanes.contains(lane)) {
                        out.get(lane).put(p.name, 1.0);
                    }
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public RealCaseModel.Budget budget(String name) {
        Map<String, Object> all = (Map<String, Object>) seed.getOrDefault("orcamentos", Map.of());
        return budgetOf((Map<String, Object>) all.getOrDefault(name == null ? "rapido" : name, all.get("rapido")));
    }

    /** A budget written in a seed (`orcamentos` here, `campanha.casos` of the guides). */
    @SuppressWarnings("unchecked")
    static RealCaseModel.Budget budgetOf(Map<String, Object> b) {
        RealCaseModel.Budget out = new RealCaseModel.Budget();
        if (b == null) {
            return out;
        }
        out.opponents = (int) PurposeModel.num(b.get("adversarios"), out.opponents);
        out.compositions = (int) PurposeModel.num(b.get("composicoes"), out.compositions);
        out.seeds = (int) PurposeModel.num(b.get("sementes"), out.seeds);
        if (b.get("minutos") instanceof List) {
            out.minutes = new ArrayList<>();
            for (Object o : (List<Object>) b.get("minutos")) {
                out.minutes.add(PurposeModel.num(o, 10));
            }
        }
        if (b.get("tipos") instanceof List) {
            out.types = new ArrayList<>();
            ((List<Object>) b.get("tipos")).forEach(o -> out.types.add(String.valueOf(o)));
        }
        if (b.get("ritmos") instanceof List) {
            out.paces = new ArrayList<>();
            ((List<Object>) b.get("ritmos")).forEach(o -> out.paces.add(String.valueOf(o)));
        }
        return out;
    }

    /** The champion's lane: its first one in the seed. */
    public String laneOf(String champion) {
        ChampionProfiles.Profile p = profiles.of(champion);
        return p == null || p.lanes.isEmpty() ? "Meio" : p.lanes.get(0);
    }

    /**
     * The lane opponents a build score duels (part 2: the campaign's duels against everyone with presence in the lane):
     * champion -> presence share, the most present first, up to {@code max} (0 = all).
     */
    public Map<String, Double> laneOpponents(String champion, String lane, int max) {
        RealCaseModel.Budget b = new RealCaseModel.Budget();
        b.opponents = max;
        b.compositions = 1;
        b.minutes = List.of(10.0);
        b.types = List.of("rota");
        b.paces = List.of("padrao");
        Map<String, Double> out = new LinkedHashMap<>();
        for (RealCaseModel.Case k : RealCaseModel.cases(champion, lane == null ? laneOf(champion) : lane, presence(), b, 1)) {
            out.put(k.opponent, k.opponentWeight);
        }
        return out;
    }

    /** A lane opponent's slot: its base build holding the items its natural progression draws at the minute. */
    public ArenaSetup.Slot opponentSlot(String opponent, String champion, double minute, long sample, String brain) {
        LeagueModel.Bout b = new LeagueModel.Bout();
        b.player = champion;
        b.opponent = opponent;
        b.minute = minute;
        b.sample = sample;
        return league.slot(opponent, 1, b, List.of(champion), sample * 31 + 2, brain);
    }

    // ------------------------------------------------------------------ running

    public Job start(BuildData.Build build, String purpose, String lane, String budget, long seed) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        jobs.put(j.id, j);
        runner.submit(() -> {
            try {
                j.report = measure(build, purpose, lane, budget, seed, (d, t) -> {
                    j.done = d;
                    j.total = t;
                }, () -> j.stop);
                j.state = j.stop ? "parado" : "pronto";
            } catch (RuntimeException e) {
                j.state = "erro";
                j.error = e.getMessage();
            }
        });
        return j;
    }

    public Job job(long id) {
        return jobs.get(id);
    }

    public void stop(long id) {
        Job j = jobs.get(id);
        if (j != null) {
            j.stop = true;
        }
    }

    /** Hears a run's progress. */
    public interface Progress {
        void done(int fights, int total);
    }

    /** The build on its real cases (see the class). {@code purpose} null = the champion's purpose the build serves best. */
    public Report measure(BuildData.Build build, String purpose, String lane, String budgetName, long seed, Progress progress,
                          BooleanSupplier stop) {
        Report r = measure(build, purpose, lane, budget(budgetName), seed, progress, stop);
        r.budget = budgetName == null ? "rapido" : budgetName;
        return r;
    }

    /** The same with a budget given (the tests', the guide's matrix). */
    public Report measure(BuildData.Build build, String purpose, String lane, RealCaseModel.Budget budget, long seed,
                          Progress progress, BooleanSupplier stop) {
        return measure(k -> build, build, purpose, lane, budget, seed, null, null, progress, stop);
    }

    /**
     * Rodada 22, parts 4 and 7: the real cases with a build per case ({@code builds}: a guide's path chosen by the case,
     * or a candidate), on the presence given ({@code presence} null = the meta's; a draft narrows it). {@code reference}
     * names the champion and the purpose.
     */
    public Report measure(java.util.function.Function<RealCaseModel.Case, BuildData.Build> builds, BuildData.Build reference,
                          String purpose, String lane, RealCaseModel.Budget budget, long seed, Map<String, Map<String, Double>> presence,
                          java.util.Set<Long> exclude, Progress progress, BooleanSupplier stop) {
        BuildData.Build build = reference;
        long t0 = System.nanoTime();
        String champion = purposes.championOf(build.unitCode);
        if (champion == null) {
            throw new IllegalArgumentException("A build não é de um campeão conhecido.");
        }
        Report rep = new Report();
        rep.champion = champion;
        rep.lane = lane == null ? laneOf(champion) : lane;
        rep.seed = seed;
        PurposeModel.Coherence coh = purpose == null ? purposes.coherence(build, null, java.util.Set.of(), false) : null;
        rep.purpose = purpose != null ? purpose : coh == null ? null : coh.purpose;
        List<PurposeModel.Fit> fits = purposes.purposesOf(champion);
        Map<String, Double> victory = new LinkedHashMap<>();
        for (PurposeModel.Fit f : fits) {
            if (f.key.equals(rep.purpose)) {
                victory = f.victory;
                rep.purposeName = f.name;
            }
        }
        if (victory.isEmpty()) {
            victory = Map.of("vivo", 0.5, "duelo", 0.5);
            rep.notes.add("Sem propósito conhecido: a nota usa só vivo e duelo.");
        }
        List<RealCaseModel.Case> cases = RealCaseModel.cases(champion, rep.lane, presence == null ? presence() : presence, budget, seed);
        int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "caso-real");
            t.setDaemon(true);
            return t;
        });
        Cell[] out = new Cell[cases.size()];
        AtomicInteger done = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        final Map<String, Double> vict = victory;
        for (int i = 0; i < cases.size(); i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                if (stop != null && stop.getAsBoolean()) {
                    return;
                }
                BuildData.Build b = builds.apply(cases.get(idx));
                out[idx] = cached(b, champion, rep.lane, cases.get(idx), vict, exclude);
                out[idx].build = b.name;
                int d = done.incrementAndGet();
                if (progress != null) {
                    progress.done(d, cases.size());
                }
            }));
        }
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (Exception e) {
                rep.notes.add("Uma luta falhou: " + e.getMessage());
            }
        }
        pool.shutdown();
        for (Cell c : out) {
            if (c != null) {
                rep.cells.add(c);
            }
        }
        summarize(rep);
        rep.fights = rep.cells.size();
        rep.seconds = (System.nanoTime() - t0) / 1e9;
        return rep;
    }

    /** The notes of a report from its cells (also after a merge). */
    static void summarize(Report rep) {
        Map<String, List<double[]>> pace = new LinkedHashMap<>();
        Map<String, List<double[]>> type = new LinkedHashMap<>();
        Map<String, List<double[]>> opp = new LinkedHashMap<>();
        List<Double> scores = new ArrayList<>();
        for (Cell c : rep.cells) {
            if (c.error != null) {
                continue;
            }
            double[] sw = {c.score, c.kase.weight};
            pace.computeIfAbsent(c.kase.pace, k -> new ArrayList<>()).add(sw);
            type.computeIfAbsent(c.kase.type, k -> new ArrayList<>()).add(sw);
            opp.computeIfAbsent(c.kase.opponent, k -> new ArrayList<>()).add(sw);
            scores.add(100 * c.score);
        }
        pace.forEach((k, v) -> rep.byPace.put(k, RealCaseModel.weighted(v)));
        type.forEach((k, v) -> rep.byType.put(k, RealCaseModel.weighted(v)));
        opp.forEach((k, v) -> rep.byOpponent.put(k, RealCaseModel.weighted(v)));
        rep.note = rep.byPace.containsKey("padrao") ? rep.byPace.get("padrao")
                : RealCaseModel.weighted(new ArrayList<>(pace.values().stream().flatMap(List::stream).collect(java.util.stream.Collectors.toList())));
        scores.sort(Comparator.naturalOrder());
        rep.p20 = scores.isEmpty() ? 0 : scores.get((int) Math.floor(0.2 * (scores.size() - 1)));
        List<Cell> sorted = new ArrayList<>(rep.cells);
        sorted.removeIf(c -> c.error != null);
        sorted.sort(Comparator.comparingDouble((Cell c) -> c.score).thenComparing(c -> c.kase.key()));
        rep.worst = new ArrayList<>(sorted.subList(0, Math.min(5, sorted.size())));
    }

    /** A case's fight from the cache, or fought and kept. */
    Cell cached(BuildData.Build build, String champion, String lane, RealCaseModel.Case k, Map<String, Double> victory,
                java.util.Set<Long> exclude) {
        String key = null;
        if (jdbc != null) {
            try {
                Map<String, Object> fp = new LinkedHashMap<>();
                List<Object> steps = new ArrayList<>();
                build.steps.forEach(st -> steps.add(List.of(String.valueOf(st.itemId), st.sell(), st.includeConditional)));
                fp.put("v", CACHE_RULES);
                fp.put("c", champion);
                fp.put("l", lane);
                fp.put("k", k.key());
                fp.put("s", k.sample);
                fp.put("steps", steps);
                fp.put("r", build.runePage);
                fp.put("sp", build.spells);
                fp.put("g", build.goldPerMin);
                fp.put("x", build.xpPerMin);
                fp.put("o", build.objectives);
                fp.put("w", new java.util.TreeMap<>(victory));
                fp.put("e", exclude == null ? List.of() : new java.util.TreeSet<>(exclude));
                fp.put("esc", seed.get("escalas"));
                fp.put("d", seed.get("duracao"));
                String plan = plans.get(build);
                if (plan != null) {
                    fp.put("pl", plan);   // only then: the keys of builds without a plan stay the same
                }
                key = sha(JSON.writeValueAsString(fp));
                List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM caso_real_luta WHERE patch = ? AND chave = ?", patch(), key);
                if (!rows.isEmpty()) {
                    Map<String, Object> row = rows.get(0);
                    Cell c = new Cell();
                    c.kase = k;
                    c.score = ((Number) row.get("score")).doubleValue();
                    c.parts = JSON.readValue(String.valueOf(row.get("parts")), new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Double>>() { });
                    c.measures = JSON.readValue(String.valueOf(row.get("measures")), new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Double>>() { });
                    c.advantage = row.get("advantage") == null ? 0 : ((Number) row.get("advantage")).doubleValue();
                    c.survived = row.get("survived") != null && ((Number) row.get("survived")).intValue() == 1;
                    return c;
                }
            } catch (Exception e) {
                key = null;
            }
        }
        Cell c = fight(build, champion, lane, k, victory, exclude);
        if (key != null && c.error == null) {
            try {
                jdbc.update("INSERT OR REPLACE INTO caso_real_luta (patch, chave, score, parts, measures, advantage, survived, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)", patch(), key, c.score, JSON.writeValueAsString(c.parts),
                        JSON.writeValueAsString(c.measures), c.advantage, c.survived ? 1 : 0, java.time.Instant.now().toString());
            } catch (Exception e) {
                // the cache is only a shortcut
            }
        }
        return c;
    }

    static String sha(String s) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One case fought: the scenario of the league's bout with the build in the player's slot. */
    @SuppressWarnings("unchecked")
    Cell fight(BuildData.Build build, String champion, String lane, RealCaseModel.Case k, Map<String, Double> victory,
               java.util.Set<Long> exclude) {
        Cell c = new Cell();
        c.kase = k;
        try {
            String brain = String.valueOf(seed.getOrDefault("cerebro", "auto"));
            Map<String, Object> durations = (Map<String, Object>) seed.getOrDefault("duracao", Map.of());
            LeagueModel.Bout b = new LeagueModel.Bout();
            b.player = champion;
            b.opponent = k.opponent;
            b.minute = k.minute;
            b.sample = k.sample;
            b.seed = k.seed;
            b.duration = PurposeModel.num(durations.get(k.type), 30);
            String rift = RealCaseModel.riftLane(lane);
            switch (k.type) {
                case "rota":
                    b.type = rift == null ? "aberto" : "rota";
                    b.lane = rift;
                    break;
                case "dupla":
                    b.type = "dupla";
                    b.myAlly = k.allies.isEmpty() ? null : k.allies.get(0);
                    b.theirAlly = k.enemies.isEmpty() ? null : k.enemies.get(0);
                    break;
                case "fuga":
                    b.type = "fuga";
                    b.playerFlees = true;
                    break;
                default:
                    b.type = "aberto";
            }
            ArenaSetup.Scenario sc = league.scenario(b, brain);
            ArenaSetup.Slot me = sc.fighters.get(0);
            me.build = paced(build, k.pace);
            me.holdItems = null;
            me.excludeItems = exclude == null || exclude.isEmpty() ? null : new java.util.LinkedHashSet<>(exclude);
            me.minute = k.minute;
            me.brain = brain;
            String plan = plans.get(build);
            if (plan != null) {
                me.plan = plan;   // Rodada 34: an exit's plan
            }
            if ("equipe".equals(k.type)) {
                Map<String, Object> team = (Map<String, Object>) seed.getOrDefault("equipe", Map.of());
                int side = (int) PurposeModel.num(team.get("por_lado"), 3);
                double dist = PurposeModel.num(team.get("distancia"), 700);
                double cx = me.x == null ? 4650 : me.x;
                List<ArenaSetup.Slot> extra = new ArrayList<>();
                for (int i = 0; i < side - 1 && i < k.allies.size(); i++) {
                    ArenaSetup.Slot a = league.slot(k.allies.get(i), 0, b, k.enemies, k.sample * 13 + i, brain);
                    a.x = cx - 80 - 60.0 * i;
                    a.y = (i % 2 == 0 ? 1 : -1) * (150.0 + 60 * i);
                    extra.add(a);
                }
                for (int i = 0; i < side - 1 && i < k.enemies.size(); i++) {
                    ArenaSetup.Slot e = league.slot(k.enemies.get(i), 1, b, k.allies, k.sample * 17 + i, brain);
                    e.x = cx + dist + 80 + 60.0 * i;
                    e.y = (i % 2 == 0 ? 1 : -1) * (150.0 + 60 * i);
                    extra.add(e);
                }
                sc.fighters.addAll(extra);
            }
            List<Samples.Fight> rows = java.util.Collections.synchronizedList(new ArrayList<>());
            arena.runMeasured(sc, rows::add);
            Samples.Fight mine = rows.stream().filter(r -> r.team == 0 && champion.equals(r.champion)).findFirst().orElse(null);
            if (mine == null) {
                c.error = "a luta não devolveu a build";
                return c;
            }
            RealCaseModel.Reading r = RealCaseModel.read(victory, mine.measures, mine.advantage, k.type, k.minute,
                    (Map<String, Object>) seed.getOrDefault("escalas", Map.of()));
            c.score = r.score;
            c.parts = r.parts;
            c.advantage = mine.advantage;
            c.survived = mine.survived;
            for (String key : List.of("dano_causado", "dano_recebido", "tempo_vivo", "duracao", "controle", "segura", "curas",
                    "escudos", "iniciou", "estruturas", "ultimate")) {
                if (mine.measures.containsKey(key)) {
                    c.measures.put(key, mine.measures.get(key));
                }
            }
        } catch (RuntimeException e) {
            c.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        return c;
    }

    /** The build at a pace: its gold and XP per minute x the seed's factors. */
    @SuppressWarnings("unchecked")
    BuildData.Build paced(BuildData.Build build, String pace) {
        BuildData.Build b = JSON.convertValue(build, BuildData.Build.class);
        b.id = null;
        Map<String, Object> p = (Map<String, Object>) ((Map<String, Object>) seed.getOrDefault("ritmos", Map.of())).get(pace);
        if (p != null) {
            b.goldPerMin = b.goldPerMin * PurposeModel.num(p.get("ouro"), 1);
            b.xpPerMin = b.xpPerMin * PurposeModel.num(p.get("xp"), 1);
        }
        return b;
    }
}
