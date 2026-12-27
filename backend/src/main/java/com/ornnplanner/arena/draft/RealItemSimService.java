package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Partidas › Relatórios, the items' impact by simulation: every confirmed real match fought as the calibration fights it
 * (its variant, the real builds), then once more without each item of each player; the paired difference (with minus
 * without) of the player's damage dealt and taken and of its side's advantage. A match's result is kept in table
 * {@code partida_item_simulado} (one row per match, never exported), so the job resumes where it stopped and the report
 * reads what is done. The same match at the same rules is never fought twice; "refazer" clears them.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RealItemSimService {

    private static final Logger log = LoggerFactory.getLogger(RealItemSimService.class);
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    /** Goes up when what a match's row means changes (its rows of another value are fought again). */
    static final int RULES = 3;   // 3: the entry and the brain of team fights

    private final JdbcTemplate jdbc;
    private final RealCalibrationService calibration;
    private final RealMatchReportService reports;
    private final int seeds;
    private final int threads;
    /** How many times a match may fail before the job leaves it for another start. */
    static final int TRIES = 3;
    private final Map<Long, Integer> failures = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile String lastFailure;

    /** The job's state, read by the screen. */
    public static class State {
        public boolean running;
        public boolean stopping;
        public int done;
        public int total;
        public Long current;
        public String error;
        public String startedAt;
    }

    private final State state = new State();
    private volatile boolean stop;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "impacto-itens-simulado");
        t.setDaemon(true);
        return t;
    });

    @SuppressWarnings("unchecked")
    public RealItemSimService(JdbcTemplate jdbc, RealCalibrationService calibration, RealMatchReportService reports,
                              @Value("${planner.seed.real-report:classpath:seed/relatorio_partidas.yml}") Resource file) {
        this.jdbc = jdbc;
        this.calibration = calibration;
        this.reports = reports;
        int s = 2;
        int th = 3;
        try (InputStream in = file.getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> impact = (Map<String, Object>) root.getOrDefault("impacto_itens", Map.of());
            Map<String, Object> sim = (Map<String, Object>) impact.getOrDefault("simulacao", Map.of());
            if (sim.get("sementes") instanceof Number) {
                s = ((Number) sim.get("sementes")).intValue();
            }
            if (sim.get("threads") instanceof Number) {
                th = ((Number) sim.get("threads")).intValue();
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.seeds = Math.max(1, s);
        this.threads = Math.max(1, Math.min(th, Runtime.getRuntime().availableProcessors()));
    }

    /** The rules a row was fought with: a row of other rules is fought again. */
    String rules() {
        return "r" + RULES + "|s" + seeds;
    }

    /** The confirmed matches with a result (the report's default set). */
    List<Long> ids() {
        return jdbc.queryForList("SELECT id FROM partida_importada WHERE resultado IS NOT NULL "
                + "AND COALESCE(estado, 'confirmada') = 'confirmada' ORDER BY id", Long.class);
    }

    List<Long> missing() {
        // a row that kept an error (written before 25/12/2026) is a match still to fight
        List<Long> done = jdbc.queryForList("SELECT partida_id FROM partida_item_simulado WHERE regras = ? "
                + "AND json_extract(resultado, '$.erro') IS NULL", Long.class, rules());
        List<Long> out = new ArrayList<>(ids());
        out.removeAll(done);
        return out;
    }

    /** Starts (or resumes) the job; {@code redo} first forgets every match's result. */
    public synchronized State start(boolean redo) {
        if (state.running) {
            return state();
        }
        if (redo) {
            jdbc.update("DELETE FROM partida_item_simulado");
        }
        List<Long> todo = missing();
        String givenUp = giveUp(todo);
        stop = false;
        state.running = true;
        state.stopping = false;
        state.error = givenUp;
        state.done = 0;
        state.total = todo.size();
        state.current = null;
        state.startedAt = now();
        worker.submit(() -> run(todo));
        return state();
    }

    /**
     * Takes out of {@code todo} the matches that already failed {@link #TRIES} times; when only those are left, says so
     * (the next start tries them again).
     */
    private String giveUp(List<Long> todo) {
        List<Long> bad = new ArrayList<>();
        for (long id : todo) {
            if (failures.getOrDefault(id, 0) >= TRIES) {
                bad.add(id);
            }
        }
        todo.removeAll(bad);
        if (!todo.isEmpty() || bad.isEmpty()) {
            return null;
        }
        failures.clear();
        return bad.size() + " partida(s) falharam " + TRIES + " vezes: " + bad + " (" + lastFailure + ")";
    }

    /** Stops when the match on the way is done (it is saved; what is done stays). */
    public synchronized State stop() {
        if (state.running) {
            stop = true;
            state.stopping = true;
        }
        return state();
    }

    public synchronized State state() {
        State s = new State();
        s.running = state.running;
        s.stopping = state.stopping;
        s.done = state.done;
        s.total = state.total;
        s.current = state.current;
        s.error = state.error;
        s.startedAt = state.startedAt;
        return s;
    }

    private void run(List<Long> todo) {
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "impacto-itens-luta");
            t.setDaemon(true);
            return t;
        });
        try {
            for (long id : todo) {
                if (stop) {
                    break;
                }
                synchronized (this) {
                    state.current = id;
                }
                Map<String, Object> result;
                try {
                    result = fightMatch(id, pool);
                } catch (Exception e) {
                    // nothing is saved: the match is still missing, and the next start fights it again
                    log.warn("Impacto dos itens: a partida {} falhou: {}", id, e.getMessage());
                    failures.merge(id, 1, Integer::sum);
                    lastFailure = String.valueOf(e.getMessage());
                    continue;
                }
                save(id, result);
                failures.remove(id);
                synchronized (this) {
                    state.done++;
                }
            }
        } catch (RuntimeException e) {
            synchronized (this) {
                state.error = e.getMessage();
            }
        } finally {
            pool.shutdownNow();
            synchronized (this) {
                state.running = false;
                state.stopping = false;
                state.current = null;
            }
        }
    }

    /** One match: the fight with every item, then one without each item of each player. */
    Map<String, Object> fightMatch(long id, ExecutorService pool) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        RealCalibrationService.Ready r = calibration.match(id);
        if (r.skip != null) {
            out.put("fora", r.skip);
            return out;
        }
        long t0 = System.currentTimeMillis();
        RealCalibrationService.Fought base = calibration.fight(r, seeds, null, null, pool);
        List<Map<String, Object>> items = new ArrayList<>();
        for (RealCalibrationService.Player p : r.players) {
            Map<String, Double> with = base.measures.get(p.key);
            if (with == null) {
                continue;
            }
            double sign = p.team == 0 ? 1 : -1;
            for (int i = 0; i < p.items.size(); i++) {
                RealCalibrationService.Fought f = calibration.fight(r, seeds, p.key, p.items.get(i), pool);
                Map<String, Double> without = f.measures.get(p.key);
                if (without == null) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("jogador", p.key);
                row.put("item", p.itemNames.get(i));
                row.put("dano", relative(with.get("dano"), without.get("dano")));
                row.put("sofrido", relative(with.get("sofrido"), without.get("sofrido")));
                row.put("vantagem", Math.round(sign * (base.advantage - f.advantage) * 10000) / 10000.0);
                items.add(row);
            }
        }
        out.put("itens", items);
        out.put("segundos", Math.round((System.currentTimeMillis() - t0) / 100.0) / 10.0);
        return out;
    }

    /** With minus without, in % of the value with the item; null when there is nothing to compare. */
    static Double relative(Double with, Double without) {
        if (with == null || without == null || with <= 0) {
            return null;
        }
        return Math.round((with - without) / with * 10000) / 100.0;
    }

    private void save(long id, Map<String, Object> result) {
        try {
            jdbc.update("DELETE FROM partida_item_simulado WHERE partida_id = ?", id);
            jdbc.update("INSERT INTO partida_item_simulado (partida_id, regras, resultado, criado_em) VALUES (?, ?, ?, ?)",
                    id, rules(), JSON.writeValueAsString(result), now());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The job's state and the simulated items read in the history's situations (what is done so far). */
    public Map<String, Object> report() {
        return report(null);
    }

    /** {@link #report()} over one account, as {@link RealMatchReportService#report(boolean, String)} (null = the user's together). */
    public Map<String, Object> report(String account) {
        List<RealItemImpactModel.SimItem> sims = new ArrayList<>();
        int fought = 0;
        int out = 0;
        double seconds = 0;
        for (Map<String, Object> row : jdbc.queryForList("SELECT partida_id, resultado FROM partida_item_simulado WHERE regras = ?", rules())) {
            Map<String, Object> res = parse(row.get("resultado"));
            if (res.containsKey("erro")) {
                continue;   // still to fight: it counts in "faltam"
            }
            if (!(res.get("itens") instanceof List)) {
                out++;
                continue;
            }
            fought++;
            if (res.get("segundos") instanceof Number) {
                seconds += ((Number) res.get("segundos")).doubleValue();
            }
            long id = ((Number) row.get("partida_id")).longValue();
            for (Object o : (List<?>) res.get("itens")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> x = (Map<String, Object>) o;
                if (!(x.get("dano") instanceof Number) || !(x.get("sofrido") instanceof Number)) {
                    continue;
                }
                RealItemImpactModel.SimItem si = new RealItemImpactModel.SimItem();
                si.match = id;
                si.player = String.valueOf(x.get("jogador"));
                si.item = String.valueOf(x.get("item"));
                si.damage = ((Number) x.get("dano")).doubleValue();
                si.taken = ((Number) x.get("sofrido")).doubleValue();
                si.advantage = ((Number) x.get("vantagem")).doubleValue();
                sims.add(si);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("estado", state());
        result.put("partidas", ids().size());
        result.put("simuladas", fought);
        result.put("fora", out);
        result.put("faltam", missing().size());
        result.put("sementes", seeds);
        result.put("segundos_por_partida", fought == 0 ? null : Math.round(seconds / fought * 10) / 10.0);
        if (!sims.isEmpty()) {
            result.putAll(reports.withIds(RealItemImpactModel.simulated(reports.matches(false, account), sims, reports.settings(), reports.cuts())));
        }
        return result;
    }

    private static Map<String, Object> parse(Object json) {
        if (json == null) {
            return Map.of();
        }
        try {
            return JSON.readValue(String.valueOf(json), new TypeReference<Map<String, Object>>() { });
        } catch (IOException e) {
            return Map.of();
        }
    }

    private static String now() {
        return LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }
}
