package com.ornnplanner.arena.discovery;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.calc.BuildScore;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.repo.DiscoveryRepository.DiscoveryRow;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.arena.ArenaSetup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The campaigns (Rodada 9, parts 6 and 8): the build discovery for a list of champions (or all of them), in the
 * background, one champion at a time, in a queue kept in {@code build_discovery} by patch, champion and configuration.
 * Each champion goes through its steps: the saved builds first (measured and kept), then the discovery, then the
 * matchups (x1 against the representatives of each class and the usual lane opponents). Pause, resume, cancel and the
 * priority work on the queue; a server stopped mid-way resumes the row it was on (its step again).
 */
@Service
public class CampaignService {

    private static final Logger log = LoggerFactory.getLogger(CampaignService.class);
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    public static final List<String> STEPS = List.of("salvas", "descoberta", "matchups", "ameacas", "estilos", "fim");

    /** What a campaign asks. */
    public static class Request {
        public String name;
        /** Champions by unit code; empty with {@link #all} = every champion of the catalog. */
        public List<String> units = new ArrayList<>();
        public boolean all;
        /** The discovery's settings (the build is each champion's, so buildId is ignored). */
        public DiscoveryModel.Request discovery = new DiscoveryModel.Request();
        public boolean skipLowConfidence = true;
        public boolean saved = true;
        public boolean matchups = true;
        public int priority;
    }

    /** A champion's result in the table. */
    public static class ChampionResult {
        public List<Map<String, Object>> saved = new ArrayList<>();
        public DiscoveryModel.Result discovery;
        public List<Map<String, Object>> matchups = new ArrayList<>();
        /**
         * Rodada 14: the best kit against each threat scenario (efetividade_<patch>.yml, group "ameaca"): the guide's
         * team fight branches.
         */
        public List<Threat> threats = new ArrayList<>();
        /** Rodada 14: the lane styles against each lane rival (1v1 matches to 10 min): the guide's lane phase. */
        public List<LaneStyles> styles = new ArrayList<>();
        public boolean syntheticBase;
    }

    /** The standard kit's lane against one rival, in each lane style: the lead at 10 min (gold + XP in gold). */
    public static class LaneStyles {
        public String rival;
        public String build;
        public List<String> subclasses = new ArrayList<>();
        public Map<String, Double> leads = new LinkedHashMap<>();
        public String best;
    }

    /** One threat scenario: the standard's score there and the kit that did best (null = the standard itself). */
    public static class Threat {
        public String scenario;
        public String name;
        public List<String> subclasses = new ArrayList<>();
        public Integer count;
        public double standardScore;
        public DiscoveryModel.KitView best;
        public Double bestScore;
    }

    public static class Estimate {
        public int champions;
        public int lowConfidence;
        public int alreadyDone;
        public double seconds;
        public double secondsPerChampion;
    }

    /** The queue's state for the screen. */
    public static class State {
        public boolean running;
        public Long current;
        public String stage;
        public int done;
        public int total;
        public List<DiscoveryRow> rows = new ArrayList<>();
    }

