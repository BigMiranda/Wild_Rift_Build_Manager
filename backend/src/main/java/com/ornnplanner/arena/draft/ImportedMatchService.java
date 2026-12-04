package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Rodada 23, part 4: the end of a match brought into the app. Screenshots sent by the user or the collector's folders
 * (tools/coletor, run here only when the user starts it, after the risk warning) are read by tools/leitor into a compact
 * record; the user confirms the champions and the result before it is saved (tables partida_importada and
 * partida_importada_jogador). The collector's profile link lives in the user's own folder, never in the database.
 * A match is one record by its date and time (read from the history row, `data_hora`): saving it from another folder
 * replaces the older record; its type (`tipo`) keeps the queues apart.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ImportedMatchService {

    private static final ObjectMapper JSON = new ObjectMapper();

    public static class Job {
        public long id;
        public String state = "rodando";
        public List<String> log = new ArrayList<>();
        public String error;
        @com.fasterxml.jackson.annotation.JsonIgnore   // the job is polled while it runs: the process is not JSON
        public volatile Process process;
    }

    private final JdbcTemplate jdbc;
    private final Path root;
    private final String python;
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "fim-da-partida");
        t.setDaemon(true);
        return t;
    });

    public ImportedMatchService(JdbcTemplate jdbc, @Value("${planner.project-root:..}") String root,
                                @Value("${planner.python:python}") String python) {
        this.jdbc = jdbc;
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.python = python;
    }

    Path collected() {
        return root.resolve("capturas").resolve("coletadas");
    }

    Path sent() {
        return root.resolve("capturas").resolve("enviadas");
    }

    // ------------------------------------------------------------------ the folders

    /** Every folder with screens (collected or sent): read or not, imported or not. */
    public List<Map<String, Object>> folders() throws IOException {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Long> imported = new LinkedHashMap<>();
        Map<String, Long> byDate = new LinkedHashMap<>();
        jdbc.query("SELECT id, pasta, data_hora FROM partida_importada", rs -> {
            imported.put(rs.getString("pasta"), rs.getLong("id"));
            if (rs.getString("data_hora") != null) {
                byDate.put(rs.getString("data_hora"), rs.getLong("id"));
            }
        });
        Map<String, Integer> dates = new LinkedHashMap<>();
        for (Path base : List.of(collected(), sent())) {
            if (!Files.isDirectory(base)) {
                continue;
            }
            try (var st = Files.list(base)) {
                for (Path p : (Iterable<Path>) st.sorted()::iterator) {
                    if (!Files.isDirectory(p) || !Files.exists(p.resolve("manifesto.json")) && !base.equals(sent())
                            || p.getFileName().toString().equals("titulos")) {
                        continue;   // "titulos" holds the Dados columns' titles (coletor.py titulos), not a match
                    }
                    Map<String, Object> m = new LinkedHashMap<>();
                    String key = root.relativize(p).toString().replace('\\', '/');
                    m.put("pasta", key);
                    m.put("origem", base.equals(sent()) ? "prints" : "coletor");
                    m.put("lida", Files.exists(p.resolve("dados.json")));
                    Map<String, Object> man = manifest(p);
                    Object date = man.get("data_hora");
                    m.put("data_hora", date);
                    m.put("tipo", man.get("tipo"));
                    Long id = imported.get(key);
                    m.put("importada", id != null ? id : date != null ? byDate.get(String.valueOf(date)) : null);
                    if (date != null) {
                        dates.merge(String.valueOf(date), 1, Integer::sum);
                    }
                    out.add(m);
                }
            }
        }
        // the same match collected twice (or sent and collected): the later folders say so
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (Map<String, Object> m : out) {
            Object date = m.get("data_hora");
            if (date != null && dates.getOrDefault(String.valueOf(date), 0) > 1) {
                m.put("repetida", seen.merge(String.valueOf(date), 1, Integer::sum) > 1);
            }
        }
        return out;
    }

    /** The folder's manifest (the collector's: when, the match's date and type); empty for sent screenshots. */
    private Map<String, Object> manifest(Path p) {
        try {
            Path f = p.resolve("manifesto.json");
            if (Files.exists(f)) {
                return JSON.readValue(Files.readString(f, StandardCharsets.UTF_8), new TypeReference<Map<String, Object>>() { });
            }
        } catch (IOException e) {
            // an unreadable manifest is a folder without date
        }
        return Map.of();
    }

    private Path folder(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root.resolve("capturas")) || !Files.isDirectory(p)) {
            throw new IllegalArgumentException("Pasta desconhecida: " + key);
        }
        return p;
    }

    /** The folder's record (reading it first when it has none). */
    public Map<String, Object> read(String key, boolean again) throws IOException, InterruptedException {
        Path p = folder(key);
        if (again || !Files.exists(p.resolve("dados.json"))) {
            boolean sentPrints = !Files.exists(p.resolve("manifesto.json"));
            run(List.of(python, root.resolve("tools/leitor/ler_print.py").toString(), sentPrints ? "identificar" : "ler", p.toString()), null);
        }
        return JSON.readValue(Files.readString(p.resolve("dados.json"), StandardCharsets.UTF_8), new TypeReference<Map<String, Object>>() { });
    }

    /** Screenshots sent by the user: a new folder of capturas/enviadas, identified and read. */
    public Map<String, Object> receive(Map<String, byte[]> files) throws IOException, InterruptedException {
        Path p = sent().resolve(Instant.now().toString().replace(':', '-').replace('.', '-'));
        Files.createDirectories(p);
        for (Map.Entry<String, byte[]> f : files.entrySet()) {
            String name = Path.of(f.getKey()).getFileName().toString().replaceAll("[^A-Za-z0-9._-]", "_");
            Files.write(p.resolve("enviada-" + name), f.getValue());
        }
        return read(root.relativize(p).toString().replace('\\', '/'), true);
    }

    // ------------------------------------------------------------------ saving

    public static class Save {
        public String pasta;
        /** a1..a5, i1..i5 -> champion (confirmed by the user). */
        public Map<String, String> campeoes = new LinkedHashMap<>();
        public String resultado;
        public String meuLado = "a";
        public Integer meuIndice;
        public String nota;
    }

    /** The confirmed match: the record and the ten players (their numbers by view and column). */
    @SuppressWarnings("unchecked")
    public long save(Save s) throws IOException, InterruptedException {
        Map<String, Object> d = read(s.pasta, false);
        Map<String, Object> man = manifest(folder(s.pasta));
        Object date = d.getOrDefault("data_hora", man.get("data_hora"));
        Object kind = d.getOrDefault("tipo", man.get("tipo"));
        // one record per match: the same folder, or the same match (its date and time) from another folder
        String same = "SELECT id FROM partida_importada WHERE pasta = ?" + (date != null ? " OR data_hora = ?" : "");
        Object[] sameArgs = date != null ? new Object[] {s.pasta, date} : new Object[] {s.pasta};
        jdbc.update("DELETE FROM partida_importada_jogador WHERE partida_id IN (" + same + ")", sameArgs);
        jdbc.update("DELETE FROM partida_importada WHERE id IN (" + same + ")", sameArgs);
        jdbc.update("INSERT INTO partida_importada (pasta, origem, coletado_em, data_hora, tipo, lido_em, resultado, meu_lado, meu_indice, graficos, nota, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", s.pasta, s.pasta.contains("enviadas") ? "prints" : "coletor",
                d.get("coletado_em"), date, kind, d.get("lido_em"), s.resultado, s.meuLado, s.meuIndice, JSON.writeValueAsString(d.get("graficos")),
                s.nota, Instant.now().toString());
        long id = jdbc.queryForObject("SELECT id FROM partida_importada WHERE pasta = ?", Long.class, s.pasta);
        Map<String, Object> views = (Map<String, Object>) d.getOrDefault("dados", Map.of());
        for (String side : List.of("a", "i")) {
            for (int n = 1; n <= 5; n++) {
                String key = side + n;
                Map<String, Object> measures = new LinkedHashMap<>();
                for (Map.Entry<String, Object> v : views.entrySet()) {
                    List<Map<String, Object>> cells = (List<Map<String, Object>>) ((Map<String, Object>) v.getValue()).get(key);
                    if (cells == null) {
                        continue;
                    }
                    Map<String, Object> cols = new LinkedHashMap<>();
                    for (Map<String, Object> c : cells) {
                        Map<String, Object> x = new LinkedHashMap<>();
                        x.put("valor", c.get("valor"));
                        x.put("pct", c.get("pct"));
                        cols.put(String.valueOf(c.get("coluna")), x);
                    }
                    measures.put(v.getKey(), cols);
                }
                Map<String, Object> tips = tips((Map<String, Object>) d.get("dicas"), key, s.campeoes);
                if (!tips.isEmpty()) {
                    measures.put("dicas", tips);
                }
                jdbc.update("INSERT INTO partida_importada_jogador (partida_id, lado, n, campeao, medidas) VALUES (?, ?, ?, ?, ?)", id, side, n,
                        s.campeoes.get(key), JSON.writeValueAsString(measures));
            }
        }
        return id;
    }

    /**
     * A player's tooltips (the reader's "dicas", Rodada 23 part 4.c): view -> column title -> the opponent rows (who,
     * with the confirmed champion, the number, and for the damage bars its split by type) or the labeled numbers. A
     * tooltip saved twice by the collector ("repetida_de") is left out.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> tips(Map<String, Object> all, String player, Map<String, String> champions) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> mine = all == null ? null : (Map<String, Object>) all.get(player);
        if (mine == null) {
            return out;
        }
        for (Map.Entry<String, Object> view : mine.entrySet()) {
            Map<String, Object> cols = new LinkedHashMap<>();
            for (Map.Entry<String, Object> col : ((Map<String, Object>) view.getValue()).entrySet()) {
                Map<String, Object> tip = (Map<String, Object>) col.getValue();
                if (tip.get("repetida_de") != null) {
                    continue;
                }
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("tipo", tip.get("tipo"));
                if (tip.get("valores") != null) {
                    x.put("valores", tip.get("valores"));
                }
                if (tip.get("linhas") != null) {
                    List<Map<String, Object>> rows = new ArrayList<>();
                    for (Map<String, Object> r : (List<Map<String, Object>>) tip.get("linhas")) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("jogador", r.get("jogador"));
                        row.put("campeao", r.get("jogador") == null ? null : champions.get(String.valueOf(r.get("jogador"))));
                        row.put("valor", r.get("valor"));
                        if (r.get("dano") != null) {
                            row.put("dano", r.get("dano"));
                        }
                        rows.add(row);
                    }
                    x.put("linhas", rows);
                }
                if (tip.get("confere") != null) {
                    x.put("confere", tip.get("confere"));
                }
                cols.put(col.getKey(), x);
            }
            if (!cols.isEmpty()) {
                out.put(view.getKey(), cols);
            }
        }
        return out;
    }

    public List<Map<String, Object>> imported(String champion, String result) {
        return imported(champion, result, null);
    }

    /** The imported matches, newest first (by the match's date, else when collected), by champion, result and type. */
    public List<Map<String, Object>> imported(String champion, String result, String kind) {
        StringBuilder sql = new StringBuilder("SELECT p.id, p.pasta, p.coletado_em, p.data_hora, p.tipo, p.resultado, p.meu_lado, p.meu_indice, "
                + "(SELECT group_concat(campeao, ', ') FROM partida_importada_jogador j WHERE j.partida_id = p.id AND j.lado = 'a') aliados, "
                + "(SELECT group_concat(campeao, ', ') FROM partida_importada_jogador j WHERE j.partida_id = p.id AND j.lado = 'i') inimigos "
                + "FROM partida_importada p WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (champion != null && !champion.isBlank()) {
            sql.append(" AND EXISTS (SELECT 1 FROM partida_importada_jogador j WHERE j.partida_id = p.id AND j.campeao = ?)");
            args.add(champion);
        }
        if (result != null && !result.isBlank()) {
            sql.append(" AND p.resultado = ?");
            args.add(result);
        }
        if (kind != null && !kind.isBlank()) {
            sql.append(" AND p.tipo = ?");
            args.add(kind);
        }
        sql.append(" ORDER BY coalesce(p.data_hora, p.coletado_em) DESC, p.id DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Map<String, Object> match(long id) {
        Map<String, Object> m = new LinkedHashMap<>(jdbc.queryForMap("SELECT * FROM partida_importada WHERE id = ?", id));
        m.put("jogadores", jdbc.queryForList("SELECT lado, n, campeao, medidas FROM partida_importada_jogador WHERE partida_id = ? ORDER BY lado, n", id));
        return m;
    }

    // ------------------------------------------------------------------ the collector

    /** The collector's check (adb, phone, game, config, references), one JSON line from tools/coletor. */
    public Map<String, Object> check() throws IOException, InterruptedException {
        String line = run(List.of(python, root.resolve("tools/coletor/coletor.py").toString(), "verificar"), null);
        String last = line.trim().isEmpty() ? "{}" : line.trim().substring(line.trim().lastIndexOf('\n') + 1);
        return JSON.readValue(last, new TypeReference<Map<String, Object>>() { });
    }

    /** Collects the new matches (the phone, over adb) and reads them; the log as it goes. */
    public Job collect(int limit, boolean history) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        jobs.put(j.id, j);
        runner.submit(() -> {
            try {
                List<String> cmd = new ArrayList<>(List.of(python, "-u", root.resolve("tools/coletor/coletor.py").toString(), "coletar",
                        "--limite", String.valueOf(Math.max(1, limit))));
                if (history) {
                    cmd.add("--historico");
                }
                run(cmd, j);
                run(List.of(python, "-u", root.resolve("tools/leitor/ler_print.py").toString(), "ler-tudo"), j);
                j.state = "pronto";
            } catch (Exception e) {
                if (!"parado".equals(j.state)) {   // stopped by the user: the killed process is not an error
                    j.state = "erro";
                    j.error = e.getMessage();
                }
            }
        });
        return j;
    }

    public Job job(long id) {
        return jobs.get(id);
    }

    public void stop(long id) {
        Job j = jobs.get(id);
        if (j != null && j.process != null) {
            j.process.destroy();
            j.state = "parado";
        }
    }

    /** Runs a tool from the project's root; its output (also to the job's log). Fails on a non-zero exit. */
    String run(List<String> cmd, Job job) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).redirectErrorStream(true);
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        Process p = pb.start();
        if (job != null) {
            job.process = p;
        }
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                out.append(line).append('\n');
                if (job != null) {
                    job.log.add(line);
                }
            }
        }
        int code = p.waitFor();
        if (code != 0) {
            throw new IOException("A ferramenta parou (" + code + "): " + out.toString().trim());
        }
        return out.toString();
    }

    // ------------------------------------------------------------------ the user's config (outside the project)

    /** %APPDATA%/wrbm-coletor/config.yml (or ~/.config): the profile link and the retention. */
    Path config() {
        String env = System.getenv("COLETOR_CONFIG");
        if (env != null) {
            return Path.of(env);
        }
        String appdata = System.getenv("APPDATA");
        Path base = appdata != null ? Path.of(appdata) : Path.of(System.getProperty("user.home"), ".config");
        return base.resolve("wrbm-coletor").resolve("config.yml");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> readConfig() throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        Path c = config();
        out.put("caminho", c.toString());
        if (Files.exists(c)) {
            Object y = new Yaml().load(Files.readString(c, StandardCharsets.UTF_8));
            if (y instanceof Map) {
                out.putAll((Map<String, Object>) y);
            }
        }
        return out;
    }

    public Map<String, Object> writeConfig(String link, Integer retention, String serial) throws IOException {
        Path c = config();
        Files.createDirectories(c.getParent());
        StringBuilder sb = new StringBuilder("# Fora do projeto: o perfil que o coletor abre (escrito pelo app, Draft e partida › Fim da partida).\n");
        if (link != null && !link.isBlank()) {
            sb.append("link_perfil: ").append(link.trim()).append('\n');
        }
        if (retention != null) {
            sb.append("retencao_dias: ").append(retention).append('\n');
        }
        if (serial != null && !serial.isBlank()) {
            sb.append("serial: ").append(serial.trim()).append('\n');
        }
        Files.writeString(c, sb.toString(), StandardCharsets.UTF_8);
        return readConfig();
    }
}
