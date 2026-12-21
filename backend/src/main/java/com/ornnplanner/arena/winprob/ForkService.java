package com.ornnplanner.arena.winprob;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.MatchService;
import com.ornnplanner.arena.draft.DraftModel;
import com.ornnplanner.arena.draft.DraftService;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.arena.rift.MacroPolicy;
import com.ornnplanner.arena.rift.MatchState;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;

/**
 * Rodada 27, parts 2 and 3: the value of a decision by a controlled experiment. The same match (same draft, same seed)
 * is played by every copy up to the decision; there each copy takes one option and draws its own seeds after it
 * ({@link MatchService.Fork}). So the win probability at the decision, W0, is the same for every option by construction
 * (no selection bias, the thesis's limit). Two measures per copy: the short WPA, w(k minutes later) - W0, and the end,
 * victory - W0. Options are cut early by successive elimination; the cost (seconds per copy, seeds for a standard error
 * of the seed's target) is kept. Local only.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ForkService {

    private static final Logger log = LoggerFactory.getLogger(ForkService.class);
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final String THESIS_KEY = "vitoria_tese_";

    private final WinProbabilityService wp;
    private final MatchService matches;
    private final ProgressionService progression;
    private final PlannerService planner;
    private final ChampionProfiles profiles;
    private final JdbcTemplate jdbc;
    private final com.ornnplanner.arena.guide.GuideService guides;
    private final ArenaService arena;
    private final CombatCatalog combat;
    private final Status status = new Status();

    public ForkService(WinProbabilityService wp, MatchService matches, ProgressionService progression, PlannerService planner,
                       ChampionProfiles profiles, JdbcTemplate jdbc, @org.springframework.context.annotation.Lazy com.ornnplanner.arena.guide.GuideService guides,
                       ArenaService arena, CombatCatalog combat) {
        this.guides = guides;
        this.arena = arena;
        this.combat = combat;
        this.wp = wp;
        this.matches = matches;
        this.progression = progression;
        this.planner = planner;
        this.profiles = profiles;
        this.jdbc = jdbc;
    }

    /** The thesis case's job, read by the screen. */
    public static class Status {
        public boolean running;
        public String champion;
        public String stage;
        public int done;
        public int total;
        public String error;
        public Double seconds;
    }

    public Status status() {
        return status;
    }

    // ------------------------------------------------------------------ the experiment

    /** One option of a decision: a new item order from the decision on, and/or a lane style. */
    public static class Option {
        public String label;
        public List<Long> order;
        public String style;
    }

    /** A decision to measure: the match (a pick), the seat, when (its timeline steps done), the options. */
    public static class Experiment {
        public WinProbabilityService.Pick pick;
        public int seat;
        public int atSteps;
        public double minSeconds;
        public long seed;
        public List<Option> options = new ArrayList<>();
        /** Successive elimination off (every option gets every seed). */
        public boolean noElimination;
        /** Builds of their own for some champions (by name); the others play the progression's. */
        public Map<String, BuildData.Build> builds = new LinkedHashMap<>();
    }

    /** One copy as played. */
    public static class Copy {
        public long after;
        public double w0;
        public Map<Double, Double> wpa = new LinkedHashMap<>();
        public double win;
        public boolean decided;
        public boolean applied;
        public double decisionMinute;
    }

    /** An option's measures over its copies. */
    public static class OptionResult {
        public String label;
        public int seeds;
        public double w0;
        /** Short WPA by minutes after the decision: mean and standard error. */
        public Map<String, double[]> wpa = new LinkedHashMap<>();
        /** Victory (soft: w of the last state when nobody won by the limit) minus W0: mean and standard error. */
        public double[] end;
        public double winRate;
        public boolean eliminated;
        public int notApplied;
        public List<Copy> copies = new ArrayList<>();
    }

    public static class ExperimentResult {
        public double w0;
        /** W0 is the same for every copy (the difference to the thesis): the largest gap found. */
        public double w0Spread;
        public double decisionMinute;
        public List<OptionResult> options = new ArrayList<>();
        public int copies;
        public double secondsPerCopy;
        /** Pearson between the short WPA and victory - W0, per copy. */
        public Double agreement;
    }

    private Map<String, Object> cfg() {
        return wp.section("bifurcacao");
    }

    private double[] laterMinutes() {
        return WinProbabilityService.nums(cfg(), "minutos_depois", new double[] {5, 10});
    }

    /** Runs an experiment (see the class); options with too few copies left behind by the elimination are marked. */
    public ExperimentResult run(Experiment e) {
        WinModel model = wp.model();
        if (model == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sem modelo de probabilidade de vitória: gere partidas e ajuste antes.");
        }
        Map<String, Object> c = cfg();
        int maxSeeds = (int) WinProbabilityService.num(c, "sementes_max", 24);
        int minSeeds = (int) WinProbabilityService.num(c, "sementes_min", 6);
        double target = WinProbabilityService.num(c, "erro_padrao_alvo", 0.01);
        double z = WinProbabilityService.num(c, "eliminacao_z", 2.0);
        double limit = WinProbabilityService.num(c, "minutos_limite", 35);
        double[] later = laterMinutes();
        MatchService.Draft draft = wp.draftOf(e.pick, e.builds == null ? Map.of() : e.builds);
        int team = e.pick.teams.get(e.seat);
        ExperimentResult out = new ExperimentResult();
        List<OptionResult> results = new ArrayList<>();
        for (Option o : e.options) {
            OptionResult r = new OptionResult();
            r.label = o.label;
            results.add(r);
        }
        long t0 = System.nanoTime();
        int next = 0;
        while (next < maxSeeds) {
            int batch = next == 0 ? Math.min(minSeeds, maxSeeds) : Math.min(minSeeds, maxSeeds - next);
            List<Callable<Copy>> jobs = new ArrayList<>();
            List<OptionResult> owners = new ArrayList<>();
            for (int k = 0; k < e.options.size(); k++) {
                OptionResult r = results.get(k);
                if (r.eliminated) {
                    continue;
                }
                Option o = e.options.get(k);
                for (int j = next; j < next + batch; j++) {
                    long after = e.seed * 1_000 + j;
                    jobs.add(() -> copy(draft, e, o, after, limit, later, model, team));
                    owners.add(r);
                }
            }
            if (jobs.isEmpty()) {
                break;
            }
            List<Copy> copies = ArenaService.parallel(jobs);
            for (int i = 0; i < copies.size(); i++) {
                if (copies.get(i) != null) {
                    owners.get(i).copies.add(copies.get(i));
                }
            }
            next += batch;
            summarize(results, later);
            if (e.noElimination) {
                continue;
            }
            // successive elimination on the longest short WPA: cut who is behind the best by more than z standard errors
            String key = key(later[later.length - 1]);
            OptionResult best = null;
            for (OptionResult r : results) {
                if (!r.eliminated && r.wpa.containsKey(key) && (best == null || r.wpa.get(key)[0] > best.wpa.get(key)[0])) {
                    best = r;
                }
            }
            boolean allTight = true;
            for (OptionResult r : results) {
                if (r.eliminated || r == best || !r.wpa.containsKey(key) || best == null) {
                    continue;
                }
                double[] a = r.wpa.get(key);
                double[] b = best.wpa.get(key);
                double se = Math.sqrt(a[1] * a[1] + b[1] * b[1]);
                if (b[0] - a[0] > z * se) {
                    r.eliminated = true;
                }
            }
            for (OptionResult r : results) {
                if (!r.eliminated && r.wpa.containsKey(key) && r.wpa.get(key)[1] > target) {
                    allTight = false;
                }
            }
            if (allTight) {
                break;
            }
        }
        summarize(results, later);
        int n = 0;
        double w0min = 1;
        double w0max = 0;
        List<double[]> pairs = new ArrayList<>();
        String key = key(later[later.length - 1]);
        for (OptionResult r : results) {
            for (Copy cp : r.copies) {
                n++;
                w0min = Math.min(w0min, cp.w0);
                w0max = Math.max(w0max, cp.w0);
                out.decisionMinute = cp.decisionMinute;
                if (cp.wpa.containsKey(later[later.length - 1])) {
                    pairs.add(new double[] {cp.wpa.get(later[later.length - 1]), cp.win - cp.w0});
                }
            }
        }
        out.copies = n;
        out.w0 = n == 0 ? Double.NaN : (w0min + w0max) / 2;
        out.w0Spread = n == 0 ? 0 : w0max - w0min;
        out.secondsPerCopy = n == 0 ? 0 : (System.nanoTime() - t0) / 1e9 * Math.min(n, Runtime.getRuntime().availableProcessors()) / n;
        out.agreement = pearson(pairs);
        out.options = results;
        return out;
    }

    static String key(double minutes) {
        return (minutes == Math.rint(minutes) ? String.valueOf((int) minutes) : String.valueOf(minutes)) + " min";
    }

    private Copy copy(MatchService.Draft draft, Experiment e, Option o, long after, double limit, double[] later, WinModel model, int team) {
        MatchService.Fork f = new MatchService.Fork();
        f.seat = e.seat;
        f.atSteps = e.atSteps;
        f.minSeconds = e.minSeconds;
        f.order = o.order;
        f.style = o.style;
        f.after = after;
        for (double k : later) {
            f.later.add(k * 60);
        }
        MacroPolicy script = matches.scripted();
        MatchService.Forked r = matches.run(draft, e.seed, limit, script, script, f, false);
        if (r.at == null) {
            return null;   // the decision never came (the match ended before)
        }
        Copy c = new Copy();
        c.after = after;
        c.applied = r.applied;
        c.decisionMinute = r.at.minute();
        c.w0 = side(model.predict(WinFeatures.full(r.at)), team);
        if (r.result.winner >= 0) {
            c.win = r.result.winner == team ? 1 : 0;
            c.decided = true;
        } else {
            List<MatchState> st = r.result.states;
            MatchState last = r.later.isEmpty() ? (st.isEmpty() ? r.at : st.get(st.size() - 1)) : r.later.get(r.later.size() - 1);
            c.win = side(model.predict(WinFeatures.full(last)), team);
        }
        for (int i = 0; i < later.length; i++) {
            // the state k minutes later; a match that ended before has its result there
            double wk = i < r.later.size() ? side(model.predict(WinFeatures.full(r.later.get(i))), team) : c.win;
            c.wpa.put(later[i], wk - c.w0);
        }
        return c;
    }

    static double side(double blue, int team) {
        return team == 0 ? blue : 1 - blue;
    }

    static void summarize(List<OptionResult> results, double[] later) {
        for (OptionResult r : results) {
            int n = r.copies.size();
            r.seeds = n;
            if (n == 0) {
                continue;
            }
            r.wpa.clear();
            for (double k : later) {
                double[] v = new double[n];
                for (int i = 0; i < n; i++) {
                    v[i] = r.copies.get(i).wpa.getOrDefault(k, Double.NaN);
                }
                r.wpa.put(key(k), meanSe(v));
            }
            double[] end = new double[n];
            double w0 = 0;
            double wins = 0;
            int notApplied = 0;
            for (int i = 0; i < n; i++) {
                Copy c = r.copies.get(i);
                end[i] = c.win - c.w0;
                w0 += c.w0 / n;
                wins += c.win / n;
                notApplied += c.applied ? 0 : 1;
            }
            r.end = meanSe(end);
            r.w0 = w0;
            r.winRate = wins;
            r.notApplied = notApplied;
        }
    }

    /**
     * The paired reading: each copy against the mean of the options that drew the same seed after the decision in the
     * same experiment (the same match up to the decision and the same luck after it). [ΔW at the last k, Δ victory].
     */
    private void pair(ExperimentResult r, String group, Map<String, Map<String, List<double[]>>> out) {
        double k = laterMinutes()[laterMinutes().length - 1];
        Map<Long, double[]> sums = new LinkedHashMap<>();
        for (OptionResult o : r.options) {
            for (Copy cp : o.copies) {
                if (cp.wpa.containsKey(k)) {
                    double[] a = sums.computeIfAbsent(cp.after, q -> new double[3]);
                    a[0] += cp.wpa.get(k);
                    a[1] += cp.win;
                    a[2]++;
                }
            }
        }
        for (OptionResult o : r.options) {
            for (Copy cp : o.copies) {
                double[] a = sums.get(cp.after);
                if (a == null || a[2] < 2 || !cp.wpa.containsKey(k)) {
                    continue;
                }
                out.computeIfAbsent(group, q -> new LinkedHashMap<>()).computeIfAbsent(o.label, q -> new ArrayList<>())
                        .add(new double[] {cp.wpa.get(k) - a[0] / a[2], cp.win - a[1] / a[2]});
            }
        }
    }

    static double[] meanSe(double[] v) {
        int n = 0;
        double s = 0;
        for (double x : v) {
            if (!Double.isNaN(x)) {
                s += x;
                n++;
            }
        }
        if (n == 0) {
            return new double[] {Double.NaN, Double.NaN};
        }
        double m = s / n;
        double ss = 0;
        for (double x : v) {
            if (!Double.isNaN(x)) {
                ss += (x - m) * (x - m);
            }
        }
        double sd = n > 1 ? Math.sqrt(ss / (n - 1)) : Double.NaN;
        return new double[] {m, n > 1 ? sd / Math.sqrt(n) : Double.NaN, sd};
    }

    static Double pearson(List<double[]> xy) {
        int n = xy.size();
        if (n < 3) {
            return null;
        }
        double mx = 0;
        double my = 0;
        for (double[] p : xy) {
            mx += p[0] / n;
            my += p[1] / n;
        }
        double sxy = 0;
        double sxx = 0;
        double syy = 0;
        for (double[] p : xy) {
            sxy += (p[0] - mx) * (p[1] - my);
            sxx += (p[0] - mx) * (p[0] - mx);
            syy += (p[1] - my) * (p[1] - my);
        }
        return sxx <= 0 || syy <= 0 ? null : sxy / Math.sqrt(sxx * syy);
    }

    // ------------------------------------------------------------------ the first item

    /** Where a build's first finished (not boots) item starts: its index in the order and the timeline steps before it. */
    public int[] firstItem(BuildData.Build b) {
        Model.ReferenceData ref = planner.referenceData();
        int pos = -1;
        for (int i = 0; i < b.steps.size(); i++) {
            Model.ItemDef d = ref.items.get(b.steps.get(i).itemId);
            if (d != null && d.finished() && !d.boots()) {
                pos = i;
                break;
            }
        }
        if (pos < 0) {
            return null;
        }
        List<Model.TimelineStep> steps = planner.calculate(b).steps;
        int at = 0;
        while (at < steps.size() && steps.get(at).buildIndex < pos) {
            at++;
        }
        return new int[] {pos, at};
    }

    /** The order with {@code item} as the first finished item (where the build's first one was); the rest keeps its order. */
    static List<Long> withFirst(List<Long> order, int pos, long item) {
        List<Long> out = new ArrayList<>(order);
        out.remove(item);
        out.add(Math.min(pos, out.size()), item);
        return out;
    }

    /** The first-item options of a champion: its progression's most likely first finished items (not boots). */
    public List<Map<String, Object>> firstItemCandidates(String champion, int count) {
        Model.ReferenceData ref = planner.referenceData();
        ProgressionService.Answer a = progression.answer(champion, List.of(), List.of(), List.of(), null, 1);
        List<Map<String, Object>> out = new ArrayList<>();
        List<ProgressionService.Step> next = new ArrayList<>(a.next);
        next.sort(Comparator.comparingDouble((ProgressionService.Step s) -> -s.probability));
        for (ProgressionService.Step s : next) {
            Model.ItemDef d = ref.items.get(s.itemId);
            if (d == null || !d.finished() || d.boots()) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.itemId);
            m.put("nome", d.name);
            m.put("probabilidade", s.probability);
            out.add(m);
            if (out.size() >= count) {
                break;
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ part 2: a guide's branches

    static final String GUIDE_KEY = "vitoria_guia_";

    /** The items of a guide's steps, in order (items and boots; the rest of the decisions are not purchases). */
    static List<Long> items(List<com.ornnplanner.arena.guide.Guide.Node> steps) {
        List<Long> out = new ArrayList<>();
        for (com.ornnplanner.arena.guide.Guide.Node n : steps) {
            if (n.itemId != null && ("item".equals(n.decision) || "bota".equals(n.decision) || "componente".equals(n.decision)) && !out.contains(n.itemId)) {
                out.add(n.itemId);
            }
        }
        return out;
    }

    /** Starts measuring a guide's branches in the background. */
    public synchronized Status startGuide(long guideId) {
        if (status.running) {
            return status;
        }
        status.running = true;
        status.champion = "guia " + guideId;
        status.error = null;
        status.done = 0;
        status.total = 0;
        status.seconds = null;
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            try {
                guideBranches(guideId);
            } catch (RuntimeException e) {
                log.warn("Vitória: ramos da guia falharam", e);
                status.error = e.getMessage();
            } finally {
                status.seconds = (System.nanoTime() - t0) / 1e9;
                status.running = false;
            }
        }, "vitoria-guia");
        t.setDaemon(true);
        t.start();
        return status;
    }

    /** The last measure of a guide's branches (null: never measured). */
    public Map<String, Object> guideResult(long guideId) {
        List<String> v = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, GUIDE_KEY + guideId);
        if (v.isEmpty()) {
            return null;
        }
        try {
            return JSON.readValue(v.get(0), new TypeReference<Map<String, Object>>() {
            });
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Part 2 in a guide (Rodada 22): at each point where a branch leaves the core, the next purchase decision measured by
     * forks: the core's order against the branch's, from that purchase on, in drafts of the champion's lane drawn from
     * the meta (not the branch's own conditions: the measure says what the branch is worth in the usual match). Per
     * branch: ΔWPA (branch minus core) with its standard error, and the end (victory - W0).
     */
    public Map<String, Object> guideBranches(long guideId) {
        com.ornnplanner.arena.guide.GuideService.View v = guides.get(guideId);
        String champion = progression.nameOf(v.unitCode);
        com.ornnplanner.arena.guide.GuideGraph.Shape shape = com.ornnplanner.arena.guide.GuideGraph.shape(v.nodes);
        List<Long> core = items(shape.core);
        if (core.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A guia não tem itens no núcleo.");
        }
        BuildData.Build base = com.ornnplanner.arena.draft.LiveGameRepository.copy(wp.buildOf(champion));
        base.steps = new ArrayList<>();
        core.forEach(id -> base.steps.add(new BuildData.Step(id, true)));
        List<Model.TimelineStep> timeline = planner.calculate(base).steps;
        Map<String, Object> c = wp.section("bifurcacao");
        int drafts = (int) WinProbabilityService.num(c, "drafts_por_ramo", 3);
        Map<String, Object> g = wp.section("geracao");
        Map<String, List<String>> pools = wp.pools((int) WinProbabilityService.num(g, "por_rota", 8), String.valueOf(g.getOrDefault("qualidade_minima", "C")));
        String lane = null;
        for (Map.Entry<String, List<String>> e : wp.pools(1000, "Z").entrySet()) {
            if (lane == null && e.getValue().contains(champion)) {
                lane = e.getKey();
            }
        }
        if (lane == null) {
            lane = pools.keySet().iterator().next();
        }
        Random rnd = new Random(guideId * 7919 + 27);
        double[] later = laterMinutes();
        String key = key(later[later.length - 1]);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("guia", guideId);
        out.put("campeao", champion);
        out.put("rota", lane);
        List<Map<String, Object>> rows = new ArrayList<>();
        status.total = shape.branches.size() * drafts;
        for (com.ornnplanner.arena.guide.GuideGraph.Branch b : shape.branches) {
            List<Long> path = items(b.path);
            int before = items(shape.core.subList(0, Math.min(b.at, shape.core.size()))).size();
            int atSteps = 0;
            while (atSteps < timeline.size() && timeline.get(atSteps).buildIndex < before) {
                atSteps++;
            }
            Option coreOpt = new Option();
            coreOpt.label = "núcleo";
            coreOpt.order = core;
            Option branchOpt = new Option();
            branchOpt.label = "ramo " + (b.index + 1);
            branchOpt.order = path;
            List<double[]> diffs = new ArrayList<>();
            List<double[]> ends = new ArrayList<>();
            double w0 = 0;
            int n = 0;
            for (int d = 0; d < drafts; d++) {
                Map<String, String[]> fixed = new LinkedHashMap<>();
                fixed.put(lane, new String[] {champion, null});
                WinProbabilityService.Pick pick = wp.draw(pools, rnd, fixed);
                Experiment x = new Experiment();
                x.pick = pick;
                x.seat = pick.names.indexOf(champion);
                x.atSteps = atSteps;
                x.seed = Math.abs(rnd.nextLong() % 1_000_000L) + 1;
                x.options = List.of(coreOpt, branchOpt);
                x.noElimination = true;
                x.builds = Map.of(champion, base);
                ExperimentResult r = run(x);
                // paired by the seed after the decision: the same seeds for both options
                Map<Long, Copy> byAfter = new LinkedHashMap<>();
                r.options.get(0).copies.forEach(cp -> byAfter.put(cp.after, cp));
                for (Copy cp : r.options.get(1).copies) {
                    Copy other = byAfter.get(cp.after);
                    if (other != null && cp.wpa.containsKey(later[later.length - 1])) {
                        diffs.add(new double[] {cp.wpa.get(later[later.length - 1]) - other.wpa.get(later[later.length - 1])});
                        ends.add(new double[] {cp.win - other.win});
                        w0 += cp.w0;
                        n++;
                    }
                }
                status.done++;
            }
            double[] dv = new double[diffs.size()];
            double[] ev = new double[ends.size()];
            for (int i = 0; i < dv.length; i++) {
                dv[i] = diffs.get(i)[0];
                ev[i] = ends.get(i)[0];
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ramo", b.index + 1);
            row.put("quando", b.when);
            row.put("sai_no_passo", b.at + 1);
            row.put("casos", n);
            row.put("w0", n == 0 ? null : w0 / n);
            row.put("delta_wpa", meanSe(dv));
            row.put("delta_fim", meanSe(ev));
            row.put("minutos", key);
            double[] m = meanSe(dv);
            row.put("frase", n == 0 ? "sem casos: a decisão não chegou nas partidas" : String.format(new java.util.Locale("pt", "BR"),
                    "este ramo vale %+.1f pp de vitória (± %.1f) %s depois da decisão, em partidas da rota sorteadas da meta",
                    m[0] * 100, (Double.isNaN(m[1]) ? 0 : m[1]) * 100, key));
            rows.add(row);
        }
        out.put("ramos", rows);
        out.put("atualizado", Instant.now().toString());
        jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado", GUIDE_KEY + guideId,
                WinProbabilityService.json(out), Instant.now().toString());
        return out;
    }

    // ------------------------------------------------------------------ part 3: the thesis case

    /** The champions of the thesis case (the seed's), for the screen. */
    @SuppressWarnings("unchecked")
    public List<String> thesisChampions() {
        Object v = wp.section("caso_tese").get("campeoes");
        return v instanceof List ? (List<String>) v : List.of();
    }

    /** Starts the thesis case of a champion in the background. */
    public synchronized Status startThesis(String champion) {
        if (status.running) {
            return status;
        }
        status.running = true;
        status.champion = champion;
        status.error = null;
        status.done = 0;
        status.total = 0;
        status.seconds = null;
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            try {
                thesisCase(champion);
            } catch (RuntimeException e) {
                log.warn("Vitória: caso da tese falhou", e);
                status.error = e.getMessage();
            } finally {
                status.seconds = (System.nanoTime() - t0) / 1e9;
                status.running = false;
            }
        }, "vitoria-tese");
        t.setDaemon(true);
        t.start();
        return status;
    }

    /** The last thesis case of each champion. */
    public Map<String, Object> thesisResults() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT chave, valor FROM aprendizado WHERE chave LIKE ? ORDER BY chave", THESIS_KEY + "%")) {
            try {
                out.put(String.valueOf(row.get("chave")).substring(THESIS_KEY.length()),
                        JSON.readValue(String.valueOf(row.get("valor")), new TypeReference<Map<String, Object>>() {
                        }));
            } catch (IOException e) {
                log.debug("Vitória: caso da tese ilegível");
            }
        }
        return out;
    }

    /**
     * The thesis's experiment with this project's champion: in its lane, the first finished item among its most likely
     * ones, against lane opponents of each damage type (physical or magic, by their profile), the rest of both teams
     * drawn; a fork per draft. The table: ΔW (short and at the end), W0, the victory and the cases, per item and type.
     */
    public Map<String, Object> thesisCase(String champion) {
        return thesisCase(champion, Map.of());
    }

    /**
     * The thesis case with some of the seed's {@code caso_tese} keys replaced (the report's longer runs). With
     * {@code separar_vida} the lane opponents are chosen in four cells, damage type x whether their damage scales with
     * the target's health (the sheet's and their build's terms in {@code vida_campos}), so the two can be read apart.
     */
    public Map<String, Object> thesisCase(String champion, Map<String, Object> overrides) {
        if (champion == null || champion.isBlank()) {
            List<String> all = thesisChampions();
            champion = all.isEmpty() ? null : all.get(0);
        }
        if (champion == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sem campeão para o caso da tese.");
        }
        Map<String, Object> c = new LinkedHashMap<>(wp.section("caso_tese"));
        c.putAll(overrides);
        Map<String, Object> g = wp.section("geracao");
        String role = String.valueOf(c.getOrDefault("rota", "barao"));
        String lane = null;
        for (Map.Entry<String, String> e : WinProbabilityService.ROLE_OF_LANE.entrySet()) {
            if (e.getValue().equals(role)) {
                lane = e.getKey();
            }
        }
        int perType = (int) WinProbabilityService.num(c, "adversarios_por_tipo", 3);
        int drafts = (int) WinProbabilityService.num(c, "drafts_por_adversario", 2);
        double physAbove = WinProbabilityService.num(c, "fisico_acima", 0.6);
        double magicAbove = WinProbabilityService.num(c, "magico_acima", 0.6);
        Random rnd = new Random((long) WinProbabilityService.num(c, "semente", 2701) + champion.hashCode());
        Map<String, List<String>> pools = wp.pools((int) WinProbabilityService.num(g, "por_rota", 8), String.valueOf(g.getOrDefault("qualidade_minima", "C")));
        Map<String, List<String>> wide = wp.pools(1000, String.valueOf(g.getOrDefault("qualidade_minima", "C")));
        Map<String, DraftModel.Champ> champs = new LinkedHashMap<>();
        DraftService.champs(profiles).forEach(x -> champs.put(x.name, x));
        boolean splitHealth = Boolean.TRUE.equals(c.get("separar_vida"));
        List<String> healthKeys = new ArrayList<>();
        Object hk = c.get("vida_campos");
        if (hk instanceof List) {
            ((List<?>) hk).forEach(x -> healthKeys.add(String.valueOf(x)));
        }
        Map<String, List<String>> opponents = new LinkedHashMap<>();
        for (String type : List.of("fisico", "magico")) {
            if (splitHealth) {
                opponents.put(cell(type, true), new ArrayList<>());
                opponents.put(cell(type, false), new ArrayList<>());
            } else {
                opponents.put(type, new ArrayList<>());
            }
        }
        Map<String, Integer> healthTerms = new LinkedHashMap<>();
        for (String o : wide.getOrDefault(lane, List.of())) {
            DraftModel.Champ ch = champs.get(o);
            if (ch == null || o.equals(champion)) {
                continue;
            }
            double total = Math.max(1e-9, ch.physical + ch.magic);
            String type = ch.physical / total >= physAbove ? "fisico" : ch.magic / total >= magicAbove ? "magico" : null;
            if (type == null) {
                continue;
            }
            String key = type;
            if (splitHealth) {
                int h = healthTerms(o, healthKeys);
                key = cell(type, h > 0);
                if (opponents.get(key).size() < perType) {
                    healthTerms.put(o, h);
                }
            }
            if (opponents.get(key).size() < perType) {
                opponents.get(key).add(o);
            }
        }
        BuildData.Build base = wp.buildOf(champion);
        int[] first = firstItem(base);
        if (first == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, champion + ": a build da progressão não tem item lendário.");
        }
        List<Long> order = new ArrayList<>();
        base.steps.forEach(s -> order.add(s.itemId));
        List<Map<String, Object>> candidates = firstItemCandidates(champion, (int) WinProbabilityService.num(c, "candidatos", 4));
        List<Option> options = new ArrayList<>();
        for (Map<String, Object> cand : candidates) {
            Option o = new Option();
            o.label = String.valueOf(cand.get("nome"));
            o.order = withFirst(order, first[0], ((Number) cand.get("id")).longValue());
            options.add(o);
        }
        status.total = opponents.values().stream().mapToInt(List::size).sum() * drafts;
        status.stage = champion;
        long t0 = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeao", champion);
        out.put("rota", lane);
        out.put("candidatos", candidates);
        out.put("adversarios", opponents);
        if (splitHealth) {
            out.put("separar_vida", true);
            out.put("vida_campos", healthKeys);
            out.put("termos_vida", healthTerms);
        }
        out.put("passos_antes", first[1]);
        List<Map<String, Object>> cases = new ArrayList<>();
        Map<String, Map<String, List<Copy>>> pooled = new LinkedHashMap<>();
        Map<String, List<double[]>> agree = new LinkedHashMap<>();
        Map<String, Map<String, List<double[]>>> paired = new LinkedHashMap<>();
        double secondsPerCopy = 0;
        int experiments = 0;
        double w0Spread = 0;
        for (Map.Entry<String, List<String>> e : opponents.entrySet()) {
            for (String opp : e.getValue()) {
                for (int d = 0; d < drafts; d++) {
                    Map<String, String[]> fixed = new LinkedHashMap<>();
                    fixed.put(lane, new String[] {champion, opp});
                    WinProbabilityService.Pick pick = wp.draw(pools, rnd, fixed);
                    Experiment x = new Experiment();
                    x.pick = pick;
                    x.seat = pick.names.indexOf(champion);
                    x.atSteps = first[1];
                    x.seed = Math.abs(rnd.nextLong() % 1_000_000L) + 1;
                    x.options = options;
                    x.noElimination = Boolean.TRUE.equals(c.get("sem_eliminacao"));
                    ExperimentResult r = run(x);
                    experiments++;
                    secondsPerCopy += r.secondsPerCopy;
                    w0Spread = Math.max(w0Spread, r.w0Spread);
                    Map<String, Object> cs = new LinkedHashMap<>();
                    cs.put("tipo", typeOfCell(e.getKey()));
                    if (splitHealth) {
                        cs.put("celula", e.getKey());
                        cs.put("vida_pct", e.getKey().endsWith("_com"));
                    }
                    cs.put("adversario", opp);
                    cs.put("times", pick.names);
                    cs.put("w0", r.w0);
                    cs.put("minuto_decisao", r.decisionMinute);
                    cs.put("concordancia", r.agreement);
                    List<Map<String, Object>> opts = new ArrayList<>();
                    for (OptionResult o : r.options) {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("item", o.label);
                        m.put("copias", o.seeds);
                        m.put("wpa", o.wpa);
                        m.put("fim", o.end);
                        m.put("eliminado", o.eliminated);
                        opts.add(m);
                        pooled.computeIfAbsent(e.getKey(), k -> new LinkedHashMap<>()).computeIfAbsent(o.label, k -> new ArrayList<>()).addAll(o.copies);
                        for (Copy cp : o.copies) {
                            Double k = laterMinutes()[laterMinutes().length - 1];
                            if (cp.wpa.containsKey(k)) {
                                agree.computeIfAbsent(e.getKey(), q -> new ArrayList<>()).add(new double[] {cp.wpa.get(k), cp.win - cp.w0});
                            }
                        }
                    }
                    cs.put("opcoes", opts);
                    cases.add(cs);
                    pair(r, e.getKey(), paired);
                    status.done++;
                }
            }
        }
        out.put("casos", cases);
        // the thesis's table: per damage type and item, over every draft and seed
        List<Map<String, Object>> table = new ArrayList<>();
        double[] later = laterMinutes();
        for (Map.Entry<String, Map<String, List<Copy>>> e : pooled.entrySet()) {
            for (Map.Entry<String, List<Copy>> o : e.getValue().entrySet()) {
                OptionResult r = new OptionResult();
                r.label = o.getKey();
                r.copies = o.getValue();
                summarize(List.of(r), later);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("tipo", typeOfCell(e.getKey()));
                if (splitHealth) {
                    m.put("celula", e.getKey());
                    m.put("vida_pct", e.getKey().endsWith("_com"));
                }
                m.put("item", r.label);
                m.put("casos", r.seeds);
                m.put("w0", r.w0);
                m.put("wpa", r.wpa);
                m.put("fim", r.end);
                m.put("vitoria", r.winRate);
                m.put("nao_aplicado", r.notApplied);
                for (Map<String, Object> cand : candidates) {
                    if (r.label.equals(cand.get("nome"))) {
                        m.put("popularidade", cand.get("probabilidade"));
                    }
                }
                List<double[]> pv = paired.getOrDefault(e.getKey(), Map.of()).getOrDefault(r.label, List.of());
                double[] pw = meanSe(pv.stream().mapToDouble(x -> x[0]).toArray());
                double[] pe = meanSe(pv.stream().mapToDouble(x -> x[1]).toArray());
                m.put("pareado", pw);
                m.put("pareado_fim", pe);
                // seeds for a standard error of the target, (sd / target)^2, by the paired spread (the decision's own)
                double target = WinProbabilityService.num(cfg(), "erro_padrao_alvo", 0.01);
                if (pw.length > 2 && !Double.isNaN(pw[2])) {
                    m.put("sementes_para_alvo", Math.ceil(pw[2] * pw[2] / (target * target)));
                }
                table.add(m);
            }
        }
        out.put("tabela", table);
        if (splitHealth) {
            out.put("separacao", separate(table));
        }
        Map<String, Object> concord = new LinkedHashMap<>();
        agree.forEach((k, v) -> concord.put(k, pearson(v)));
        out.put("concordancia", concord);
        out.put("w0_diferenca_max", w0Spread);
        out.put("segundos_por_copia", experiments == 0 ? null : secondsPerCopy / experiments);
        out.put("segundos", (System.nanoTime() - t0) / 1e9);
        out.put("atualizado", Instant.now().toString());
        jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado", THESIS_KEY + champion,
                WinProbabilityService.json(out), Instant.now().toString());
        return out;
    }

    /** A cell of the split thesis case: the damage type and whether the opponent's damage scales with health. */
    static String cell(String type, boolean health) {
        return type + (health ? "_com" : "_sem");
    }

    /** The damage type of a cell (a plain type stays itself). */
    static String typeOfCell(String cell) {
        int i = cell.indexOf('_');
        return i < 0 ? cell : cell.substring(0, i);
    }

    /**
     * How many damage terms of an opponent scale with the target's health: the keys in its kit sheet plus those in the
     * combat effects of its build's items (the build it plays in the simulated match).
     */
    @SuppressWarnings("unchecked")
    int healthTerms(String champion, List<String> keys) {
        Object kits = arena.kits().get("campeoes");
        int n = countKeys(kits instanceof Map ? ((Map<String, Object>) kits).get(champion) : null, keys);
        BuildData.Build b = wp.buildOf(champion);
        if (b != null) {
            Map<Long, Model.ItemDef> items = planner.referenceData().items;
            for (BuildData.Step s : b.steps) {
                Model.ItemDef d = s.itemId == null ? null : items.get(s.itemId);
                if (d != null) {
                    n += countKeys(combat.effects(d.name), keys);
                }
            }
        }
        return n;
    }

    /** How many entries of a nested map / list have one of the keys (with any value). */
    @SuppressWarnings("unchecked")
    static int countKeys(Object node, List<String> keys) {
        int n = 0;
        if (node instanceof Map) {
            for (Map.Entry<String, Object> e : ((Map<String, Object>) node).entrySet()) {
                n += keys.contains(e.getKey()) ? 1 : countKeys(e.getValue(), keys);
            }
        } else if (node instanceof List) {
            for (Object o : (List<Object>) node) {
                n += countKeys(o, keys);
            }
        }
        return n;
    }

    /**
     * The split thesis table read as a 2 x 2 per item, on the paired measures (each item against the mean of the
     * options in the same experiment): the type's effect (magic minus physical, averaged over with / without health
     * scaling), the health scaling's effect (with minus without, averaged over the types) and the latter within each
     * type. [mean, standard error]; an item missing a cell is left out.
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> separate(List<Map<String, Object>> table) {
        Map<String, Map<String, Map<String, Object>>> byItem = new LinkedHashMap<>();
        for (Map<String, Object> row : table) {
            Object cell = row.get("celula");
            if (cell != null) {
                byItem.computeIfAbsent(String.valueOf(row.get("item")), k -> new LinkedHashMap<>()).put(String.valueOf(cell), row);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, Map<String, Map<String, Object>>> e : byItem.entrySet()) {
            Map<String, Map<String, Object>> cells = e.getValue();
            Map<String, Object> fc = cells.get(cell("fisico", true));
            Map<String, Object> fs = cells.get(cell("fisico", false));
            Map<String, Object> mc = cells.get(cell("magico", true));
            Map<String, Object> ms = cells.get(cell("magico", false));
            if (fc == null || fs == null || mc == null || ms == null) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("item", e.getKey());
            if (fc.get("popularidade") != null) {
                m.put("popularidade", fc.get("popularidade"));
            }
            for (String measure : List.of("pareado", "pareado_fim")) {
                double[][] v = {pick(fc, measure), pick(fs, measure), pick(mc, measure), pick(ms, measure)};
                if (v[0] == null || v[1] == null || v[2] == null || v[3] == null) {
                    continue;
                }
                Map<String, Object> eff = new LinkedHashMap<>();
                eff.put("tipo", combine(new double[] {-0.5, -0.5, 0.5, 0.5}, v));
                eff.put("vida", combine(new double[] {0.5, -0.5, 0.5, -0.5}, v));
                eff.put("vida_no_fisico", combine(new double[] {1, -1, 0, 0}, v));
                eff.put("vida_no_magico", combine(new double[] {0, 0, 1, -1}, v));
                m.put(measure, eff);
            }
            out.add(m);
        }
        return out;
    }

    private static double[] pick(Map<String, Object> row, String measure) {
        Object o = row.get(measure);
        double[] v = null;
        if (o instanceof double[]) {
            v = (double[]) o;
        } else if (o instanceof List && ((List<?>) o).size() >= 2) {
            v = new double[] {((Number) ((List<?>) o).get(0)).doubleValue(), ((Number) ((List<?>) o).get(1)).doubleValue()};
        }
        return v == null || v.length < 2 || Double.isNaN(v[0]) || Double.isNaN(v[1]) ? null : v;
    }

    /** A linear combination of independent [mean, se] cells. */
    static double[] combine(double[] w, double[][] cells) {
        double m = 0;
        double var = 0;
        for (int i = 0; i < w.length; i++) {
            m += w[i] * cells[i][0];
            var += w[i] * w[i] * cells[i][1] * cells[i][1];
        }
        return new double[] {m, Math.sqrt(var)};
    }
}