    private final DiscoveryRepository repo;
    private final DiscoveryService discovery;
    private final BuildRepository builds;
    private final ChampionCatalog champions;
    private final ChampionProfiles profiles;
    private final BuildScore scorer;
    private final ArenaService arena;
    private final com.ornnplanner.arena.EffectTestService effect;
    private final com.ornnplanner.arena.MatchService match;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ornnplanner.publico.PublicMode publicMode;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "campaigns");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean running;
    private volatile Long current;
    private volatile DiscoveryModel.Job job;
    /** pausar | cancelar: what to do with the row on the way when its discovery stops. */
    private volatile String interrupt;

    public CampaignService(DiscoveryRepository repo, DiscoveryService discovery, BuildRepository builds, ChampionCatalog champions,
                           ChampionProfiles profiles, BuildScore scorer, ArenaService arena,
                           com.ornnplanner.arena.EffectTestService effect,
                           @org.springframework.context.annotation.Lazy com.ornnplanner.arena.MatchService match) {
        this.effect = effect;
        this.match = match;
        this.repo = repo;
        this.discovery = discovery;
        this.builds = builds;
        this.champions = champions;
        this.profiles = profiles;
        this.scorer = scorer;
        this.arena = arena;
    }

    /** After the schema is up: a row left "rodando" by a stopped server goes back to the queue. */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void resume() {
        if (publicMode != null && publicMode.on()) {
            return;   // the public version reads the campaigns' results, never runs or changes them
        }
        int n = repo.resetRunning();
        if (n > 0) {
            log.info("Campanhas: {} campeão(ões) interrompido(s) voltaram para a fila (Retomar continua).", n);
        }
    }

    public String patch() {
        return champions.patch();
    }

    // ------------------------------------------------------------------ the queue

    private List<String> units(Request r) {
        List<String> out = new ArrayList<>();
        if (r.all || r.units.isEmpty()) {
            champions.summaries().forEach(c -> out.add(String.valueOf(c.get("code"))));
        } else {
            out.addAll(r.units);
        }
        return out;
    }

    String nameOf(String unit) {
        return champions.find(unit).map(c -> String.valueOf(c.get("nome"))).orElse(unit);
    }

    boolean lowConfidence(String unit) {
        String q = discovery.quality(nameOf(unit));
        return !"A".equals(q) && !"B".equals(q);
    }

    static String configKey(String unit, Request r) {
        DiscoveryModel.Request d = DiscoveryService.copy(r.discovery, DiscoveryModel.Request.class);
        d.buildId = null;
        d.build = null;
        return unit + "|" + hash(write(d) + r.saved + r.matchups);
    }

    public Estimate estimate(Request r) {
        Estimate e = new Estimate();
        DiscoveryModel.Request d = DiscoveryService.copy(r.discovery, DiscoveryModel.Request.class);
        double perDiscovery = discovery.estimate(d).seconds;
        int savedTotal = 0;
        for (String unit : units(r)) {
            boolean low = lowConfidence(unit);
            e.lowConfidence += low ? 1 : 0;
            if (low && r.skipLowConfidence) {
                continue;
            }
            DiscoveryRow done = repo.discoveries(null).stream().filter(x -> x.configKey.equals(configKey(unit, r)) && "feito".equals(x.status)
                    && patch().equals(x.patch)).findFirst().orElse(null);
            if (done != null) {
                e.alreadyDone++;
                continue;
            }
            e.champions++;
            savedTotal += r.saved ? (int) builds.findBuildSummaries().stream().filter(b -> unit.equals(b.unitCode)).count() : 0;
        }
        e.secondsPerChampion = perDiscovery + (r.matchups ? 6 * 3 : 0);
        e.seconds = e.champions * e.secondsPerChampion + savedTotal * discovery.secondsPerFull;
        return e;
    }

    /** Puts the champions of a campaign in the queue (the ones already done for this patch and configuration stay done). */
    public List<DiscoveryRow> enqueue(Request r) {
        String campaign = r.name == null || r.name.isBlank() ? "Campanha " + java.time.LocalDate.now() : r.name.trim();
        List<DiscoveryRow> out = new ArrayList<>();
        List<DiscoveryRow> existing = repo.discoveries(null);
        for (String unit : units(r)) {
            String key = configKey(unit, r);
            DiscoveryRow same = existing.stream().filter(x -> x.configKey.equals(key) && patch().equals(x.patch)).findFirst().orElse(null);
            if (same != null && !"cancelado".equals(same.status) && !"erro".equals(same.status)) {
                out.add(same);
                continue;
            }
            DiscoveryRow row = new DiscoveryRow();
            row.patch = patch();
            row.unitCode = unit;
            row.champion = nameOf(unit);
            row.configKey = key;
            row.config = write(r);
            row.campaign = campaign;
            row.priority = r.priority;
            row.step = STEPS.get(0);
            row.status = lowConfidence(unit) && r.skipLowConfidence ? "pulado" : "pendente";
            row.error = "pulado".equals(row.status) ? "baixa confiança: ficha C, D ou sem ficha" : null;
            out.add(repo.insertDiscovery(row));
        }
        start();
        return out;
    }

    /** Rodada 21: whether the builds campaign is working now (the AI training campaign shares the cores with it). */
    public boolean running() {
        return running;
    }

    public State state() {
        State s = new State();
        s.running = running;
        s.current = current;
        DiscoveryModel.Job j = job;
        if (j != null) {
            s.stage = j.stage;
            s.done = j.done;
            s.total = j.total;
        }
        for (DiscoveryRow r : repo.discoveries(null)) {
            r.result = null;   // the list stays light; the result comes by its id
            r.config = null;
            s.rows.add(r);
        }
        return s;
    }

    public DiscoveryRow row(long id) {
        DiscoveryRow r = repo.discovery(id);
        if (r == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return r;
    }

    /** Starts (or resumes) the worker on the pending rows. */
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        interrupt = null;
        worker.submit(this::loop);
    }

    /** Pauses: the champion on the way stops at its next check and goes back to the queue as "pausado". */
    public void pause() {
        interrupt = "pausar";
        DiscoveryModel.Job j = job;
        if (j != null) {
            j.stop = true;
        }
    }

    public void resumeRow(long id) {
        DiscoveryRow r = row(id);
        if ("pausado".equals(r.status) || "erro".equals(r.status) || "cancelado".equals(r.status) || "pulado".equals(r.status)) {
            r.status = "pendente";
            r.error = null;
            repo.updateDiscovery(r);
        }
        start();
    }

    public void cancel(long id) {
        DiscoveryRow r = row(id);
        if (current != null && current == id) {
            interrupt = "cancelar";
            DiscoveryModel.Job j = job;
            if (j != null) {
                j.stop = true;
            }
            return;
        }
        if (!"feito".equals(r.status)) {
            r.status = "cancelado";
            repo.updateDiscovery(r);
        }
    }

    public void priority(long id, int priority) {
        DiscoveryRow r = row(id);
        r.priority = priority;
        repo.updateDiscovery(r);
    }

    public void delete(long id) {
        if (current != null && current == id) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Pare o campeão antes de apagar.");
        }
        repo.deleteDiscovery(id);
    }

    private void loop() {
        try {
            while (interrupt == null) {
                DiscoveryRow next = repo.discoveries(null).stream().filter(x -> "pendente".equals(x.status)).findFirst().orElse(null);
                if (next == null) {
                    break;
                }
                runRow(next);
            }
        } finally {
            running = false;
            current = null;
            job = null;
            if ("pausar".equals(interrupt)) {
                interrupt = null;
            }
        }
    }

    /** One champion through its steps; the result is written after each step, so a pause loses at most the step on the way. */
    void runRow(DiscoveryRow row) {
        current = row.id;
        row.status = "rodando";
        repo.updateDiscovery(row);
        long t0 = System.nanoTime();
        Request r = read(row.config, Request.class);
        ChampionResult res = row.result == null ? new ChampionResult() : read(row.result, ChampionResult.class);
        try {
            BuildRepository.Build base = base(row.unitCode, res);
            int step = Math.max(0, STEPS.indexOf(row.step));
            for (; step < STEPS.size() - 1 && interrupt == null; step++) {
                row.step = STEPS.get(step);
                repo.updateDiscovery(row);
                job = new DiscoveryModel.Job();
                job.stage = row.step;
                if ("salvas".equals(row.step) && r.saved) {
                    res.saved = saved(row.unitCode);
                } else if ("descoberta".equals(row.step)) {
                    DiscoveryModel.Request d = DiscoveryService.copy(r.discovery, DiscoveryModel.Request.class);
                    d.buildId = null;
                    d.build = base;
                    res.discovery = discovery.run(d, job);
                    if (job.stop) {
                        break;
                    }
                } else if ("matchups".equals(row.step) && r.matchups && res.discovery != null && res.discovery.standard != null) {
                    res.matchups = matchups(base, res.discovery.standard);
                } else if ("ameacas".equals(row.step) && res.discovery != null && res.discovery.standard != null) {
                    res.threats = threats(base, res.discovery);
                } else if ("estilos".equals(row.step) && r.matchups && res.discovery != null && res.discovery.standard != null) {
                    res.styles = laneStyles(base, res.discovery.standard);
                }
                row.result = write(res);
                row.seconds += (System.nanoTime() - t0) / 1e9;
                t0 = System.nanoTime();
                repo.updateDiscovery(row);
            }
            if (interrupt == null) {
                row.step = "fim";
                row.status = "feito";
            } else {
                row.status = "cancelar".equals(interrupt) ? "cancelado" : "pausado";
                if ("cancelar".equals(interrupt)) {
                    interrupt = null;
                }
            }
        } catch (RuntimeException e) {
            log.warn("Campanha: {} falhou", row.champion, e);
            row.status = "erro";
            row.error = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        row.result = write(res);
        row.seconds += (System.nanoTime() - t0) / 1e9;
        repo.updateDiscovery(row);
        current = null;
    }

    /** The champion's base: its first saved build (runes, spells, gold), else a synthetic one with the champion alone. */
    BuildRepository.Build base(String unit, ChampionResult res) {
        for (BuildRepository.Build b : builds.findBuildSummaries()) {
            if (unit.equals(b.unitCode)) {
                return builds.findBuild(b.id).orElseThrow();
            }
        }
        res.syntheticBase = true;
        BuildRepository.Build b = new BuildRepository.Build();
        b.name = nameOf(unit);
        b.unitCode = unit;
        b.goldPerMin = 700;
        b.xpPerMin = 700;
        b.runePage = new BuildRepository.RunePage();
        return b;
    }

    /** Step 1: every saved build of the champion through the robust score. */
    List<Map<String, Object>> saved(String unit) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (BuildRepository.Build s : builds.findBuildSummaries()) {
            if (!unit.equals(s.unitCode) || interrupt != null) {
                continue;
            }
            BuildRepository.Build b = builds.findBuild(s.id).orElse(null);
            if (b == null || b.steps.isEmpty()) {
                continue;
            }
            BuildScore.Robust rob = scorer.robust(b, null);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("buildId", b.id);
            m.put("name", b.name);
            m.put("score", rob.total);
            m.put("mean", rob.mean);
            m.put("p20", rob.p20);
            out.add(m);
        }
        return out;
    }

    /**
     * Step 3: the standard build in x1 against the representatives of each class and the usual lane opponents (the
     * champions sharing a lane with saved builds), with the automatic brain, at 10, 15 and 20 minutes: the share of
     * health left, mine minus theirs.
     */
    List<Map<String, Object>> matchups(BuildRepository.Build base, DiscoveryModel.KitView standard) {
        BuildRepository.Build mine = DiscoveryService.copy(base, BuildRepository.Build.class);
        mine.id = null;
        mine.steps = new ArrayList<>();
        for (long id : standard.order) {
            mine.steps.add(new BuildRepository.Step(id, true));
        }
        if (standard.runePage != null) {
            mine.runePage = standard.runePage;
        }
        String me = scorer.championOf(mine);
        List<BuildRepository.Build> rivals = new ArrayList<>(scorer.representatives(me));
        ChampionProfiles.Profile p = profiles.of(me);
        if (p != null) {
            for (BuildRepository.Build s : builds.findBuildSummaries()) {
                String other = scorer.championOf(s);
                ChampionProfiles.Profile q = profiles.of(other);
                boolean lane = q != null && q.lanes.stream().anyMatch(p.lanes::contains);
                if (lane && !other.equals(me) && rivals.stream().noneMatch(x -> scorer.championOf(x).equals(other)) && rivals.size() < 10) {
                    builds.findBuild(s.id).ifPresent(rivals::add);
                }
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (BuildRepository.Build rival : rivals) {
            if (interrupt != null) {
                break;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("rival", scorer.championOf(rival));
            m.put("build", rival.name);
            Map<String, Double> byMinute = new LinkedHashMap<>();
            Map<String, Object> choices = new LinkedHashMap<>();
            for (double minute : new double[] {10, 15, 20}) {
                List<Map<String, Object>> used = new ArrayList<>();
                byMinute.put(String.valueOf(minute), duel(mine, rival, minute, used));
                choices.put(String.valueOf(minute), used);
            }
            m.put("minutes", byMinute);
            // Rodada 21: which AI each side played with (the automatic brain's choice), per minute
            m.put("brainChoices", choices);
            m.put("mean", byMinute.values().stream().mapToDouble(Double::doubleValue).average().orElse(0));
            out.add(m);
        }
        return out;
    }

    /** Kits measured against the threats: the standard and the next best of the ranking. */
    static final int THREAT_KITS = 6;
    /** The minute the threats are read at: the team fights. */
    static final double THREAT_MINUTE = 20;

    /**
     * Rodada 14: the standard and the best kits of the ranking against every threat scenario (efetividade's group
     * "ameaca"), at the team fights' minute: for each one, the kit that does best. The guide branches on them.
     */
    List<Threat> threats(BuildRepository.Build base, DiscoveryModel.Result d) {
        List<com.ornnplanner.arena.EffectModel.Test> tests = new ArrayList<>();
        effect.presets().forEach((k, t) -> {
            if ("ameaca".equals(t.group)) {
                tests.add(t);
            }
        });
        List<DiscoveryModel.KitView> kits = new ArrayList<>();
        kits.add(d.standard);
        for (DiscoveryModel.KitView k : d.ranked) {
            if (kits.size() >= THREAT_KITS) {
                break;
            }
            if (kits.stream().noneMatch(x -> x.items.equals(k.items) && java.util.Objects.equals(x.boots, k.boots))) {
                kits.add(k);
            }
        }
        double[][] scores = new double[kits.size()][tests.size()];
        for (int i = 0; i < kits.size() && interrupt == null; i++) {
            com.ornnplanner.arena.EffectModel.Request req = new com.ornnplanner.arena.EffectModel.Request();
            req.build = kitBuild(base, kits.get(i), d.standard);
            req.minute = THREAT_MINUTE;
            for (com.ornnplanner.arena.EffectModel.Test t : tests) {
                com.ornnplanner.arena.EffectModel.Job j = new com.ornnplanner.arena.EffectModel.Job();
                j.testKey = t.key;
                j.tag = t.key;
                req.jobs.add(j);
            }
            List<com.ornnplanner.arena.EffectModel.Outcome> out = effect.evaluate(req);
            for (int k = 0; k < tests.size(); k++) {
                // Rodada 15: the threat fights are mortal: the build that wins the lifebar race best
                com.ornnplanner.arena.EffectModel.Outcome o = out.get(k);
                Double v = tests.get(k).mortal ? (o.build == null || o.reference == null ? null : o.build.race) : o.index;
                scores[i][k] = v == null ? Double.NEGATIVE_INFINITY : v;
            }
        }
        List<Threat> list = new ArrayList<>();
        for (int k = 0; k < tests.size(); k++) {
            com.ornnplanner.arena.EffectModel.Test t = tests.get(k);
            Threat th = new Threat();
            th.scenario = t.key;
            th.name = t.name;
            th.subclasses = new ArrayList<>(t.threat);
            th.count = t.threatCount;
            th.standardScore = scores[0][k];
            int best = 0;
            for (int i = 1; i < kits.size(); i++) {
                if (scores[i][k] > scores[best][k]) {
                    best = i;
                }
            }
            if (best > 0) {
                th.best = kits.get(best);
                th.bestScore = scores[best][k];
            }
            list.add(th);
        }
        return list;
    }

    /** Lane rivals a champion's styles are measured against, at most. */
    static final int STYLE_RIVALS = 8;
    /** Seeds per style and rival. */
    static final int STYLE_SEEDS = 3;
    /** Minutes of each lane match. */
    static final double STYLE_MINUTES = 10;

    /**
     * Rodada 14: the standard kit in its lane, 1v1 against each lane rival (a saved build of a playable champion sharing
     * a lane), in each lane style of {@code estilos_avaliados} (macro_<patch>.yml) while the rival plays the default: the
     * lead at 10 minutes, gold plus experience at {@code dois_tempos.ouro_por_xp}. The styles that leave the lane
     * (roaming, ganks, vision) need the other lanes and are not measured here.
     */
    @SuppressWarnings("unchecked")
    List<LaneStyles> laneStyles(BuildRepository.Build base, DiscoveryModel.KitView standard) {
        List<LaneStyles> out = new ArrayList<>();
        BuildRepository.Build mine = kitBuild(base, standard, standard);
        String me = scorer.championOf(mine);
        ChampionProfiles.Profile p = profiles.of(me);
        if (p == null || !match.playable(me)) {
            return out;
        }
        Map<String, Object> macro = match.macroParams();
        List<String> styles = new ArrayList<>();
        ((List<Object>) macro.getOrDefault("estilos_avaliados", List.of("padrao"))).forEach(o -> styles.add(String.valueOf(o)));
        double xpGold = com.ornnplanner.arena.rift.RiftRules.value(((Map<String, Object>) macro.getOrDefault("dois_tempos", Map.of())).get("ouro_por_xp"), 0.6);
        String role = match.roleOf(me);
        List<BuildRepository.Build> rivals = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (BuildRepository.Build s : builds.findBuildSummaries()) {
            String other = scorer.championOf(s);
            ChampionProfiles.Profile q = profiles.of(other);
            if (q == null || other.equals(me) || !match.playable(other) || q.lanes.stream().noneMatch(p.lanes::contains)
                    || !seen.add(other) || rivals.size() >= STYLE_RIVALS) {
                continue;
            }
            builds.findBuild(s.id).ifPresent(rivals::add);
        }
        // the champions with no saved build play their last campaign's standard (Rodada 14: most lane rivals have none)
        for (Map<String, Object> c : champions.summaries()) {
            String unit = String.valueOf(c.get("code"));
            String other = String.valueOf(c.get("name") != null ? c.get("name") : c.get("nome"));
            ChampionProfiles.Profile q = profiles.of(other);
            if (q == null || other.equals(me) || seen.contains(other) || !match.playable(other)
                    || q.lanes.stream().noneMatch(p.lanes::contains) || rivals.size() >= STYLE_RIVALS) {
                continue;
            }
            ChampionResult prior = latest(unit);
            if (prior == null || prior.discovery == null || prior.discovery.standard == null) {
                continue;
            }
            BuildRepository.Build b = kitBuild(base(unit, new ChampionResult()), prior.discovery.standard, prior.discovery.standard);
            b.name = "padrão da campanha";
            seen.add(other);
            rivals.add(b);
        }
        com.ornnplanner.arena.rift.MacroPolicy script = match.scripted();
        for (BuildRepository.Build rival : rivals) {
            if (interrupt != null) {
                break;
            }
            LaneStyles ls = new LaneStyles();
            ls.rival = scorer.championOf(rival);
            ls.build = rival.name;
            ls.subclasses = new ArrayList<>(profiles.subclassesOf(ls.rival));
            for (String style : styles) {
                List<java.util.concurrent.Callable<Double>> runs = new ArrayList<>();
                com.ornnplanner.arena.MatchService.Draft d = match.draftOf(List.of(mine, rival), List.of(me, ls.rival),
                        List.of(0, 1), List.of(role, role), java.util.Arrays.asList(style, null));
                for (int seed = 1; seed <= STYLE_SEEDS; seed++) {
                    final long sd = seed;
                    runs.add(() -> {
                        com.ornnplanner.arena.rift.MatchModel.Result r = match.run(d, sd, STYLE_MINUTES, script, script);
                        com.ornnplanner.arena.rift.MatchModel.Player a = r.players.get(0);
                        com.ornnplanner.arena.rift.MatchModel.Player b = r.players.get(1);
                        return (a.goldEarned - b.goldEarned) + xpGold * (a.xp - b.xp);
                    });
                }
                double sum = 0;
                for (Double v : com.ornnplanner.arena.ArenaService.parallel(runs)) {
                    sum += v;
                }
                ls.leads.put(style, Math.round(sum / runs.size() * 10) / 10.0);
            }
            ls.best = ls.leads.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            out.add(ls);
        }
        return out;
    }

    /** A kit as a build of the champion: the base (runes, spells, pace) with the kit's order and runes. */
    /**
     * Rodada 16 (the interaction atlas): the champion's base build for an analysis (its first saved build, else a
     * synthetic one) with the latest campaign's standard kit and rune page, when there is one.
     */
    public BuildRepository.Build standardBuild(String unit) {
        BuildRepository.Build base = base(unit, new ChampionResult());
        ChampionResult latest = latest(unit);
        if (latest != null && latest.discovery != null && latest.discovery.standard != null) {
            BuildRepository.Build b = kitBuild(base, latest.discovery.standard, latest.discovery.standard);
            b.name = "padrão da campanha";
            return b;
        }
        return base;
    }

    /** A champion's known builds for the patch impact: the standard and the best of a campaign of any patch. */
    public static class Known {
        public BuildRepository.Build standard;
        public BuildRepository.Build best;
        /** The campaign's patch (null = no finished campaign: the base build, possibly without purchases). */
        public String patch;
        public boolean syntheticBase;
    }

    /**
     * The patch impact's builds of a champion (the same on both sides of a patch): the newest finished campaign of any
     * patch, its standard kit and its best ranked one; without a campaign, the base build (the first saved, else a
     * synthetic one without purchases).
     */
    public Known known(String unit) {
        Known k = new Known();
        ChampionResult probe = new ChampionResult();
        BuildRepository.Build base = base(unit, probe);
        k.syntheticBase = probe.syntheticBase;
        DiscoveryRow r = repo.latestDoneAnyPatch(unit);
        ChampionResult res = r == null || r.result == null ? null : read(r.result, ChampionResult.class);
        if (res == null || res.discovery == null || res.discovery.standard == null) {
            k.standard = base;
            k.best = base;
            return k;
        }
        k.patch = r.patch;
        k.standard = kitBuild(base, res.discovery.standard, res.discovery.standard);
        k.standard.name = "padrão da campanha " + r.patch;
        DiscoveryModel.KitView top = res.discovery.ranked == null || res.discovery.ranked.isEmpty()
                ? res.discovery.standard : res.discovery.ranked.get(0);
        k.best = kitBuild(base, top, res.discovery.standard);
        k.best.name = "melhor da campanha " + r.patch;
        return k;
    }

    static BuildRepository.Build kitBuild(BuildRepository.Build base, DiscoveryModel.KitView k, DiscoveryModel.KitView standard) {
        BuildRepository.Build b = DiscoveryService.copy(base, BuildRepository.Build.class);
        b.id = null;
        b.steps = new ArrayList<>();
        List<Long> order = k.order != null && !k.order.isEmpty() ? k.order : new ArrayList<>(k.items);
        if ((k.order == null || k.order.isEmpty()) && k.boots != null) {
            order.add(k.boots);
        }
        for (long id : order) {
            b.steps.add(new BuildRepository.Step(id, true));
        }
        if (k.runePage != null) {
            b.runePage = k.runePage;
        } else if (standard != null && standard.runePage != null) {
            b.runePage = standard.runePage;
        }
        return b;
    }

    double duel(BuildRepository.Build a, BuildRepository.Build b, double minute) {
        return duel(a, b, minute, null);
    }

    /** The duel; {@code used} (when given) gets each side's automatic brain choice: kind, owner, version. */
    double duel(BuildRepository.Build a, BuildRepository.Build b, double minute, List<Map<String, Object>> used) {
        ArenaSetup.Slot sa = new ArenaSetup.Slot();
        sa.team = 0;
        sa.build = a;
        sa.minute = minute;
        sa.brain = com.ornnplanner.arena.BrainDefaults.of("campanha");
        ArenaSetup.Slot sb = new ArenaSetup.Slot();
        sb.team = 1;
        sb.build = b;
        sb.minute = minute;
        sb.brain = com.ornnplanner.arena.BrainDefaults.of("campanha");
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = List.of(sa, sb);
        List<Arena.Input> in = arena.prepareSlots(sc);
        if (used != null) {
            for (Arena.Input i : in) {
                com.ornnplanner.arena.BrainChoice ch = i.autoChoice;
                Map<String, Object> u = new LinkedHashMap<>();
                u.put("champion", i.f.champion);
                u.put("kind", ch == null ? null : ch.kind);
                u.put("brain", ch == null ? null : ch.brain);
                u.put("owner", ch == null ? null : ch.owner);
                u.put("version", ch == null ? null : ch.version);
                used.add(u);
            }
        }
        Arena.Input x = in.get(0).copy();
        Arena.Input y = in.get(1).copy();
        x.x = 4600;
        x.y = 0;
        y.x = 5400;
        y.y = 0;
        ArenaModel.Result res = arena.runPlain(List.of(x, y), 45);
        ArenaModel.FighterStats us = res.fighters.get(0);
        ArenaModel.FighterStats them = res.fighters.get(1);
        return 100 * (Math.max(0, us.health) / Math.max(1, us.maxHealth) - Math.max(0, them.health) / Math.max(1, them.maxHealth));
    }

    // ------------------------------------------------------------------ the quick analyses

    /** The newest finished result of a champion for this patch (null = none): what the quick analyses read. */
    public ChampionResult latest(String unit) {
        DiscoveryRow r = repo.latestDone(unit, patch());
        return r == null || r.result == null ? null : read(r.result, ChampionResult.class);
    }

    static String hash(String s) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", d[i]));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String write(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static <T> T read(String s, Class<T> t) {
        try {
            return JSON.readValue(s, t);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
