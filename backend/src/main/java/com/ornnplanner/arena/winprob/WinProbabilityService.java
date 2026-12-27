package com.ornnplanner.arena.winprob;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.MatchService;
import com.ornnplanner.arena.draft.DraftCatalog;
import com.ornnplanner.arena.draft.DraftTablesService;
import com.ornnplanner.arena.rift.MacroPolicy;
import com.ornnplanner.arena.rift.MatchState;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Rodada 27, part 1: the win probability w(x). Generates whole simulated matches with their states every 5 minutes
 * (kept in {@code amostra_partida.estados}), fits a regularized logistic regression and a small gradient boosting on half
 * of the matches, judges both on the other half (accuracy by minute, ECE, reliability), keeps the better one refitted on
 * all of them, and calibrates against the user's real matches (the gold curve and the result): a minimal real w fitted
 * on them by leaving one match out, and the simulator's w reduced to the same features judged there. Kept as JSON in
 * {@code aprendizado} under {@code vitoria}. Local only.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class WinProbabilityService {

    private static final Logger log = LoggerFactory.getLogger(WinProbabilityService.class);
    static final String KEY = "vitoria";
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    /** The thesis's numbers on real PC League data, shown only as a reference (other data). */
    public static final Map<String, Object> THESIS = Map.of("acuracia", 0.759, "ece", 0.009,
            "fonte", "Jalovaara, P. Win probability estimation for strategic decision-making in esports. Aalto, 2024");

    private final JdbcTemplate jdbc;
    private final MatchService matches;
    private final DraftTablesService tables;
    private final DraftCatalog catalog;
    private final ArenaService arena;
    private final Map<String, Object> seed;
    private final String patch;
    private final Status status = new Status();
    private volatile Map<String, Object> current;
    private volatile WinModel inUse;
    private volatile WinModel reduced;
    private final Map<String, BuildData.Build> builds = new ConcurrentHashMap<>();

    /** The generation job, read by the screen. */
    public static class Status {
        public boolean running;
        public int done;
        public int total;
        public int kept;
        public String startedAt;
        public Double seconds;
        public Double secondsPerMatch;
        public String error;
    }

    public WinProbabilityService(JdbcTemplate jdbc, MatchService matches, DraftTablesService tables, DraftCatalog catalog, ArenaService arena,
                                 @Value("${planner.seed.vitoria:classpath:seed/vitoria_7_3h.yml}") Resource seedFile,
                                 @Value("${planner.seed.champions:classpath:seed/campeoes_7_3i.yml}") String championsFile) {
        this.jdbc = jdbc;
        this.matches = matches;
        this.tables = tables;
        this.catalog = catalog;
        this.arena = arena;
        try (InputStream in = seedFile.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + seedFile, e);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("_(\\d+_\\d+[a-z]?)\\.yml").matcher(championsFile);
        this.patch = m.find() ? m.group(1).replace('_', '.') : null;
    }

    // ------------------------------------------------------------------ seed

    @SuppressWarnings("unchecked")
    Map<String, Object> section(String... path) {
        Map<String, Object> m = seed;
        for (String k : path) {
            Object v = m.get(k);
            m = v instanceof Map ? (Map<String, Object>) v : Map.of();
        }
        return m;
    }

    static double num(Map<String, Object> m, String key, double def) {
        Object v = m.get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : def;
    }

    static double[] nums(Map<String, Object> m, String key, double[] def) {
        Object v = m.get(key);
        if (!(v instanceof List)) {
            return def;
        }
        List<?> l = (List<?>) v;
        double[] out = new double[l.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ((Number) l.get(i)).doubleValue();
        }
        return out;
    }

    public Map<String, Object> seed() {
        return seed;
    }

    // ------------------------------------------------------------------ generating the data set

    public Status status() {
        return status;
    }

    /** Starts generating simulated matches in the background (null: the seed's count). */
    public synchronized Status generate(Integer count) {
        if (status.running) {
            return status;
        }
        Map<String, Object> g = section("geracao");
        int n = count != null && count > 0 ? count : (int) num(g, "partidas", 400);
        status.running = true;
        status.done = 0;
        status.kept = 0;
        status.total = n;
        status.error = null;
        status.seconds = null;
        status.startedAt = Instant.now().toString();
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            try {
                runGenerate(n);
            } catch (RuntimeException e) {
                log.warn("Vitória: geração falhou", e);
                status.error = e.getMessage();
            } finally {
                status.seconds = (System.nanoTime() - t0) / 1e9;
                status.secondsPerMatch = status.done == 0 ? null : status.seconds / status.done;
                status.running = false;
            }
        }, "vitoria-gerar");
        t.setDaemon(true);
        t.start();
        return status;
    }

    /** The champions of each lane for the generated matches: by the meta's presence, with a sheet good enough. */
    public Map<String, List<String>> pools(int perLane, String minQuality) {
        Map<String, List<String>> byLane = new LinkedHashMap<>();
        Map<?, ?> kits = (Map<?, ?>) arena.kits().get("campeoes");
        for (String lane : catalog.lanes()) {
            List<String> pool = new ArrayList<>();
            for (String c : tables.laneChampions(lane, 1000)) {
                Object kit = kits.get(c);
                Object q = kit instanceof Map ? ((Map<?, ?>) kit).get("qualidade") : null;
                if (q != null && String.valueOf(q).compareTo(minQuality) <= 0) {
                    pool.add(c);
                }
                if (pool.size() >= perLane) {
                    break;
                }
            }
            byLane.put(lane, pool);
        }
        return byLane;
    }

    /** The progression's build of a champion (Rodada 19), made once. */
    public BuildData.Build buildOf(String champion) {
        return builds.computeIfAbsent(champion, tables::progressionBuild);
    }

    /** A draft of ten: one champion per lane per side, drawn from the pools. */
    public static final class Pick {
        public final List<String> names = new ArrayList<>();
        public final List<Integer> teams = new ArrayList<>();
        public final List<String> roles = new ArrayList<>();
    }

    /** Draws a pick: every lane gets two different champions of its pool (fixed ones first: {lane -> {blue, red}}). */
    public Pick draw(Map<String, List<String>> pools, Random rnd, Map<String, String[]> fixed) {
        Pick p = new Pick();
        List<String> blue = new ArrayList<>();
        List<String> red = new ArrayList<>();
        List<String> roles = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : pools.entrySet()) {
            String[] f = fixed == null ? null : fixed.get(e.getKey());
            List<String> free = new ArrayList<>(e.getValue());
            free.removeAll(blue);
            free.removeAll(red);
            String b = f != null && f[0] != null ? f[0] : null;
            String r = f != null && f[1] != null ? f[1] : null;
            free.remove(b);
            free.remove(r);
            if (b == null) {
                if (free.isEmpty()) {
                    continue;
                }
                b = free.remove(rnd.nextInt(free.size()));
            }
            if (r == null) {
                if (free.isEmpty()) {
                    continue;
                }
                r = free.remove(rnd.nextInt(free.size()));
            }
            blue.add(b);
            red.add(r);
            roles.add(ROLE_OF_LANE.getOrDefault(e.getKey(), "barao"));
        }
        for (int side = 0; side < 2; side++) {
            List<String> who = side == 0 ? blue : red;
            for (int i = 0; i < who.size(); i++) {
                p.names.add(who.get(i));
                p.teams.add(side);
                p.roles.add(roles.get(i));
            }
        }
        return p;
    }

    public static final Map<String, String> ROLE_OF_LANE = Map.of("Barão", "barao", "Selva", "selva", "Meio", "meio", "Dragão", "dupla", "Suporte", "suporte");

    /** The draft of a pick, with the progression's builds (no guide, no style). */
    public MatchService.Draft draftOf(Pick p) {
        return draftOf(p, Map.of());
    }

    /** As above, some champions with a build of their own (a guide's core, for instance). */
    public MatchService.Draft draftOf(Pick p, Map<String, BuildData.Build> own) {
        return draftOf(p, own, null);
    }

    /** As above, sharing the champions of a batch of matches. */
    public MatchService.Draft draftOf(Pick p, Map<String, BuildData.Build> own, MatchService.Pool pool) {
        List<BuildData.Build> chosen = new ArrayList<>();
        List<String> styles = new ArrayList<>();
        for (String n : p.names) {
            chosen.add(own.containsKey(n) ? own.get(n) : buildOf(n));
            styles.add(null);
        }
        return matches.draftOf(chosen, p.names, p.teams, p.roles, styles, pool);
    }

    /** Generates {@code n} simulated matches now, on all cores (the job's body; the report runs it directly). */
    public void runGenerate(int n) {
        status.total = n;
        Map<String, Object> g = section("geracao");
        Map<String, List<String>> pools = pools((int) num(g, "por_rota", 8), String.valueOf(g.getOrDefault("qualidade_minima", "C")));
        double limit = num(g, "minutos_limite", 35);
        long base = (long) num(g, "semente", 2700);
        Long already = jdbc.queryForObject("SELECT COUNT(*) FROM amostra_partida WHERE estados IS NOT NULL", Long.class);
        long offset = already == null ? 0 : already;
        Random rnd = new Random(base + offset);
        AtomicInteger done = new AtomicInteger();
        AtomicInteger kept = new AtomicInteger();
        List<Callable<Boolean>> jobs = new ArrayList<>();
        MatchService.Pool pool = new MatchService.Pool();
        for (int k = 0; k < n; k++) {
            Pick p = draw(pools, rnd, null);
            long matchSeed = base * 100_000 + offset + k;
            jobs.add(() -> {
                MatchService.Draft d = draftOf(p, Map.of(), pool);
                MacroPolicy script = matches.scripted();
                MatchService.Forked f = matches.run(d, matchSeed, limit, script, script, null, false);
                com.ornnplanner.learn.Samples.Match m = MatchService.matchSample(f.result, d.slots());
                insert(m);
                status.done = done.incrementAndGet();
                if (m.winner >= 0) {
                    status.kept = kept.incrementAndGet();
                }
                return true;
            });
        }
        ArenaService.parallel(jobs);
    }

    private void insert(com.ornnplanner.learn.Samples.Match m) {
        jdbc.update("INSERT INTO amostra_partida (created_at, patch, blue, red, roles, builds, styles, winner, minutes, gold10, gold15, gold20, estados) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", Instant.now().toString(), patch, json(m.blue), json(m.red), json(m.roles),
                json(m.builds), json(m.styles), m.winner, m.minutes, m.gold10, m.gold15, m.gold20, json(m.states));
    }

    // ------------------------------------------------------------------ the model

    /** A simulated state with its match and result (1 = blue won). */
    static final class Labeled {
        final long match;
        final MatchState state;
        final double y;

        Labeled(long match, MatchState state, double y) {
            this.match = match;
            this.state = state;
            this.y = y;
        }
    }

    List<Labeled> simulated() {
        List<Labeled> out = new ArrayList<>();
        jdbc.query("SELECT id, winner, estados FROM amostra_partida WHERE estados IS NOT NULL AND winner >= 0 ORDER BY id", rs -> {
            long id = rs.getLong(1);
            int winner = rs.getInt(2);
            try {
                List<MatchState> states = JSON.readValue(rs.getString(3), new TypeReference<List<MatchState>>() {
                });
                for (MatchState s : states) {
                    out.add(new Labeled(id, s, winner == 0 ? 1 : 0));
                }
            } catch (IOException e) {
                log.debug("Vitória: estados ilegíveis na partida {}", id);
            }
        });
        return out;
    }

    /** A real state: the user's side's gold difference at a minute, and the result. */
    List<WinEval.Row> realRows() {
        double[] minutes = nums(section("real"), "minutos", new double[] {5, 10, 15, 20, 25, 30});
        List<WinEval.Row> out = new ArrayList<>();
        jdbc.query("SELECT id, resultado, graficos FROM partida_importada WHERE resultado IN ('vitoria', 'derrota') ORDER BY id", rs -> {
            try {
                Map<String, Object> g = JSON.readValue(rs.getString(3) == null ? "{}" : rs.getString(3), new TypeReference<Map<String, Object>>() {
                });
                Object ouro = g.get("ouro");
                Object pts = ouro instanceof Map ? ((Map<?, ?>) ouro).get("pontos") : null;
                if (!(pts instanceof List) || ((List<?>) pts).size() < 3) {
                    return;
                }
                List<?> l = (List<?>) pts;
                double y = "vitoria".equals(rs.getString(2)) ? 1 : 0;
                for (double m : minutes) {
                    // a point per minute, the last one at the end: only states before the end
                    if (m < l.size() - 1 && l.get((int) m) instanceof Number) {
                        double diff = ((Number) l.get((int) m)).doubleValue();
                        out.add(new WinEval.Row(rs.getLong(1), m, WinFeatures.reduced(diff, m), y));
                    }
                }
            } catch (IOException e) {
                log.debug("Vitória: gráficos ilegíveis na partida real {}", rs.getLong(1));
            }
        });
        return out;
    }

    WinModel fitLogistic(List<String> names, List<double[]> xs, List<Double> ys) {
        return WinModel.logistic(names, xs, ys, num(section("modelo", "logistica"), "lambda", 1.0));
    }

    WinModel fitBoosting(List<String> names, List<double[]> xs, List<Double> ys) {
        Map<String, Object> b = section("modelo", "boosting");
        return WinModel.boosting(names, xs, ys, (int) num(b, "rodadas", 150), num(b, "taxa", 0.1), (int) num(b, "faixas", 32),
                num(b, "lambda", 1.0), num(b, "hessiano_minimo", 5));
    }

    /** Fits and judges everything (see the class); kept and returned. */
    public synchronized Map<String, Object> fit() {
        long t0 = System.nanoTime();
        List<Labeled> all = simulated();
        double[] windows = nums(section("modelo"), "janelas", new double[] {0, 7.5, 12.5, 17.5, 22.5, 1000});
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("atualizado", Instant.now().toString());
        out.put("tese", THESIS);
        List<double[]> trX = new ArrayList<>();
        List<Double> trY = new ArrayList<>();
        List<Labeled> test = new ArrayList<>();
        for (Labeled l : all) {
            if (l.match % 2 == 0) {
                trX.add(WinFeatures.full(l.state));
                trY.add(l.y);
            } else {
                test.add(l);
            }
        }
        Map<String, Object> sim = new LinkedHashMap<>();
        sim.put("estados", all.size());
        sim.put("partidas", all.stream().map(l -> l.match).distinct().count());
        sim.put("estados_ajuste", trX.size());
        sim.put("estados_teste", test.size());
        out.put("simulado", sim);
        if (trX.size() < 20 || test.size() < 20) {
            out.put("aviso", "Poucos estados simulados: gere partidas antes de ajustar.");
            save(out, null, null);
            return out;
        }
        WinModel lg = fitLogistic(WinFeatures.FULL, trX, trY);
        WinModel gb = fitBoosting(WinFeatures.FULL, trX, trY);
        Map<String, WinEval.Report> reports = new LinkedHashMap<>();
        for (WinModel m : List.of(lg, gb)) {
            List<WinEval.Case> cs = new ArrayList<>();
            for (Labeled l : test) {
                cs.add(new WinEval.Case(m.predict(WinFeatures.full(l.state)), l.y, l.state.minute(), l.match));
            }
            reports.put(m.kind, WinEval.report(cs, windows, 1, 200, 27));
        }
        sim.put("teste", reports);
        String chosen = reports.get(WinModel.BOOSTING).logLoss < reports.get(WinModel.LOGISTIC).logLoss ? WinModel.BOOSTING : WinModel.LOGISTIC;
        sim.put("escolhido", chosen);
        List<double[]> allX = new ArrayList<>();
        List<double[]> allR = new ArrayList<>();
        List<Double> allY = new ArrayList<>();
        for (Labeled l : all) {
            allX.add(WinFeatures.full(l.state));
            allR.add(WinFeatures.reduced(l.state));
            allY.add(l.y);
        }
        WinModel use = WinModel.BOOSTING.equals(chosen) ? fitBoosting(WinFeatures.FULL, allX, allY) : fitLogistic(WinFeatures.FULL, allX, allY);
        // the logistic's weights, for the screen (what weighs, in the full features)
        WinModel lgAll = fitLogistic(WinFeatures.FULL, allX, allY);
        Map<String, Double> weights = new LinkedHashMap<>();
        for (int i = 0; i < WinFeatures.FULL.size(); i++) {
            weights.put(WinFeatures.FULL.get(i), lgAll.weights[i + 1]);
        }
        sim.put("pesos_logistica", weights);
        WinModel red = fitLogistic(WinFeatures.REDUCED, allR, allY);
        sim.put("reduzido", red.weights);
        out.put("real", real(red));
        out.put("segundos", (System.nanoTime() - t0) / 1e9);
        save(out, use, red);
        return out;
    }

    /** The calibration with the real matches (see the class). */
    Map<String, Object> real(WinModel simReduced) {
        Map<String, Object> cfg = section("real");
        double lambda = num(cfg, "lambda", 1.0);
        int boot = (int) num(cfg, "bootstrap", 300);
        int perBin = (int) num(cfg, "partidas_por_faixa", 8);
        double[] windows = nums(section("modelo"), "janelas", new double[] {0, 7.5, 12.5, 17.5, 22.5, 1000});
        List<WinEval.Row> rows = realRows();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("estados", rows.size());
        out.put("partidas", rows.stream().map(r -> r.match).distinct().count());
        if (rows.stream().map(r -> r.match).distinct().count() < 6) {
            out.put("aviso", "Menos de 6 partidas reais com a curva de ouro e o resultado.");
            return out;
        }
        List<WinEval.Case> loo = WinEval.leaveOneMatchOut(WinFeatures.REDUCED, rows, lambda);
        out.put("w_real", WinEval.report(loo, windows, perBin, boot, 28));
        List<double[]> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        rows.forEach(r -> {
            xs.add(r.x);
            ys.add(r.y);
        });
        WinModel realFit = WinModel.logistic(WinFeatures.REDUCED, xs, ys, lambda);
        Map<String, Object> w = new LinkedHashMap<>();
        w.put("pesos", realFit.weights);
        w.put("intervalos", WinEval.weightIntervals(WinFeatures.REDUCED, rows, lambda, boot, 29));
        w.put("nomes", WinFeatures.REDUCED);
        out.put("w_real_pesos", w);
        if (simReduced != null) {
            out.put("w_simulado_pesos", simReduced.weights);
            List<WinEval.Case> sim = new ArrayList<>();
            for (WinEval.Row r : rows) {
                sim.add(new WinEval.Case(simReduced.predict(r.x), r.y, r.minute, r.match));
            }
            WinEval.Report rep = WinEval.report(sim, windows, perBin, boot, 30);
            out.put("w_simulado", rep);
            if (rep.ece > num(cfg, "ece_ruim", 0.05)) {
                out.put("w_simulado_platt", WinEval.report(WinEval.plattLeaveOneMatchOut(sim), windows, perBin, boot, 31));
            }
        }
        // the chance at +2k gold by minute, both curves (the screen's comparison)
        List<Map<String, Object>> at2k = new ArrayList<>();
        for (double m : new double[] {5, 10, 15, 20, 25}) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("minuto", m);
            e.put("real", realFit.predict(WinFeatures.reduced(2000, m)));
            if (simReduced != null) {
                e.put("simulado", simReduced.predict(WinFeatures.reduced(2000, m)));
            }
            at2k.add(e);
        }
        out.put("com_2k_de_ouro", at2k);
        return out;
    }

    private void save(Map<String, Object> out, WinModel use, WinModel red) {
        out.put("modelo", use);
        out.put("modelo_reduzido", red);
        String now = Instant.now().toString();
        jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado", KEY, json(out), now);
        current = out;
        inUse = use;
        reduced = red;
    }

    /** What was fitted last (null: never). */
    public Map<String, Object> current() {
        if (current == null) {
            load();
        }
        return current;
    }

    private synchronized void load() {
        if (current != null) {
            return;
        }
        List<String> v = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, KEY);
        if (v.isEmpty()) {
            return;
        }
        try {
            Map<String, Object> m = JSON.readValue(v.get(0), new TypeReference<Map<String, Object>>() {
            });
            inUse = m.get("modelo") == null ? null : JSON.convertValue(m.get("modelo"), WinModel.class);
            reduced = m.get("modelo_reduzido") == null ? null : JSON.convertValue(m.get("modelo_reduzido"), WinModel.class);
            current = m;
        } catch (IOException e) {
            log.warn("Vitória: modelo guardado ilegível", e);
        }
    }

    /** The model in use (null: none fitted yet). */
    public WinModel model() {
        current();
        return inUse;
    }

    /** The reduced model (gold difference and minute), fitted on the simulated matches. */
    public WinModel reducedModel() {
        current();
        return reduced;
    }

    /** The blue side's win probability in this state (null: no model yet). */
    public Double w(MatchState s) {
        WinModel m = model();
        return m == null ? null : m.predict(WinFeatures.full(s));
    }

    /** For tests: use this model. */
    void use(WinModel m) {
        inUse = m;
        if (current == null) {
            current = new LinkedHashMap<>();
        }
    }

    /** How many simulated matches with states and real matches with a gold curve there are. */
    public Map<String, Object> data() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("partidas_simuladas", jdbc.queryForObject("SELECT COUNT(*) FROM amostra_partida WHERE estados IS NOT NULL", Long.class));
        out.put("partidas_simuladas_decididas", jdbc.queryForObject("SELECT COUNT(*) FROM amostra_partida WHERE estados IS NOT NULL AND winner >= 0", Long.class));
        out.put("partidas_reais", jdbc.queryForObject("SELECT COUNT(*) FROM partida_importada WHERE resultado IN ('vitoria', 'derrota')", Long.class));
        return out;
    }

    static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }
}
