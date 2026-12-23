package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Rodada 29, part 6: a saved build or a guide applied to the user's real matches. In every confirmed match where the user
 * played the build's (or guide's) champion, or in the ones chosen, the user's player gets the build (a guide is read
 * against that match's real opponents, {@code Guide.reduce} with its draft) as a part-4 variant, fought against the real
 * build on the same seeds in the part-4 mode. Per match: the paired Δ of the criterion (the side's health left; in the
 * duel, the player's) and of the winner; the summary: in how many matches it would have gone better, the mean Δ over
 * the matches and its interval.
 *
 * <p>The run is kept with its target (table {@code aplicacao_partida}: "contra as suas partidas reais: N partidas, Δ X"),
 * and each match's reading in {@code aplicacao_partida_jogo}, which the match's screen shows.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ApplicationService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final String VARIANT = "variante";

    public static class Request {
        public Long build;
        public Long guia;
        /** The matches (empty = every confirmed match of the user with the champion). */
        public List<Long> partidas = new ArrayList<>();
        /** time | duelo */
        public String modo = "time";
        public int sementes = 3;
        public List<Double> minutos = new ArrayList<>(List.of(6.0, 10.0, 15.0));
    }

    private final JdbcTemplate jdbc;
    private final RealCalibrationService calibration;
    private final WhatIfService whatIf;
    private final BuildRepository builds;
    private final GuideService guides;
    private final ProgressionService progression;
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "aplicacoes");
        t.setDaemon(true);
        return t;
    });
    private final Map<Long, Future<?>> running = new ConcurrentHashMap<>();
    private final Map<Long, AtomicBoolean> cancels = new ConcurrentHashMap<>();

    public ApplicationService(JdbcTemplate jdbc, RealCalibrationService calibration, WhatIfService whatIf, BuildRepository builds,
                              GuideService guides, ProgressionService progression) {
        this.jdbc = jdbc;
        this.calibration = calibration;
        this.whatIf = whatIf;
        this.builds = builds;
        this.guides = guides;
        this.progression = progression;
    }

    // ------------------------------------------------------------------ the target and its matches

    /** The target's kind, id, name and champion. */
    Map<String, Object> target(Request q) {
        if ((q.build == null) == (q.guia == null)) {
            throw new IllegalArgumentException("Escolha uma build ou uma guia.");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (q.build != null) {
            BuildData.Build b = builds.findBuild(q.build).orElseThrow(() -> new IllegalArgumentException("Build " + q.build + " não existe."));
            out.put("tipo", "build");
            out.put("id", b.id);
            out.put("nome", b.name);
            out.put("campeao", progression.nameOf(b.unitCode));
        } else {
            GuideService.View g = guides.get(q.guia);
            out.put("tipo", "guia");
            out.put("id", g.id);
            out.put("nome", g.name);
            out.put("campeao", progression.nameOf(g.unitCode));
        }
        return out;
    }

    /** The user's confirmed matches with the champion: id, date, result, and why one cannot be fought. */
    public List<Map<String, Object>> matchesOf(String champion) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (RealCalibrationService.Ready r : calibration.matches()) {
            RealCalibrationService.Player me = r.me == null || r.friend ? null   // a colleague's match is not the user's
                    : r.players.stream().filter(p -> p.key.equals(r.me)).findFirst().orElse(null);
            if (me == null || champion == null || !champion.equalsIgnoreCase(me.champion)) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.id);
            m.put("data", r.date);
            m.put("vitoria", r.won);
            m.put("jogador", r.me);
            m.put("itens", me.itemNames);
            m.put("pula", r.skip);
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> matches(Request q) {
        return matchesOf(String.valueOf(target(q).get("campeao")));
    }

    /** The matches a request fights: the chosen ones (they must be the user's with the champion), else all; none skipped. */
    private List<Long> chosen(Request q, String champion) {
        List<Long> out = new ArrayList<>();
        for (Map<String, Object> m : matchesOf(champion)) {
            long id = ((Number) m.get("id")).longValue();
            if (m.get("pula") == null && (q.partidas == null || q.partidas.isEmpty() || q.partidas.contains(id))) {
                out.add(id);
            }
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("Nenhuma partida confirmada sua com " + champion + " pode ser lutada.");
        }
        return out;
    }

    private static void check(Request q) {
        if (q.sementes < 1 || q.sementes > 20) {
            throw new IllegalArgumentException("Sementes: de 1 a 20.");
        }
        if (!List.of("time", "duelo").contains(q.modo)) {
            throw new IllegalArgumentException("Modo: time ou duelo.");
        }
    }

    private WhatIfService.Change change(Request q) {
        WhatIfService.Change c = new WhatIfService.Change();
        c.build = q.build;
        c.guia = q.guia;
        return c;
    }

    private WhatIfService.Request fightOf(Request q, RealCalibrationService.Ready r) {
        WhatIfService.Request w = new WhatIfService.Request();
        w.modo = q.modo;
        w.sementes = q.sementes;
        w.minutos = q.minutos;
        w.jogador = r.me;
        return w;
    }

    /** How many matches and simulations, and about how long (one real simulation timed). */
    public Map<String, Object> estimate(Request q) {
        check(q);
        Map<String, Object> target = target(q);
        List<Long> ids = chosen(q, String.valueOf(target.get("campeao")));
        RealCalibrationService.Ready r = calibration.match(ids.get(0));
        long t0 = System.nanoTime();
        whatIf.base(r, fightOf(q, r), 0);
        double each = Math.max(0.05, (System.nanoTime() - t0) / 1e9);
        int sims = 2 * ids.size() * q.sementes;
        int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("alvo", target);
        out.put("partidas", ids);
        out.put("simulacoes", sims);
        out.put("segundos", Math.round(each * sims / Math.min(threads, sims)));
        return out;
    }

    // ------------------------------------------------------------------ the job

    public Map<String, Object> start(Request q) throws IOException {
        check(q);
        Map<String, Object> target = target(q);
        List<Long> ids = chosen(q, String.valueOf(target.get("campeao")));
        q.partidas = ids;
        String now = now();
        jdbc.update("INSERT INTO aplicacao_partida (alvo_tipo, alvo_id, alvo_nome, campeao, pedido, estado, feitas, total, parcial, criado_em, atualizado_em) "
                        + "VALUES (?, ?, ?, ?, ?, 'rodando', 0, ?, '{}', ?, ?)",
                target.get("tipo"), target.get("id"), target.get("nome"), target.get("campeao"), JSON.writeValueAsString(q),
                2 * ids.size() * q.sementes, now, now);
        long id = jdbc.queryForObject("SELECT MAX(id) FROM aplicacao_partida", Long.class);
        submit(id);
        return row(id);
    }

    public Map<String, Object> resume(long id) {
        if (!running.containsKey(id)) {
            jdbc.update("UPDATE aplicacao_partida SET estado = 'rodando', erro = NULL, atualizado_em = ? WHERE id = ?", now(), id);
            submit(id);
        }
        return row(id);
    }

    public Map<String, Object> cancel(long id) {
        AtomicBoolean c = cancels.get(id);
        if (c != null) {
            c.set(true);
        }
        return row(id);
    }

    private void submit(long id) {
        AtomicBoolean cancel = new AtomicBoolean();
        cancels.put(id, cancel);
        running.put(id, runner.submit(() -> {
            try {
                work(id, cancel);
            } catch (Exception e) {
                jdbc.update("UPDATE aplicacao_partida SET estado = 'erro', erro = ?, atualizado_em = ? WHERE id = ?",
                        e.getMessage() == null ? e.toString() : e.getMessage(), now(), id);
            } finally {
                running.remove(id);
                cancels.remove(id);
            }
        }));
    }

    /** Fights what is missing of every match (the real builds' runs from the shared cache), then the result. */
    @SuppressWarnings("unchecked")
    void work(long id, AtomicBoolean cancel) throws Exception {
        Map<String, Object> row = jdbc.queryForMap("SELECT alvo_tipo, alvo_id, alvo_nome, pedido, parcial FROM aplicacao_partida WHERE id = ?", id);
        Request q = JSON.readValue(String.valueOf(row.get("pedido")), Request.class);
        // match -> scenario -> seed -> measures
        Map<String, Map<String, Map<String, Map<String, Double>>>> done = row.get("parcial") == null ? new LinkedHashMap<>()
                : JSON.readValue(String.valueOf(row.get("parcial")),
                new TypeReference<Map<String, Map<String, Map<String, Map<String, Double>>>>>() { });
        Map<Long, RealCalibrationService.Ready> reals = new LinkedHashMap<>();
        Map<Long, RealCalibrationService.Ready> variants = new LinkedHashMap<>();
        Map<Long, WhatIfService.Resolved> readings = new LinkedHashMap<>();
        Map<Long, String> errors = new LinkedHashMap<>();
        for (Long m : q.partidas) {
            RealCalibrationService.Ready r = calibration.match(m);
            Map<String, WhatIfService.Resolved> described = new LinkedHashMap<>();
            try {
                RealCalibrationService.Ready v = whatIf.variant(r, Map.of(r.me, change(q)), described);
                for (RealCalibrationService.Ready x : List.of(r, v)) {
                    for (RealCalibrationService.Player p : x.players) {
                        calibration.progressionOrder(x, p);   // filled here, not in the pool's threads
                    }
                }
                reals.put(m, r);
                variants.put(m, v);
                readings.put(m, described.get(r.me));
            } catch (IllegalArgumentException e) {
                errors.put(m, e.getMessage());
            }
        }
        int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
        ExecutorService pool = Executors.newFixedThreadPool(threads, t -> {
            Thread th = new Thread(t, "aplicacoes-luta");
            th.setDaemon(true);
            return th;
        });
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (Long m : reals.keySet()) {
                RealCalibrationService.Ready r = reals.get(m);
                WhatIfService.Request w = fightOf(q, r);
                for (String sc : List.of(WhatIfService.REAL, VARIANT)) {
                    for (int s = 0; s < q.sementes; s++) {
                        final int seed = s;
                        Map<String, Map<String, Double>> have = done.getOrDefault(String.valueOf(m), Map.of()).getOrDefault(sc, Map.of());
                        if (have.containsKey(String.valueOf(seed))) {
                            continue;
                        }
                        fs.add(pool.submit(() -> {
                            if (cancel.get()) {
                                return null;
                            }
                            Map<String, Double> res = WhatIfService.REAL.equals(sc) ? whatIf.base(r, w, seed) : whatIf.simulate(variants.get(m), w, seed);
                            record(id, done, String.valueOf(m), sc, seed, res);
                            return null;
                        }));
                    }
                }
            }
            for (Future<?> f : fs) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        if (cancel.get()) {
            jdbc.update("UPDATE aplicacao_partida SET estado = 'cancelada', atualizado_em = ? WHERE id = ?", now(), id);
            return;
        }
        Map<String, Object> result = result(q, reals, readings, errors, done);
        jdbc.update("DELETE FROM aplicacao_partida_jogo WHERE aplicacao_id = ?", id);
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("tipo", row.get("alvo_tipo"));
        target.put("id", row.get("alvo_id"));
        target.put("nome", row.get("alvo_nome"));
        for (Map<String, Object> pm : (List<Map<String, Object>>) result.get("por_partida")) {
            pm.put("alvo", target);
            jdbc.update("INSERT INTO aplicacao_partida_jogo (aplicacao_id, partida_id, jogador, resultado, criado_em) VALUES (?, ?, ?, ?, ?)",
                    id, pm.get("partida"), pm.get("jogador"), JSON.writeValueAsString(pm), now());
        }
        jdbc.update("UPDATE aplicacao_partida SET estado = 'pronta', resultado = ?, atualizado_em = ? WHERE id = ?",
                JSON.writeValueAsString(result), now(), id);
    }

    private synchronized void record(long id, Map<String, Map<String, Map<String, Map<String, Double>>>> done, String match, String sc,
                                     int seed, Map<String, Double> m) {
        done.computeIfAbsent(match, k -> new LinkedHashMap<>()).computeIfAbsent(sc, k -> new TreeMap<>()).put(String.valueOf(seed), m);
        int n = 0;
        for (Map<String, Map<String, Map<String, Double>>> byScenario : done.values()) {
            n += byScenario.values().stream().mapToInt(Map::size).sum();
        }
        try {
            jdbc.update("UPDATE aplicacao_partida SET parcial = ?, feitas = ?, atualizado_em = ? WHERE id = ?", JSON.writeValueAsString(done), n, now(), id);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ the result

    static String criterion(Request q, String me) {
        return "duelo".equals(q.modo) ? me + ".vida" : "lado.vida";
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> result(Request q, Map<Long, RealCalibrationService.Ready> reals, Map<Long, WhatIfService.Resolved> readings,
                               Map<Long, String> errors, Map<String, Map<String, Map<String, Map<String, Double>>>> done) {
        List<Map<String, Object>> perMatch = new ArrayList<>();
        // Rodada 34, part 7: by the guide's exit of each match (in how many it was the one, and its delta)
        Map<String, List<Double>> byExit = new LinkedHashMap<>();
        Map<String, Integer> exitCount = new LinkedHashMap<>();
        List<Double> means = new ArrayList<>();
        List<Double> wins = new ArrayList<>();
        int better = 0;
        for (Map.Entry<Long, RealCalibrationService.Ready> e : reals.entrySet()) {
            RealCalibrationService.Ready r = e.getValue();
            Map<String, Map<String, Map<String, Double>>> runs = done.getOrDefault(String.valueOf(e.getKey()), Map.of());
            Map<String, Map<String, Double>> base = runs.getOrDefault(WhatIfService.REAL, Map.of());
            Map<String, Map<String, Double>> var = runs.getOrDefault(VARIANT, Map.of());
            String crit = criterion(q, r.me);
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("partida", e.getKey());
            pm.put("data", r.date);
            pm.put("vitoria_real", r.won);
            pm.put("jogador", r.me);
            pm.put("criterio", crit);
            RealCalibrationService.Player me = r.players.stream().filter(p -> p.key.equals(r.me)).findFirst().orElse(null);
            pm.put("build_real", me == null ? List.of() : me.itemNames);
            pm.put("leitura", readings.get(e.getKey()));
            Map<String, Object> delta = new LinkedHashMap<>();
            for (String k : List.of(crit, "lado.vitoria", r.me + ".dano", r.me + ".sofrido", r.me + ".mortes")) {
                List<Double> d = new ArrayList<>();
                for (Map.Entry<String, Map<String, Double>> s : var.entrySet()) {
                    Map<String, Double> b = base.get(s.getKey());
                    if (b != null && b.get(k) != null && s.getValue().get(k) != null) {
                        d.add(s.getValue().get(k) - b.get(k));
                    }
                }
                delta.put(k, WhatIfService.summary(d));
            }
            pm.put("delta", delta);
            Object m = ((Map<String, Object>) delta.get(crit)).get("media");
            WhatIfService.Resolved read = readings.get(e.getKey());
            String exit = read == null ? null : read.saida;
            if (exit != null) {
                exitCount.merge(exit, 1, Integer::sum);
            }
            if (m instanceof Number) {
                double v = ((Number) m).doubleValue();
                means.add(v);
                if (exit != null) {
                    byExit.computeIfAbsent(exit, k -> new ArrayList<>()).add(v);
                }
                if (v > 0) {
                    better++;
                }
                pm.put("melhor", v > 0);
            }
            Object w = ((Map<String, Object>) delta.get("lado.vitoria")).get("media");
            if (w instanceof Number) {
                wins.add(((Number) w).doubleValue());
            }
            perMatch.add(pm);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modo", q.modo);
        out.put("sementes", q.sementes);
        out.put("criterio", "duelo".equals(q.modo) ? "jogador.vida" : "lado.vida");
        out.put("partidas", perMatch.size());
        out.put("melhores", better);
        out.put("delta", WhatIfService.summary(means));
        out.put("delta_vitoria", WhatIfService.summary(wins));
        out.put("por_partida", perMatch);
        List<Map<String, Object>> exits = new ArrayList<>();
        exitCount.forEach((k, n) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("saida", k);
            x.put("partidas", n);
            x.put("delta", WhatIfService.summary(byExit.getOrDefault(k, List.of())));
            exits.add(x);
        });
        out.put("por_saida", exits);
        List<Map<String, Object>> skipped = new ArrayList<>();
        errors.forEach((k, v) -> skipped.add(Map.of("partida", k, "motivo", v)));
        out.put("puladas", skipped);
        out.put("aviso", "Cada partida compara a build aplicada com a simulação da build real nas mesmas sementes (Δ pareado). "
                + "O intervalo do resumo é sobre as partidas (a média de cada uma).");
        return out;
    }

    // ------------------------------------------------------------------ the rows

    public Map<String, Object> row(long id) {
        Map<String, Object> r = new LinkedHashMap<>(jdbc.queryForMap("SELECT * FROM aplicacao_partida WHERE id = ?", id));
        r.put("pedido", UserPathService.read(r.get("pedido")));
        r.put("resultado", UserPathService.read(r.get("resultado")));
        r.remove("parcial");
        if ("rodando".equals(r.get("estado")) && !running.containsKey(id)) {
            r.put("estado", "interrompida");
        }
        return r;
    }

    /** A build's or a guide's applications, newest first, with their summaries ("N partidas, Δ X"). */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> list(String kind, long targetId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long id : jdbc.queryForList("SELECT id FROM aplicacao_partida WHERE alvo_tipo = ? AND alvo_id = ? ORDER BY id DESC", Long.class, kind, targetId)) {
            Map<String, Object> r = row(id);
            Map<String, Object> res = (Map<String, Object>) r.remove("resultado");
            if (res != null && !res.isEmpty()) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("partidas", res.get("partidas"));
                s.put("melhores", res.get("melhores"));
                s.put("delta", res.get("delta"));
                s.put("delta_vitoria", res.get("delta_vitoria"));
                s.put("criterio", res.get("criterio"));
                r.put("resumo", s);
            }
            out.add(r);
        }
        return out;
    }

    public void delete(long id) {
        cancel(id);
        jdbc.update("DELETE FROM aplicacao_partida_jogo WHERE aplicacao_id = ?", id);
        jdbc.update("DELETE FROM aplicacao_partida WHERE id = ?", id);
    }

    private static String now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
