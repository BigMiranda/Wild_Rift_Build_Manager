package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The user's elo per account: the profile's "Estatísticas da temporada" screen, captured by the collector at the start
 * of each collection (tools/coletor/elo.py reads it into capturas/coletadas/elo/elo.json) and kept here, one row per
 * account, capture and queue (table elo_conta, never exported). A match's elo is its account's in its queue at the
 * first capture after it (the elo the match left).
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class AccountRankService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    public static final List<String> QUEUES = List.of("ranqueada", "lendaria");
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V"};

    private final JdbcTemplate jdbc;
    private final Path root;
    private final String python;

    public AccountRankService(JdbcTemplate jdbc, @Value("${planner.project-root:..}") String root,
                              @Value("${planner.python:python}") String python) {
        this.jdbc = jdbc;
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.python = python;
    }

    Path file() {
        return root.resolve("capturas").resolve("coletadas").resolve("elo").resolve("elo.json");
    }

    /** Brings the collector's captures into the table (a capture read again takes its new reading). Returns the rows that changed. */
    @SuppressWarnings("unchecked")
    public synchronized int importCaptures() throws IOException {
        Path f = file();
        if (!Files.exists(f)) {
            return 0;
        }
        List<Map<String, Object>> items = JSON.readValue(f.toFile(), new TypeReference<List<Map<String, Object>>>() { });
        int n = 0;
        for (Map<String, Object> it : items) {
            Map<String, Object> reading = (Map<String, Object>) it.get("leitura");
            if (reading == null) {
                continue;
            }
            for (String q : QUEUES) {
                Map<String, Object> row = (Map<String, Object>) reading.get(q);
                if (row == null) {
                    continue;
                }
                // a capture read again (elo.py reler) takes its new reading; an unchanged one changes nothing
                n += jdbc.update("INSERT INTO elo_conta (conta, coletado_em, fila, temporada, elo, divisao, pontos, partidas, vitorias_pct, arquivo)"
                                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (conta, coletado_em, fila) DO UPDATE SET"
                                + " temporada = excluded.temporada, elo = excluded.elo, divisao = excluded.divisao, pontos = excluded.pontos,"
                                + " partidas = excluded.partidas, vitorias_pct = excluded.vitorias_pct, arquivo = excluded.arquivo"
                                + " WHERE elo_conta.temporada IS NOT excluded.temporada OR elo_conta.elo IS NOT excluded.elo"
                                + " OR elo_conta.divisao IS NOT excluded.divisao OR elo_conta.pontos IS NOT excluded.pontos"
                                + " OR elo_conta.partidas IS NOT excluded.partidas OR elo_conta.vitorias_pct IS NOT excluded.vitorias_pct",
                        String.valueOf(it.getOrDefault("conta", "principal")), String.valueOf(it.get("coletado_em")), q,
                        reading.get("temporada"), row.get("elo"), row.get("divisao"), row.get("pontos"), row.get("partidas"),
                        row.get("vitorias_pct"), it.get("arquivo"));
            }
        }
        return n;
    }

    /** "Mestre II" from the tier and the division. */
    public static String label(Object tier, Object division) {
        if (tier == null) {
            return null;
        }
        int d = division instanceof Number ? ((Number) division).intValue() : 0;
        return tier + (d >= 1 && d <= 5 ? " " + ROMAN[d - 1] : "");
    }

    private static Map<String, Object> shown(Map<String, Object> r) {
        Map<String, Object> x = new LinkedHashMap<>(r);
        x.put("rotulo", label(r.get("elo"), r.get("divisao")));
        x.put("sem_nome", r.get("elo") != null && String.valueOf(r.get("elo")).matches("(elo|temporada)-\\d+"));
        return x;
    }

    /** Every capture, by account (newest first), with the latest per queue; and the labels still to name. */
    public Map<String, Object> history() {
        Map<String, Object> accounts = new LinkedHashMap<>();
        List<String> unnamed = new ArrayList<>();
        for (Map<String, Object> r : jdbc.queryForList("SELECT * FROM elo_conta ORDER BY conta, coletado_em DESC, fila")) {
            Map<String, Object> x = shown(r);
            @SuppressWarnings("unchecked")
            Map<String, Object> acc = (Map<String, Object>) accounts.computeIfAbsent(String.valueOf(r.get("conta")), k -> {
                Map<String, Object> a = new LinkedHashMap<>();
                a.put("atual", new LinkedHashMap<String, Object>());
                a.put("historico", new ArrayList<Map<String, Object>>());
                return a;
            });
            @SuppressWarnings("unchecked")
            Map<String, Object> now = (Map<String, Object>) acc.get("atual");
            now.putIfAbsent(String.valueOf(r.get("fila")), x);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> hist = (List<Map<String, Object>>) acc.get("historico");
            hist.add(x);
            for (Object v : List.of(String.valueOf(r.get("elo")), String.valueOf(r.get("temporada")))) {
                if (String.valueOf(v).matches("(elo|temporada)-\\d+") && !unnamed.contains(String.valueOf(v))) {
                    unnamed.add(String.valueOf(v));
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("contas", accounts);
        out.put("sem_nome", unnamed);
        return out;
    }

    /**
     * Each account's ranks now, the one captured last first, as the OBS scene shows them out of a match: {conta, coletado_em,
     * filas: queue -> {rotulo, pontos, partidas, vitorias_pct, vitorias, derrotas, exato}}. A label still to name takes the
     * newest named one of the same queue, season and points; else it stays out (null).
     */
    public List<Map<String, Object>> standing() {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Map<String, Object>> byAccount = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM elo_conta ORDER BY coletado_em DESC, id DESC");
        for (Map<String, Object> r : rows) {
            Map<String, Object> acc = byAccount.computeIfAbsent(String.valueOf(r.get("conta")), k -> {
                Map<String, Object> a = new LinkedHashMap<>();
                a.put("conta", k);
                a.put("coletado_em", r.get("coletado_em"));
                a.put("filas", new LinkedHashMap<String, Object>());
                out.add(a);
                return a;
            });
            @SuppressWarnings("unchecked")
            Map<String, Object> queues = (Map<String, Object>) acc.get("filas");
            String queue = String.valueOf(r.get("fila"));
            if (queues.containsKey(queue)) {
                continue;
            }
            Map<String, Object> q = new LinkedHashMap<>();
            Map<String, Object> named = unnamed(r) ? rows.stream().filter(x -> !unnamed(x) && x.get("elo") != null
                    && java.util.stream.Stream.of("conta", "fila", "temporada", "pontos").allMatch(k -> java.util.Objects.equals(x.get(k), r.get(k))))
                    .findFirst().orElse(null) : r;
            q.put("rotulo", named == null ? null : label(named.get("elo"), named.get("divisao")));
            q.put("pontos", r.get("pontos"));
            q.put("partidas", r.get("partidas"));
            q.put("vitorias_pct", r.get("vitorias_pct"));
            if (r.get("partidas") != null && r.get("vitorias_pct") != null) {
                int games = ((Number) r.get("partidas")).intValue();
                int[] wins = wins(games, ((Number) r.get("vitorias_pct")).intValue());
                if (wins != null) {
                    int w = (wins[0] + wins[1]) / 2;
                    q.put("vitorias", w);
                    q.put("derrotas", games - w);
                    q.put("exato", wins[0] == wins[1]);
                }
            }
            queues.put(queue, q);
        }
        return out;
    }

    private static boolean unnamed(Map<String, Object> r) {
        return r.get("elo") != null && String.valueOf(r.get("elo")).matches("elo-\\d+");
    }

    /** The fewest and the most wins the screen's rate allows (the game cuts the decimals: 6 of 11 shows 54%), or null when none fits. */
    static int[] wins(int games, int rate) {
        int lo = (games * rate + 99) / 100;
        int hi = Math.min(games, (games * (rate + 1) + 99) / 100 - 1);
        return games <= 0 || lo > hi ? null : new int[]{lo, hi};
    }

    /** The queue of a match's type: "Ranqueadas Lendárias" → lendaria, "Ranqueadas" → ranqueada, else none. */
    public static String queueOf(Object kind) {
        if (kind == null) {
            return null;
        }
        String k = String.valueOf(kind).toLowerCase();
        return k.contains("lendári") || k.contains("lendari") ? "lendaria" : k.contains("ranqueada") ? "ranqueada" : null;
    }

    /** The elo of each match (id → its account's in its queue at the first capture after it), for the list. */
    public Map<Long, Map<String, Object>> forMatches(List<Map<String, Object>> matches) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM elo_conta ORDER BY coletado_em");
        Map<Long, Map<String, Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> m : matches) {
            String q = queueOf(m.get("tipo"));
            Object when = m.get("data_hora");
            if (q == null || when == null) {
                continue;
            }
            String account = m.get("conta") == null ? "principal" : String.valueOf(m.get("conta"));
            for (Map<String, Object> r : rows) {
                if (account.equals(r.get("conta")) && q.equals(r.get("fila")) && String.valueOf(r.get("coletado_em")).compareTo(String.valueOf(when)) >= 0) {
                    Map<String, Object> x = shown(r);
                    out.put(((Number) m.get("id")).longValue(), x);
                    break;
                }
            }
        }
        return out;
    }

    /** Names a label seen for the first time ("elo-3" → "Grão-Mestre"): the catalog (elo.py nomear), elo.json and here. */
    public Map<String, Object> rename(String from, String to) throws IOException, InterruptedException {
        if (from == null || !from.matches("(elo|temporada)-\\d+") || to == null || to.isBlank()) {
            throw new IllegalArgumentException("Diga o rótulo (elo-N) e o nome.");
        }
        ProcessBuilder pb = new ProcessBuilder(python, root.resolve("tools/coletor/elo.py").toString(), "nomear", from, to.trim())
                .directory(root.toFile()).redirectErrorStream(true);
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        Process p = pb.start();
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                out.append(line).append('\n');
            }
        }
        if (p.waitFor() != 0) {
            throw new IOException(out.toString().trim());
        }
        int n = jdbc.update("UPDATE elo_conta SET elo = ? WHERE elo = ?", to.trim(), from)
                + jdbc.update("UPDATE elo_conta SET temporada = ? WHERE temporada = ?", to.trim(), from);
        return Map.of("linhas", n);
    }

    /** The image of a label still to name (tools/coletor/referencias/elo-N.png). */
    public Path labelImage(String name) {
        if (name == null || !name.matches("(elo|temporada)-\\d+")) {
            return null;
        }
        Path p = root.resolve("tools/coletor/referencias").resolve(name + ".png");
        return Files.exists(p) ? p : null;
    }
}
