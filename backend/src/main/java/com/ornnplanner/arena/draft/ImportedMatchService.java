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
 * A match is one record by its account and its date and time (read from the history row, `data_hora`): saving it from
 * another folder replaces the older record; its type (`tipo`) keeps the queues apart. Two accounts with a match in the
 * same minute played the same one only when the ten players' gold says so ({@link #sameGolds}): a colleague's match (an
 * account of the config's `colegas`, collected with their permission, `colega` = 1) never takes the place of the user's.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ImportedMatchService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    public static class Job {
        public long id;
        public String state = "rodando";
        public List<String> log = new ArrayList<>();
        public String error;
        @com.fasterxml.jackson.annotation.JsonIgnore   // the job is polled while it runs: the process is not JSON
        public volatile Process process;
    }

    static final List<String> KEYS = List.of("a1", "a2", "a3", "a4", "a5", "i1", "i2", "i3", "i4", "i5");
    /** A followed match and the imported one are the same when their starts are this close (minutes). */
    static final long LINK_MINUTES = 60;

    private final JdbcTemplate jdbc;
    private final LiveGameRepository games;
    private final WinFactorsService winFactors;
    private final PatchCalendar calendar = PatchCalendar.load();
    private final Path root;
    private final String python;
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    /** One at a time: the portraits' references (capturas/retratos/indice.json) are written by each run. */
    private final ExecutorService teacher = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "retratos-referencias");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "fim-da-partida");
        t.setDaemon(true);
        return t;
    });

    private final AccountRankService ranks;

    public ImportedMatchService(JdbcTemplate jdbc, LiveGameRepository games, WinFactorsService winFactors, AccountRankService ranks,
                                @Value("${planner.project-root:..}") String root, @Value("${planner.python:python}") String python) {
        this.jdbc = jdbc;
        this.ranks = ranks;
        this.games = games;
        this.winFactors = winFactors;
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
        Map<String, List<Map<String, Object>>> byDate = new LinkedHashMap<>();
        for (Map<String, Object> r : jdbc.queryForList("SELECT id, pasta, data_hora, conta FROM partida_importada")) {
            imported.put(String.valueOf(r.get("pasta")), ((Number) r.get("id")).longValue());
            if (r.get("data_hora") != null) {
                byDate.computeIfAbsent(String.valueOf(r.get("data_hora")), k -> new ArrayList<>()).add(r);
            }
        }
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
                    String account = accountOf(man);
                    m.put("conta", account);
                    m.put("colega", isFriend(man) ? 1 : null);
                    Long id = imported.get(key);
                    if (id == null && date != null) {
                        id = recordOf(p, account, isFriend(man), byDate.getOrDefault(String.valueOf(date), List.of()));
                    }
                    m.put("importada", id);
                    if (date != null) {
                        dates.merge(matchKey(date, account), 1, Integer::sum);
                    }
                    out.add(m);
                }
            }
        }
        // the same match collected twice (or sent and collected): the later folders say so
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (Map<String, Object> m : out) {
            Object date = m.get("data_hora");
            String key = date == null ? null : matchKey(date, (String) m.get("conta"));
            if (key != null && dates.getOrDefault(key, 0) > 1) {
                m.put("repetida", seen.merge(key, 1, Integer::sum) > 1);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the same match, or two in the same minute

    /** How many of the ten golds must be the same for two readings to be of one match (a misread cell or two forgiven). */
    static final int SAME_GOLDS = 8;

    /** The account of a collected folder (null = the main one, as in the database). */
    static String accountOf(Map<String, Object> manifest) {
        Object a = manifest.get("conta");
        return a == null || String.valueOf(a).isBlank() || "principal".equals(a) ? null : String.valueOf(a);
    }

    /** Whether the folder came from a colleague's account (coletor.py writes it: the config's `colegas`). */
    static boolean isFriend(Map<String, Object> manifest) {
        return Boolean.TRUE.equals(manifest.get("colega")) && accountOf(manifest) != null;
    }

    private static String matchKey(Object date, String account) {
        return date + "|" + (account == null ? "" : account);
    }

    /**
     * The record this unimported folder is already in, among the ones of its minute: its own account's, or another's of
     * the very same match. The user's own folder over a colleague's record is still to import: it takes the record over.
     */
    private Long recordOf(Path folder, String account, boolean friend, List<Map<String, Object>> sameMinute) {
        Map<String, Integer> golds = null;
        for (Map<String, Object> r : sameMinute) {
            long id = ((Number) r.get("id")).longValue();
            if (java.util.Objects.equals(account, r.get("conta"))) {
                return id;
            }
            if (golds == null) {
                golds = folderGolds(folder);
            }
            if (sameGolds(golds, recordGolds(id)) && (friend || !friendRecord(id))) {
                return id;
            }
        }
        return null;
    }

    private boolean friendRecord(long id) {
        return !jdbc.queryForList("SELECT id FROM partida_importada WHERE id = ? AND colega = 1", id).isEmpty();
    }

    /** Whether two readings are of one match: the same golds, in any order (seen from the other team the sides swap). */
    static boolean sameGolds(Map<String, Integer> a, Map<String, Integer> b) {
        List<Integer> left = new ArrayList<>(b.values());
        int same = 0;
        for (Integer g : a.values()) {
            same += left.remove(g) ? 1 : 0;
        }
        return same >= SAME_GOLDS;
    }

    /** Player (a1..i5) -> total gold, of a read folder; empty when it was not read. */
    @SuppressWarnings("unchecked")
    private Map<String, Integer> folderGolds(Path folder) {
        try {
            Path f = folder.resolve("dados.json");
            return !Files.exists(f) ? Map.of()
                    : golds(JSON.readValue(Files.readString(f, StandardCharsets.UTF_8), new TypeReference<Map<String, Object>>() { }));
        } catch (IOException e) {
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Integer> golds(Map<String, Object> reading) {
        Map<String, Integer> out = new LinkedHashMap<>();
        Object general = reading.get("dados") instanceof Map ? ((Map<String, Object>) reading.get("dados")).get("geral") : null;
        if (general instanceof Map) {
            for (String k : KEYS) {
                Object cells = ((Map<String, Object>) general).get(k);
                for (Object c : cells instanceof List ? (List<Object>) cells : List.of()) {
                    Object v = GOLD.equals(((Map<String, Object>) c).get("coluna")) ? ((Map<String, Object>) c).get("valor") : null;
                    if (v instanceof Number) {
                        out.put(k, ((Number) v).intValue());
                    }
                }
            }
        }
        return out;
    }

    static final String GOLD = "Total de ouro";

    /** As {@link #golds}, of a saved record. */
    private Map<String, Integer> recordGolds(long id) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map<String, Object> p : jdbc.queryForList("SELECT lado, n, medidas FROM partida_importada_jogador WHERE partida_id = ?", id)) {
            try {
                com.fasterxml.jackson.databind.JsonNode v = JSON.readTree(String.valueOf(p.get("medidas"))).path("geral").path(GOLD).path("valor");
                if (v.isNumber()) {
                    out.put(p.get("lado") + String.valueOf(p.get("n")), v.asInt());
                }
            } catch (IOException e) {
                // a player without numbers says nothing about the match
            }
        }
        return out;
    }

    /** Whether the user worked on this record (the form, a path, a simulation...): it is not written over. */
    private boolean hasUsersWork(long id) {
        for (RealMatchScreenService.Table t : RealMatchScreenService.TABLES) {
            if (!t.name.startsWith("partida_importada") && !"partida_item_simulado".equals(t.name)
                    && !jdbc.queryForList("SELECT 1 FROM " + t.name + " WHERE " + t.join + " = ? LIMIT 1", id).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The user's own folder of a match a colleague's record already holds, with the user's work on it: the record stays
     * (its players' keys are what the work points to) and only learns who the user is in it, by their gold.
     */
    private boolean claim(long id, Save s, Map<String, Integer> golds, String account) {
        Integer mine = s.meuIndice == null ? null : golds.get(s.meuLado + s.meuIndice);
        List<String> at = new ArrayList<>();
        recordGolds(id).forEach((k, g) -> {
            if (g.equals(mine)) {
                at.add(k);
            }
        });
        if (at.size() != 1) {
            return false;
        }
        jdbc.update("UPDATE partida_importada SET meu_lado = ?, meu_indice = ?, resultado = coalesce(?, resultado), conta = ?, colega = NULL WHERE id = ?",
                at.get(0).substring(0, 1), Integer.valueOf(at.get(0).substring(1)), s.resultado, account, id);
        return true;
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
        /** a1..a5, i1..i5 -> champion (confirmed by the user, or the reader's suggestion in a batch import). */
        public Map<String, String> campeoes = new LinkedHashMap<>();
        public String resultado;
        public String meuLado = "a";
        public Integer meuIndice;
        public String nota;
        /** Rodada 24: the patch the user set (null = the calendar's, or the one the user set before). */
        public String patch;
        /** Rodada 24: false in the batch import (the champions are suggestions: "a conferir" / "a confirmar"). */
        public boolean confirmar = true;
        /** Rodada 24: the reader's suggestions (tools/leitor/partida.py), kept for the confirmation screen. */
        public Object sugestoes;
        /** Rodada 24 (review): with `confirmar` false, the players whose champion is confirmed (by the user or recognized). */
        public java.util.Set<String> confirmados;
    }

    /**
     * The match saved: the record and the ten players (their numbers by view and column). One record per match: an
     * earlier record of the same folder or the same date and time is updated in place (its id, its form and its link
     * stay); a second one is merged into it. Saved by the user, the filled champions become portrait references.
     */
    @SuppressWarnings("unchecked")
    public long save(Save s) throws IOException, InterruptedException {
        Map<String, Object> d = read(s.pasta, false);
        Map<String, Object> man = manifest(folder(s.pasta));
        Object date = d.getOrDefault("data_hora", man.get("data_hora"));
        Object kind = d.getOrDefault("tipo", man.get("tipo"));
        // the account it was collected from (the main one when the manifest says nothing: sent screenshots, old folders)
        String account = accountOf(man);
        boolean friend = isFriend(man);
        String same = "SELECT id, pasta, conta, colega, patch, patch_manual, sugestoes, live_game_id FROM partida_importada WHERE pasta = ?"
                + (date != null ? " OR data_hora = ?" : "") + " ORDER BY id";
        List<Map<String, Object>> found = new ArrayList<>();
        Map<String, Integer> golds = golds(d);
        for (Map<String, Object> r : date != null ? jdbc.queryForList(same, s.pasta, date) : jdbc.queryForList(same, s.pasta)) {
            long at = ((Number) r.get("id")).longValue();
            if (s.pasta.equals(r.get("pasta")) || java.util.Objects.equals(account, r.get("conta"))) {
                found.add(r);
            } else if (sameGolds(golds, recordGolds(at))) {
                boolean theirs = r.get("colega") != null;
                if (friend || !theirs) {
                    return at;   // the very same match, already here from the user's side (or from another account's)
                }
                if (hasUsersWork(at) && claim(at, s, golds, account)) {
                    return at;
                }
                jdbc.update("DELETE FROM partida_item_simulado WHERE partida_id = ?", at);   // by player key: the sides may swap
                found.add(r);    // the user's own side takes the colleague's record over
            }                    // else another match that started in the same minute: a record of its own
        }
        Map<String, Object> old = found.isEmpty() ? Map.of() : found.get(0);
        Long id = found.isEmpty() ? null : ((Number) old.get("id")).longValue();
        for (Map<String, Object> other : found.subList(Math.min(1, found.size()), found.size())) {
            long o = ((Number) other.get("id")).longValue();
            jdbc.update("UPDATE OR IGNORE partida_anotacao SET partida_id = ? WHERE partida_id = ?", id, o);
            jdbc.update("DELETE FROM partida_anotacao WHERE partida_id = ?", o);
            jdbc.update("DELETE FROM partida_importada_jogador WHERE partida_id = ?", o);
            jdbc.update("DELETE FROM partida_importada WHERE id = ?", o);
        }
        boolean all = KEYS.stream().allMatch(k -> filled(s.campeoes.get(k)));
        java.util.Set<String> confirmed = new java.util.HashSet<>();
        for (String k : KEYS) {
            if (filled(s.campeoes.get(k)) && (s.confirmar || s.confirmados != null && s.confirmados.contains(k))) {
                confirmed.add(k);
            }
        }
        String state = state(all, confirmed.size() == KEYS.size());
        boolean manual = s.patch != null && !s.patch.isBlank();
        boolean keptManual = !manual && old.get("patch_manual") != null && ((Number) old.get("patch_manual")).intValue() == 1;
        String patch = manual ? s.patch.trim() : keptManual ? (String) old.get("patch") : calendar.patchAt(date == null ? null : String.valueOf(date));
        String suggestions = s.sugestoes != null ? JSON.writeValueAsString(s.sugestoes) : (String) old.get("sugestoes");
        // a followed match is the user's: a colleague's match of the same hour is not it
        Long link = old.get("live_game_id") != null ? Long.valueOf(((Number) old.get("live_game_id")).longValue())
                : friend ? null : linkFor(date == null ? null : String.valueOf(date));
        Object[] values = {s.pasta, s.pasta.contains("enviadas") ? "prints" : "coletor", d.get("coletado_em"), date, kind, d.get("lido_em"), s.resultado,
                s.meuLado, s.meuIndice, JSON.writeValueAsString(d.get("graficos")), s.nota, state, suggestions, patch, manual || keptManual ? 1 : null, link};
        String cols = "pasta = ?, origem = ?, coletado_em = ?, data_hora = ?, tipo = ?, lido_em = ?, resultado = ?, meu_lado = ?, meu_indice = ?, "
                + "graficos = ?, nota = ?, estado = ?, sugestoes = ?, patch = ?, patch_manual = ?, live_game_id = ?";
        if (id == null) {
            Object[] withDate = java.util.Arrays.copyOf(values, values.length + 1);
            withDate[values.length] = Instant.now().toString();
            jdbc.update("INSERT INTO partida_importada (pasta, origem, coletado_em, data_hora, tipo, lido_em, resultado, meu_lado, meu_indice, graficos, nota, "
                    + "estado, sugestoes, patch, patch_manual, live_game_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", withDate);
            id = jdbc.queryForObject("SELECT id FROM partida_importada WHERE pasta = ?", Long.class, s.pasta);
        } else {
            Object[] withId = java.util.Arrays.copyOf(values, values.length + 1);
            withId[values.length] = id;
            jdbc.update("UPDATE partida_importada SET " + cols + " WHERE id = ?", withId);
        }
        jdbc.update("UPDATE partida_importada SET conta = ?, colega = ? WHERE id = ?", account, friend ? 1 : null, id);
        jdbc.update("DELETE FROM partida_importada_jogador WHERE partida_id = ?", id);
        Map<String, Object> views = (Map<String, Object>) d.getOrDefault("dados", Map.of());
        List<Map<String, Object>> reports = reports(id);
        for (String side : List.of("a", "i")) {
            for (int n = 1; n <= 5; n++) {
                String key = side + n;
                Map<String, Object> measures = new LinkedHashMap<>();
                for (Map.Entry<String, Object> v : views.entrySet()) {
                    List<Map<String, Object>> cells = (List<Map<String, Object>>) ((Map<String, Object>) v.getValue()).get(key);
                    if (cells == null) {
                        continue;
                    }
                    Map<String, Object> cols2 = new LinkedHashMap<>();
                    for (Map<String, Object> c : cells) {
                        Map<String, Object> x = new LinkedHashMap<>();
                        x.put("valor", c.get("valor"));
                        x.put("pct", c.get("pct"));
                        cols2.put(String.valueOf(c.get("coluna")), x);
                    }
                    measures.put(v.getKey(), cols2);
                }
                Map<String, Object> tips = tips((Map<String, Object>) d.get("dicas"), key, s.campeoes);
                if (!tips.isEmpty()) {
                    measures.put("dicas", tips);
                }
                // Rodada 24, part 3: the end items, runes and spells read from the icons (tools/leitor/partida.py)
                Object gear = d.get("equipamento") instanceof Map ? ((Map<String, Object>) d.get("equipamento")).get(key) : null;
                if (gear != null) {
                    measures.put("equipamento", gear);
                }
                // what the Item and Rune tabs counted for each item and rune (tools/leitor/estatisticas.py)
                Object counted = d.get("estatisticas") instanceof Map ? ((Map<String, Object>) d.get("estatisticas")).get(key) : null;
                if (counted != null) {
                    measures.put("estatisticas", counted);
                }
                String champ = s.campeoes.get(key);
                jdbc.update("INSERT INTO partida_importada_jogador (partida_id, lado, n, campeao, medidas, confirmado) VALUES (?, ?, ?, ?, ?, ?)", id, side, n,
                        champ == null || champ.isBlank() ? null : champ.trim(), JSON.writeValueAsString(ReadingReports.apply(measures, key, reports)),
                        confirmed.contains(key) ? 1 : null);
            }
        }
        if (s.confirmar) {
            Map<String, Map<String, String>> lessons = Map.of(s.pasta, new LinkedHashMap<>(s.campeoes));
            teacher.submit(() -> teach(lessons));
        }
        return id;
    }

    /**
     * The players whose champion needs no confirmation: the reader recognized the portrait (it only names a champion
     * under its cuts, tools/leitor/partida.py: measured on 1410 confirmed players, no name it gave was wrong), the
     * match has that same champion filled, and no other player of the match has it.
     */
    static java.util.Set<String> recognized(Map<String, Object> suggestions, Map<String, String> champions) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String k : KEYS) {
            String champion = champions.get(k);
            Object named = suggestions.get(k) instanceof Map ? ((Map<?, ?>) suggestions.get(k)).get("campeao") : null;
            if (filled(champion) && champion.equals(named)
                    && KEYS.stream().filter(o -> champion.equals(champions.get(o))).count() == 1) {
                out.add(k);
            }
        }
        return out;
    }

    static boolean filled(String champion) {
        return champion != null && !champion.isBlank();
    }

    /** A match's state: every champion confirmed, every one filled (the reader's suggestions), or some missing. */
    static String state(boolean allFilled, boolean allConfirmed) {
        return allConfirmed ? "confirmada" : allFilled ? "a_conferir" : "a_confirmar";
    }

    /**
     * The confirmed champions become the portraits' references (tools/leitor/partida.py ensinar); never fatal. The
     * champions go in a file: Windows' command line loses a JSON's quotes.
     */
    void teach(String folderKey, Map<String, String> champions) {
        teach(Map.of(folderKey, champions));
    }

    /** The recognized portraits become references too (a skin's light changes little by little), off this thread. */
    private void learn(Map<String, Map<String, String>> lessons) {
        if (!lessons.isEmpty()) {
            teacher.submit(() -> teach(lessons));
        }
    }

    /** As {@link #teach(String, Map)} for several folders in one run of the reader ({folder: {a1: champion}}). */
    void teach(Map<String, Map<String, String>> byFolder) {
        Path tool = root.resolve("tools/leitor/partida.py");
        if (!Files.exists(tool) || byFolder.values().stream().allMatch(cs -> cs.values().stream().allMatch(c -> c == null || c.isBlank()))) {
            return;
        }
        Path tmp = null;
        try {
            tmp = Files.createTempFile("ensinar", ".json");
            Files.writeString(tmp, JSON.writeValueAsString(byFolder), StandardCharsets.UTF_8);
            run(List.of(python, tool.toString(), "ensinar-lote", "@" + tmp), null);
        } catch (Exception e) {
            // the references only speed up the next confirmations: the match is saved without them
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // a temporary file
                }
            }
        }
    }

    /** The followed match (live_game) started closest to `date`, within {@link #LINK_MINUTES}, not linked yet. */
    Long linkFor(String date) {
        if (date == null) {
            return null;
        }
        java.time.LocalDateTime when;
        try {
            when = java.time.LocalDateTime.parse(date.length() == 16 ? date + ":00" : date);
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
        List<Long> linked = jdbc.queryForList("SELECT live_game_id FROM partida_importada WHERE live_game_id IS NOT NULL", Long.class);
        Long best = null;
        long bestGap = LINK_MINUTES + 1;
        for (Map<String, Object> g : games.list()) {
            java.time.LocalDateTime start = localStart(g.get("createdAt"));
            long id = ((Number) g.get("id")).longValue();
            if (start == null || linked.contains(id)) {
                continue;
            }
            long gap = Math.abs(java.time.Duration.between(start, when).toMinutes());
            if (gap < bestGap) {
                best = id;
                bestGap = gap;
            }
        }
        return best;
    }

    /** A followed match's start (stored in UTC) in this machine's time, the clock of the history rows. */
    static java.time.LocalDateTime localStart(Object createdAt) {
        try {
            return createdAt == null ? null : java.time.LocalDateTime.ofInstant(Instant.parse(String.valueOf(createdAt)), java.time.ZoneId.systemDefault());
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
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

    public List<Map<String, Object>> imported(String champion, String result, String kind) {
        return imported(champion, result, kind, null);
    }

    /** The imported matches, newest first (by the match's date, else when collected), by champion, result, type and patch. */
    public List<Map<String, Object>> imported(String champion, String result, String kind, String patch) {
        StringBuilder sql = new StringBuilder("SELECT p.id, p.pasta, p.coletado_em, p.data_hora, p.tipo, p.resultado, p.meu_lado, p.meu_indice, "
                + "p.estado, p.patch, p.live_game_id, p.conta, p.colega, "
                + "(SELECT group_concat(coalesce(campeao, '?'), ', ') FROM partida_importada_jogador j WHERE j.partida_id = p.id AND j.lado = 'a') aliados, "
                + "(SELECT group_concat(coalesce(campeao, '?'), ', ') FROM partida_importada_jogador j WHERE j.partida_id = p.id AND j.lado = 'i') inimigos, "
                + "(SELECT j.campeao FROM partida_importada_jogador j WHERE j.partida_id = p.id AND j.lado = p.meu_lado AND j.n = p.meu_indice) meu_campeao, "
                + "EXISTS (SELECT 1 FROM partida_anotacao a WHERE a.partida_id = p.id) anotada "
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
        if (patch != null && !patch.isBlank()) {
            sql.append(" AND p.patch = ?");
            args.add(patch);
        }
        sql.append(" ORDER BY coalesce(p.data_hora, p.coletado_em) DESC, p.id DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    /**
     * Rodada 24: the real matches, newest first: every imported match, and the followed matches (Draft e partida) the
     * user marked real that no imported match is linked to. The filters apply to both (a followed match has no result
     * or type: with those filters only imported ones are listed).
     */
    public List<Map<String, Object>> real(String champion, String result, String kind, String patch) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> m : imported(champion, result, kind, patch)) {
            Map<String, Object> x = new LinkedHashMap<>(m);
            x.put("fonte", "importada");
            out.add(x);
        }
        boolean onlyImported = result != null && !result.isBlank() || kind != null && !kind.isBlank() || patch != null && !patch.isBlank();
        if (!onlyImported) {
            List<Long> linked = jdbc.queryForList("SELECT live_game_id FROM partida_importada WHERE live_game_id IS NOT NULL", Long.class);
            for (Map<String, Object> g : games.list()) {
                if (!Boolean.TRUE.equals(g.get("real")) || linked.contains(((Number) g.get("id")).longValue())) {
                    continue;
                }
                List<?> blue = (List<?>) g.get("blue");
                List<?> red = (List<?>) g.get("red");
                if (champion != null && !champion.isBlank() && !blue.contains(champion) && !red.contains(champion)) {
                    continue;
                }
                java.time.LocalDateTime start = localStart(g.get("createdAt"));
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("fonte", "acompanhada");
                x.put("live_game_id", g.get("id"));
                x.put("nome", g.get("name"));
                x.put("data_hora", start == null ? null : start.toString().substring(0, 16));
                x.put("aliados", String.join(", ", blue.stream().map(String::valueOf).toArray(String[]::new)));
                x.put("inimigos", String.join(", ", red.stream().map(String::valueOf).toArray(String[]::new)));
                out.add(x);
            }
            out.sort((a, b) -> String.valueOf(b.get("data_hora")).compareTo(String.valueOf(a.get("data_hora"))));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> match(long id) {
        Map<String, Object> m = new LinkedHashMap<>(jdbc.queryForMap("SELECT * FROM partida_importada WHERE id = ?", id));
        m.put("jogadores", jdbc.queryForList("SELECT lado, n, campeao, medidas, confirmado FROM partida_importada_jogador WHERE partida_id = ? ORDER BY lado, n", id));
        try {
            m.put("sugestoes", m.get("sugestoes") == null ? null : JSON.readValue((String) m.get("sugestoes"), Map.class));
            m.put("graficos", m.get("graficos") == null ? null : JSON.readValue((String) m.get("graficos"), Map.class));
        } catch (IOException e) {
            m.put("sugestoes", null);
        }
        Map<String, Object> portraits = new LinkedHashMap<>();
        Path dir = root.resolve(String.valueOf(m.get("pasta"))).resolve("retratos");
        for (String k : KEYS) {
            if (Files.exists(dir.resolve(k + ".png"))) {
                portraits.put(k, "/api/partidas-importadas/" + id + "/retratos/" + k);
            }
        }
        m.put("retratos", portraits);
        m.put("anotacao", annotation(id));
        m.put("patches", calendar.patches());
        m.put("patch_calendario", calendar.patchAt((String) m.get("data_hora")));
        return m;
    }

    /** A player's portrait cropped by the reader (`<pasta>/retratos/a1.png`). */
    public Path portrait(long id, String key) {
        if (!KEYS.contains(key)) {
            throw new IllegalArgumentException("Jogador desconhecido: " + key);
        }
        String folderKey = jdbc.queryForObject("SELECT pasta FROM partida_importada WHERE id = ?", String.class, id);
        Path p = folder(folderKey).resolve("retratos").resolve(key + ".png");
        if (!Files.exists(p)) {
            throw new IllegalArgumentException("Sem retrato: " + key);
        }
        return p;
    }

    /** The match screen's names for the game's screenshots a case can be checked against. */
    private static final java.util.regex.Pattern SCREENSHOT = java.util.regex.Pattern.compile("(01-placar|10-dados-[0-6]-[a-z_]+|[23]0-(runa|item)-[ai][1-5])\\.webp");

    /**
     * One of the match's own screenshots (the scoreboard, a Dados view, a player's rune or item screen), for the
     * general confirmation's "check against the game" (local only; the names are a fixed pattern, never a path).
     */
    public Path screenshot(long id, String name) {
        if (name == null || !SCREENSHOT.matcher(name).matches()) {
            throw new IllegalArgumentException("Print desconhecida: " + name);
        }
        String folderKey = jdbc.queryForObject("SELECT pasta FROM partida_importada WHERE id = ?", String.class, id);
        Path p = folder(folderKey).resolve(name);
        if (!Files.exists(p)) {
            throw new IllegalArgumentException("Sem a print " + name);
        }
        return p;
    }

    // ------------------------------------------------------------------ the user's form (Rodada 24)

    /**
     * The form of a match, only the user's (table partida_anotacao), a JSON object:
     * <pre>
     * oponente_rota: {jogador: "i3", habilidade: 1..5}
     * fase_rotas:    {dificuldade: 1..5, nota}
     * impacto:       {a1: -2..2, ..., i5}                      (team fights)
     * momentos:      [{quem: "a1", tipo: habilidade|item|runa|feitico, nome, alvos: ["i2"], impediu, fase: rota|objetivo|luta, nota}]
     * builds:        {i3: {caso: vendeu_tudo|trocou|alternava, itens: [...], entrava, no_lugar_de, nota}}
     * correcoes:     {a2: {itens: [...6 names], runas: [keystone, 4 runes], feiticos: [2]}}   (what the reader misread)
     * denuncias:     [{jogador, tipo: kda|celula|numeros, ..., lido, certo, nota, em, prints}]  (ReadingReports)
     * </pre>
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> annotation(long id) {
        List<String> rows = jdbc.queryForList("SELECT dados FROM partida_anotacao WHERE partida_id = ?", String.class, id);
        if (rows.isEmpty()) {
            return null;
        }
        try {
            return JSON.readValue(rows.get(0), Map.class);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Saves the form's parts sent (top-level keys; a null removes one): the scoreboard's build and loadout corrections
     * and the form below it save apart without overwriting each other.
     */
    public Map<String, Object> saveAnnotation(long id, Map<String, Object> parts) throws IOException {
        jdbc.queryForObject("SELECT id FROM partida_importada WHERE id = ?", Long.class, id);   // the match exists
        Map<String, Object> form = new LinkedHashMap<>(annotation(id) == null ? Map.of() : annotation(id));
        for (Map.Entry<String, Object> e : parts.entrySet()) {
            if (e.getValue() == null) {
                form.remove(e.getKey());
            } else {
                form.put(e.getKey(), e.getValue());
            }
        }
        jdbc.update("INSERT INTO partida_anotacao (partida_id, dados, updated_at) VALUES (?, ?, ?) "
                + "ON CONFLICT(partida_id) DO UPDATE SET dados = excluded.dados, updated_at = excluded.updated_at", id, JSON.writeValueAsString(form), Instant.now().toString());
        if (parts.containsKey("denuncias")) {
            applyReports(id);
            writeReportIndex();
        }
        return annotation(id);
    }

    // ------------------------------------------------------------------ the reader's misreadings, reported by the user

    /** The match's reports (the form's `denuncias`), oldest first. */
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> reports(long id) {
        Map<String, Object> form = annotation(id);
        Object list = form == null ? null : form.get("denuncias");
        List<Map<String, Object>> out = new ArrayList<>();
        if (list instanceof List) {
            for (Object o : (List<Object>) list) {
                if (o instanceof Map) {
                    out.add((Map<String, Object>) o);
                }
            }
        }
        return out;
    }

    /** The players' numbers again with the match's reports applied (the read values kept beside the right ones). */
    @SuppressWarnings("unchecked")
    void applyReports(long id) throws IOException {
        List<Map<String, Object>> reports = reports(id);
        for (Map<String, Object> p : jdbc.queryForList("SELECT lado, n, medidas FROM partida_importada_jogador WHERE partida_id = ?", id)) {
            String key = p.get("lado") + String.valueOf(p.get("n"));
            Map<String, Object> measures = p.get("medidas") == null ? new LinkedHashMap<>()
                    : JSON.readValue(String.valueOf(p.get("medidas")), new TypeReference<Map<String, Object>>() { });
            jdbc.update("UPDATE partida_importada_jogador SET medidas = ? WHERE partida_id = ? AND lado = ? AND n = ?",
                    JSON.writeValueAsString(ReadingReports.apply(measures, key, reports)), id, p.get("lado"), p.get("n"));
        }
    }

    /** Where the reported screenshots are kept: apart from the collected folders, which lose theirs after 60 days. */
    Path reportsDir() {
        return root.resolve("capturas").resolve("casos-leitor").resolve("denuncias");
    }

    /**
     * Reports one misreading: the report goes to the match's form and the screenshots that show its place are copied
     * to capturas/casos-leitor/denuncias/&lt;folder&gt;/ (kept after the collector deletes the match's). With a right
     * value it is applied at once. Returns the form.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> report(long id, Map<String, Object> body) throws IOException {
        String why = ReadingReports.invalid(body);
        if (why != null) {
            throw new IllegalArgumentException(why);
        }
        String folderKey = jdbc.queryForObject("SELECT pasta FROM partida_importada WHERE id = ?", String.class, id);
        Map<String, Object> r = new LinkedHashMap<>();
        for (String k : List.of("jogador", "tipo", "visao", "coluna", "aba", "linha", "nome", "lido", "certo", "nota")) {
            if (body.get(k) != null && !"".equals(body.get(k))) {
                r.put(k, body.get(k));
            }
        }
        r.put("em", Instant.now().toString());
        List<String> copied = new ArrayList<>();
        Path from = root.resolve(folderKey).normalize();
        if (from.startsWith(root.resolve("capturas")) && Files.isDirectory(from)) {
            List<String> files = new ArrayList<>();
            try (var st = Files.list(from)) {
                st.filter(Files::isRegularFile).forEach(f -> files.add(f.getFileName().toString()));
            }
            java.util.Collections.sort(files);
            Path to = reportsDir().resolve(from.getFileName().toString());
            for (String f : ReadingReports.screensFor(r, files)) {
                Files.createDirectories(to);
                if (!Files.exists(to.resolve(f))) {
                    Files.copy(from.resolve(f), to.resolve(f));
                }
                copied.add(f);
            }
            if (Files.exists(from.resolve("dados.json")) && !copied.isEmpty()) {
                Files.copy(from.resolve("dados.json"), to.resolve("dados.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
        r.put("prints", copied);
        List<Map<String, Object>> list = reports(id);
        list.add(r);
        return saveAnnotation(id, Map.of("denuncias", list));
    }

    /**
     * capturas/casos-leitor/denuncias/denuncias.json: every report of every match, with its folder, for the reader's next
     * round (a gabarito of what it got wrong; the prints beside it).
     */
    void writeReportIndex() throws IOException {
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT a.partida_id, p.pasta FROM partida_anotacao a JOIN partida_importada p ON p.id = a.partida_id ORDER BY a.partida_id")) {
            long id = ((Number) row.get("partida_id")).longValue();
            for (Map<String, Object> r : reports(id)) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("partida", id);
                x.put("pasta", String.valueOf(row.get("pasta")).replaceAll(".*/", ""));
                x.putAll(r);
                all.add(x);
            }
        }
        Files.createDirectories(reportsDir());
        Files.writeString(reportsDir().resolve("denuncias.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(all), StandardCharsets.UTF_8);
    }

    /** The followed match an imported one is the same as (null unlinks it). */
    public void link(long id, Long liveGameId) {
        jdbc.update("UPDATE partida_importada SET live_game_id = ? WHERE id = ?", liveGameId, id);
    }

    // ------------------------------------------------------------------ the review screen (Rodada 24)

    /** Recomputes a match's state from its players (every champion confirmed: "confirmada"). */
    public String refreshState(long id) {
        List<Map<String, Object>> ps = jdbc.queryForList("SELECT campeao, confirmado FROM partida_importada_jogador WHERE partida_id = ?", id);
        boolean all = ps.size() == KEYS.size() && ps.stream().allMatch(p -> filled((String) p.get("campeao")));
        boolean confirmed = all && ps.stream().allMatch(p -> p.get("confirmado") != null && ((Number) p.get("confirmado")).intValue() == 1);
        String state = state(all, confirmed);
        jdbc.update("UPDATE partida_importada SET estado = ? WHERE id = ?", state, id);
        return state;
    }

    /** A match's confirmed champions (the references its portraits teach). */
    Map<String, String> confirmedOf(long id) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map<String, Object> p : jdbc.queryForList("SELECT lado, n, campeao FROM partida_importada_jogador WHERE partida_id = ? AND confirmado = 1", id)) {
            out.put(p.get("lado") + String.valueOf(p.get("n")), (String) p.get("campeao"));
        }
        return out;
    }

    /**
     * The user's champion for players of one or more matches (a portrait group, or one player clicked on the
     * scoreboard): each is confirmed, each match's state recomputed and its portraits taught. Returns the matches touched.
     */
    public List<Long> confirmPlayers(String champion, List<Map<String, Object>> members) {
        if (!filled(champion)) {
            throw new IllegalArgumentException("Falta o campeão");
        }
        java.util.Set<Long> touched = new java.util.LinkedHashSet<>();
        for (Map<String, Object> m : members) {
            long id = ((Number) m.get("partida")).longValue();
            String key = String.valueOf(m.get("jogador"));
            if (!KEYS.contains(key)) {
                throw new IllegalArgumentException("Jogador desconhecido: " + key);
            }
            jdbc.update("UPDATE partida_importada_jogador SET campeao = ?, confirmado = 1 WHERE partida_id = ? AND lado = ? AND n = ?",
                    champion.trim(), id, key.substring(0, 1), Integer.parseInt(key.substring(1)));
            touched.add(id);
        }
        Map<String, Map<String, String>> lessons = new LinkedHashMap<>();
        for (long id : touched) {
            refreshState(id);
            lessons.put(jdbc.queryForObject("SELECT pasta FROM partida_importada WHERE id = ?", String.class, id), confirmedOf(id));
        }
        teacher.submit(() -> teach(lessons));   // the references only help the next imports: the answer does not wait
        return new ArrayList<>(touched);
    }

    /**
     * The general confirmation (the match screen asks for none of its own): each match of {@code ids} (null = every one
     * not confirmed) with all ten champions filled is confirmed; the others are listed with the players still missing.
     */
    public Map<String, Object> confirmAll(List<Long> ids) {
        List<Long> todo = ids != null ? ids
                : jdbc.queryForList("SELECT id FROM partida_importada WHERE estado <> 'confirmada' OR estado IS NULL ORDER BY id", Long.class);
        List<Long> done = new ArrayList<>();
        Map<Long, List<String>> missing = new LinkedHashMap<>();
        for (long id : todo) {
            List<String> empty = jdbc.queryForList("SELECT lado || n FROM partida_importada_jogador WHERE partida_id = ? "
                    + "AND (campeao IS NULL OR trim(campeao) = '') ORDER BY lado, n", String.class, id);
            if (!empty.isEmpty()) {
                missing.put(id, empty);
                continue;
            }
            confirmMatch(id);
            done.add(id);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("confirmadas", done);
        out.put("faltando", missing);
        return out;
    }

    /** Every filled champion of a match confirmed as it is (the reader's suggestions accepted). */
    public String confirmMatch(long id) {
        jdbc.update("UPDATE partida_importada_jogador SET confirmado = 1 WHERE partida_id = ? AND campeao IS NOT NULL AND trim(campeao) <> ''", id);
        String state = refreshState(id);
        Map<String, Map<String, String>> lessons = Map.of(jdbc.queryForObject("SELECT pasta FROM partida_importada WHERE id = ?", String.class, id), confirmedOf(id));
        teacher.submit(() -> teach(lessons));
        return state;
    }

    /**
     * The scoreboard's header: the result, the user's player ("a3", or blank), the patch (blank: back to the
     * calendar's) and the note; only the keys sent change.
     */
    public void updateSummary(long id, Map<String, Object> body) {
        if (body.containsKey("resultado")) {
            Object r = body.get("resultado");
            jdbc.update("UPDATE partida_importada SET resultado = ? WHERE id = ?", r == null || String.valueOf(r).isBlank() ? null : String.valueOf(r), id);
        }
        if (body.containsKey("meu")) {
            String me = body.get("meu") == null ? "" : String.valueOf(body.get("meu"));
            if (!me.isEmpty() && !KEYS.contains(me)) {
                throw new IllegalArgumentException("Jogador desconhecido: " + me);
            }
            jdbc.update("UPDATE partida_importada SET meu_lado = ?, meu_indice = ? WHERE id = ?", me.isEmpty() ? "a" : me.substring(0, 1),
                    me.isEmpty() ? null : Integer.parseInt(me.substring(1)), id);
        }
        if (body.containsKey("patch")) {
            String patch = body.get("patch") == null ? "" : String.valueOf(body.get("patch")).trim();
            String date = jdbc.queryForObject("SELECT data_hora FROM partida_importada WHERE id = ?", String.class, id);
            jdbc.update("UPDATE partida_importada SET patch = ?, patch_manual = ? WHERE id = ?", patch.isEmpty() ? calendar.patchAt(date) : patch,
                    patch.isEmpty() ? null : 1, id);
        }
        if (body.containsKey("nota")) {
            Object n = body.get("nota");
            jdbc.update("UPDATE partida_importada SET nota = ? WHERE id = ?", n == null || String.valueOf(n).isBlank() ? null : String.valueOf(n), id);
        }
    }

    /**
     * The players whose champion is not confirmed yet, in groups of the same portrait (the same champion and skin look
     * alike in every match: tools/leitor/partida.py grupos), biggest first. Each group carries the champion its
     * portraits are closest to among the confirmed ones, else what the reader suggested for most of its members.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> portraitGroups() throws IOException, InterruptedException {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT p.id, p.pasta, p.data_hora, p.sugestoes, j.lado, j.n, j.campeao, j.confirmado "
                + "FROM partida_importada p JOIN partida_importada_jogador j ON j.partida_id = p.id ORDER BY coalesce(p.data_hora, p.coletado_em) DESC, j.lado, j.n");
        List<Map<String, Object>> pending = new ArrayList<>();
        List<Map<String, Object>> confirmed = new ArrayList<>();
        Map<String, Map<String, Object>> byRef = new LinkedHashMap<>();
        Map<Long, Map<String, Object>> suggestions = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            long id = ((Number) r.get("id")).longValue();
            String key = r.get("lado") + String.valueOf(r.get("n"));
            Path file = root.resolve(String.valueOf(r.get("pasta"))).resolve("retratos").resolve(key + ".png");
            if (!Files.exists(file)) {
                continue;
            }
            boolean ok = r.get("confirmado") != null && ((Number) r.get("confirmado")).intValue() == 1 && filled((String) r.get("campeao"));
            String ref = id + "/" + key;
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("ref", ref);
            x.put("arquivo", file.toString());
            if (ok) {
                x.put("campeao", r.get("campeao"));
                confirmed.add(x);
                continue;
            }
            pending.add(x);
            if (!suggestions.containsKey(id)) {
                Object raw = r.get("sugestoes");
                suggestions.put(id, raw == null ? Map.of() : JSON.readValue(String.valueOf(raw), Map.class));
            }
            Map<String, Object> member = new LinkedHashMap<>();
            member.put("partida", id);
            member.put("jogador", key);
            member.put("data_hora", r.get("data_hora"));
            member.put("campeao", r.get("campeao"));
            member.put("retrato", "/api/partidas-importadas/" + id + "/retratos/" + key);
            member.put("sugestao", suggestions.get(id).get(key));
            byRef.put(ref, member);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pendentes", pending.size());
        out.put("confirmados", confirmed.size());
        List<Map<String, Object>> groups = new ArrayList<>();
        out.put("grupos", groups);
        if (pending.isEmpty()) {
            return out;
        }
        Path tmp = Files.createTempFile("grupos", ".json");
        String line;
        try {
            Files.writeString(tmp, JSON.writeValueAsString(Map.of("pendentes", pending, "confirmados", confirmed)), StandardCharsets.UTF_8);
            String printed = run(List.of(python, root.resolve("tools/leitor/partida.py").toString(), "grupos", "@" + tmp), null).trim();
            line = printed.substring(printed.lastIndexOf('\n') + 1);
        } finally {
            Files.deleteIfExists(tmp);
        }
        Map<String, Object> read = JSON.readValue(line, Map.class);
        for (Map<String, Object> g : (List<Map<String, Object>>) read.getOrDefault("grupos", List.of())) {
            List<Map<String, Object>> members = new ArrayList<>();
            for (Object ref : (List<Object>) g.get("membros")) {
                members.add(byRef.get(String.valueOf(ref)));
            }
            groups.add(group(members, (Map<String, Object>) g.get("sugestao"), (List<Map<String, Object>>) g.getOrDefault("opcoes", List.of())));
        }
        groups.sort((a, b) -> Integer.compare(((List<?>) b.get("membros")).size(), ((List<?>) a.get("membros")).size()));
        return out;
    }

    /** A group's suggestion and options: the confirmed portraits first, then the members' filled champion and the reader's options. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> group(List<Map<String, Object>> members, Map<String, Object> fromConfirmed, List<Map<String, Object>> confirmedOptions) {
        Map<String, Double> options = new LinkedHashMap<>();
        Map<String, String> source = new LinkedHashMap<>();
        for (Map<String, Object> o : confirmedOptions) {
            options.put(String.valueOf(o.get("campeao")), ((Number) o.get("distancia")).doubleValue());
            source.put(String.valueOf(o.get("campeao")), "confirmado");
        }
        Map<String, Integer> filled = new LinkedHashMap<>();
        for (Map<String, Object> m : members) {
            if (filled((String) m.get("campeao"))) {
                filled.merge(String.valueOf(m.get("campeao")), 1, Integer::sum);
            }
            Object sug = m.get("sugestao");
            if (sug instanceof Map) {
                for (Map<String, Object> o : (List<Map<String, Object>>) ((Map<String, Object>) sug).getOrDefault("opcoes", List.of())) {
                    String c = String.valueOf(o.get("campeao"));
                    double d = ((Number) o.get("distancia")).doubleValue();
                    if (!options.containsKey(c) || d < options.get(c) && !"confirmado".equals(source.get(c))) {
                        options.put(c, d);
                        source.putIfAbsent(c, String.valueOf(o.get("fonte")));
                    }
                }
            }
        }
        Map<String, Object> g = new LinkedHashMap<>();
        String pick = null;
        String why = null;
        if (fromConfirmed != null && fromConfirmed.get("campeao") != null) {
            pick = String.valueOf(fromConfirmed.get("campeao"));
            why = "confirmado";
        } else if (!filled.isEmpty()) {
            pick = filled.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
            why = "leitor";
        }
        g.put("campeao", pick);
        g.put("fonte", why);
        List<Map<String, Object>> list = new ArrayList<>();
        options.entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(4).forEach(e -> {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("campeao", e.getKey());
            o.put("distancia", Math.round(e.getValue() * 1000) / 1000.0);
            o.put("fonte", source.get(e.getKey()));
            list.add(o);
        });
        g.put("opcoes", list);
        g.put("membros", members);
        return g;
    }

    // ------------------------------------------------------------------ the batch import (Rodada 24)

    /** Imports every read folder not in the database yet (a job: the reader of portraits runs over all of them). */
    public Job importAll() {
        return importAll(false);
    }

    /**
     * As {@link #importAll()}; `again` also reads the imported folders again (the loadout, the suggestions with the
     * portraits confirmed since), keeping what the user saved: the confirmed matches stay as they are, and the others
     * keep their filled champions, take the new suggestions only where blank and confirm the players now recognized.
     */
    public Job importAll(boolean again) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        jobs.put(j.id, j);
        runner.submit(() -> {
            try {
                if (again) {
                    rereadImported(j);
                }
                importPending(j);
                j.state = "pronto";
            } catch (Exception e) {
                if (!"parado".equals(j.state)) {
                    j.state = "erro";
                    j.error = e.getMessage();
                }
            }
        });
        return j;
    }

    @SuppressWarnings("unchecked")
    void rereadImported(Job j) throws IOException, InterruptedException {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, pasta, estado, resultado, meu_lado, meu_indice, nota FROM partida_importada ORDER BY id");
        if (rows.isEmpty()) {
            return;
        }
        // the Dados screens read by an older reader first (ler_print.py VERSION), then the loadout and the Item and Rune
        // tabs' numbers (partida.py lote: only folders whose numbers were read by older models)
        run(List.of(python, "-u", root.resolve("tools/leitor/ler_print.py").toString(), "ler-tudo"), j);
        run(List.of(python, "-u", root.resolve("tools/leitor/ler_print.py").toString(), "graficos"), j);
        j.log.add("relendo " + rows.size() + " partidas já importadas: o equipamento, os números das abas Item e Runa e as sugestões...");
        List<String> cmd = new ArrayList<>(List.of(python, "-u", root.resolve("tools/leitor/partida.py").toString(), "lote"));
        for (Map<String, Object> r : rows) {
            cmd.add(String.valueOf(r.get("pasta")));
        }
        Map<String, Map<String, Object>> byFolder = new LinkedHashMap<>();
        for (String line : run(cmd, j, false).split("\n")) {
            if (line.trim().startsWith("{")) {
                Map<String, Object> r = JSON.readValue(line, new TypeReference<Map<String, Object>>() { });
                byFolder.put(String.valueOf(r.get("pasta")), r);
            }
        }
        int n = 0;
        Map<String, Map<String, String>> lessons = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> read = byFolder.get(String.valueOf(r.get("pasta")));
            if (read == null || read.get("erro") != null) {
                continue;
            }
            long id = ((Number) r.get("id")).longValue();
            Save s = new Save();
            s.pasta = String.valueOf(r.get("pasta"));
            s.resultado = (String) r.get("resultado");
            s.meuLado = r.get("meu_lado") == null ? "a" : (String) r.get("meu_lado");
            s.meuIndice = r.get("meu_indice") == null ? null : ((Number) r.get("meu_indice")).intValue();
            s.nota = (String) r.get("nota");
            s.confirmar = false;
            s.confirmados = new java.util.HashSet<>();
            Map<String, Object> sug = (Map<String, Object>) read.getOrDefault("sugestoes", Map.of());
            for (Map<String, Object> p : jdbc.queryForList("SELECT lado, n, campeao, confirmado FROM partida_importada_jogador WHERE partida_id = ?", id)) {
                String k = p.get("lado") + String.valueOf(p.get("n"));
                Object c = p.get("campeao");
                if (p.get("confirmado") != null && ((Number) p.get("confirmado")).intValue() == 1) {
                    s.confirmados.add(k);
                }
                if (c == null && sug.get(k) instanceof Map) {
                    c = ((Map<String, Object>) sug.get(k)).get("campeao");
                }
                if (c != null) {
                    s.campeoes.put(k, String.valueOf(c));
                }
            }
            s.sugestoes = sug;
            if (s.resultado == null) {
                s.resultado = (String) read.get("resultado");
            }
            boolean news = s.confirmados.addAll(recognized(sug, s.campeoes));
            save(s);
            if (news) {
                lessons.put(s.pasta, confirmedOf(id));
            }
            n++;
        }
        learn(lessons);
        j.log.add(n + " partidas relidas");
    }

    /**
     * The read folders not imported (the same match twice: its last folder) go in with what the reader gives: the
     * numbers, the curves, the date, the type, the result and the user from the scoreboard, and each champion the
     * portraits suggest, already confirmed ({@link #recognized}). Ten recognized: "confirmada"; the user only names the
     * portraits the reader did not know.
     */
    @SuppressWarnings("unchecked")
    int importPending(Job j) throws IOException, InterruptedException {
        Map<String, String> pick = new LinkedHashMap<>();
        List<Map<String, Object>> pending = new ArrayList<>(folders());
        pending.sort(java.util.Comparator.comparing(f -> f.get("colega") != null));   // the user's own side of a match first
        for (Map<String, Object> f : pending) {
            if (Boolean.TRUE.equals(f.get("lida")) && f.get("importada") == null) {
                pick.put(f.get("data_hora") != null ? matchKey(f.get("data_hora"), (String) f.get("conta")) : String.valueOf(f.get("pasta")), String.valueOf(f.get("pasta")));
            }
        }
        if (pick.isEmpty()) {
            j.log.add("nenhuma partida lida fora do banco");
            return 0;
        }
        j.log.add("importando " + pick.size() + " partidas: lendo o placar e os retratos...");
        List<String> cmd = new ArrayList<>(List.of(python, "-u", root.resolve("tools/leitor/partida.py").toString(), "lote"));
        cmd.addAll(pick.values());
        String out = run(cmd, j, false);
        int n = 0;
        int waiting = 0;
        Map<String, Map<String, String>> lessons = new LinkedHashMap<>();
        for (String line : out.split("\n")) {
            if (!line.trim().startsWith("{")) {
                continue;
            }
            Map<String, Object> r = JSON.readValue(line, new TypeReference<Map<String, Object>>() { });
            if (r.get("erro") != null) {
                j.log.add("falhou: " + r.get("pasta") + " (" + r.get("erro") + ")");
                continue;
            }
            Save s = new Save();
            s.pasta = String.valueOf(r.get("pasta"));
            s.confirmar = false;
            s.resultado = (String) r.get("resultado");
            String me = (String) r.get("meu");
            if (me != null) {
                s.meuLado = me.substring(0, 1);
                s.meuIndice = Integer.parseInt(me.substring(1));
            } else {
                s.meuIndice = null;
            }
            Map<String, Object> sug = (Map<String, Object>) r.getOrDefault("sugestoes", Map.of());
            for (String k : KEYS) {
                Object c = sug.get(k) instanceof Map ? ((Map<String, Object>) sug.get(k)).get("campeao") : null;
                if (c != null) {
                    s.campeoes.put(k, String.valueOf(c));
                }
            }
            s.sugestoes = sug;
            s.confirmados = recognized(sug, s.campeoes);
            long id = save(s);
            lessons.put(s.pasta, confirmedOf(id));
            n++;
            waiting += s.confirmados.size() < KEYS.size() ? 1 : 0;
            j.log.add("importada: " + s.pasta.substring(s.pasta.lastIndexOf('/') + 1) + " · " + (s.resultado == null ? "resultado ?" : s.resultado)
                    + " · " + (s.confirmados.size() == KEYS.size() ? "os 10 campeões reconhecidos"
                    : s.confirmados.size() + " de 10 campeões reconhecidos, o resto espera você"));
        }
        learn(lessons);
        j.log.add(n + " partidas importadas" + (waiting > 0 ? ", " + waiting + " com campeão para você confirmar" : ""));
        if (n > 0 && Files.exists(root.resolve("tools/analise/vitoria.py"))) {
            j.log.add("retreinando o que pesa na vitória...");
            try {
                Map<String, Object> w = winFactors.train(null, null);
                Map<String, Object> last = (Map<String, Object>) w.get("ultimo");
                j.log.add("treinado com " + (last == null ? "?" : last.get("partidas")) + " partidas");
            } catch (Exception e) {
                j.log.add("o treino do que pesa na vitória falhou: " + e.getMessage());
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ the collector

    /** The collector's check (adb, phone, game, config, references), one JSON line from tools/coletor. */
    public Map<String, Object> check() throws IOException, InterruptedException {
        String line = run(List.of(python, root.resolve("tools/coletor/coletor.py").toString(), "verificar"), null);
        String last = line.trim().isEmpty() ? "{}" : line.trim().substring(line.trim().lastIndexOf('\n') + 1);
        return JSON.readValue(last, new TypeReference<Map<String, Object>>() { });
    }

    private static final java.util.concurrent.atomic.AtomicInteger COLLECTING = new java.util.concurrent.atomic.AtomicInteger();

    /** Whether the collector is tapping the phone now: the app passes none of its sound meanwhile. */
    public static boolean collecting() {
        return COLLECTING.get() > 0;
    }

    /** What to collect (tools/coletor/coletor.py coletar). */
    public static class Collect {
        /** Matches per account, at most. */
        public int limit = 5;
        public boolean history;
        /** From the bottom of the history up (--da-mais-antiga). */
        public boolean oldest;
        /** The accounts by name (the user's or colleagues'); empty = the main one. */
        public List<String> accounts = new ArrayList<>();
        /** Which tooltips: uteis | essenciais | todas | nenhuma; null = the collector's default for each account. */
        public String tips;
        /** Also the matches that are not ranked (--todos-os-tipos); the collector takes only the two ranked queues. */
        public boolean everyType;
        /** Without the season screen (--sem-elo): the match after a game, whose analysis people are waiting for. */
        public boolean noRank;
    }

    static final List<String> TIPS = List.of("uteis", "essenciais", "todas", "nenhuma");

    /** The collector's command line: only names and options, never a profile link. */
    List<String> command(Collect c) {
        List<String> cmd = new ArrayList<>(List.of(python, "-u", root.resolve("tools/coletor/coletor.py").toString(), "coletar",
                "--limite", String.valueOf(Math.max(1, c.limit)), "--ler"));
        if (c.history) {
            cmd.add("--historico");
        }
        if (c.oldest) {
            cmd.add("--da-mais-antiga");
        }
        if (c.tips != null && TIPS.contains(c.tips)) {
            cmd.add("--dicas");
            cmd.add(c.tips);
        }
        if (c.everyType) {
            cmd.add("--todos-os-tipos");
        }
        if (c.noRank) {
            cmd.add("--sem-elo");
        }
        for (String a : c.accounts) {
            if (a != null && !a.isBlank()) {
                cmd.add("--conta=" + a.trim());   // one word: a name is never read as an option
            }
        }
        return cmd;
    }

    /**
     * Collects the new matches (the phone, over adb), each one read while the next is collected; the log as it goes. The
     * collector captures each account's elo first; it comes into elo_conta at the end, with the matches. What was
     * collected before an error (an account whose list did not open, the phone unplugged) is imported all the same.
     */
    public Job collect(Collect c) {
        return collect(c, () -> { });
    }

    /** As {@link #collect(Collect)}; `after` runs when the phone is free again, however it went. */
    public Job collect(Collect c, Runnable after) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        jobs.put(j.id, j);
        runner.submit(() -> {
            try {
                Exception failed = null;
                COLLECTING.incrementAndGet();
                try {
                    run(command(c), j);
                } catch (IOException e) {
                    failed = e;
                } finally {
                    COLLECTING.decrementAndGet();
                    if (Files.exists(root.resolve("capturas/coletadas/volume.json"))) {
                        try {   // a collection stopped midway: the phone's volume comes back
                            run(List.of(python, root.resolve("tools/coletor/coletor.py").toString(), "som"), null);
                        } catch (Exception e) {
                            j.log.add("o som do celular ficou desligado: aumente o volume nele (" + e.getMessage() + ")");
                        }
                    }
                    after.run();
                    try {
                        ranks.importCaptures();   // the elo captured even when the matches' collection stops midway
                    } catch (Exception e) {
                        j.log.add("elo: não importei (" + e.getMessage() + ")");
                    }
                }
                if ("parado".equals(j.state)) {
                    return;
                }
                run(List.of(python, "-u", root.resolve("tools/leitor/ler_print.py").toString(), "ler-tudo"), j);
                importPending(j);   // the new matches go in confirmed; only an unknown portrait waits for the user
                if (failed != null) {
                    throw failed;
                }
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

    // ------------------------------------------------------------------ colleagues

    /** The colleagues with something here: in the configuration, or with matches in the database ({nome, link, partidas}). */
    public List<Map<String, Object>> friends() throws IOException {
        Map<String, Map<String, Object>> out = new java.util.TreeMap<>();
        links(readConfig().get("colegas")).keySet().forEach(n -> out.put(n, friend(n, true)));
        for (Map<String, Object> r : jdbc.queryForList("SELECT conta, COUNT(*) n FROM partida_importada WHERE colega = 1 GROUP BY conta")) {
            out.computeIfAbsent(String.valueOf(r.get("conta")), n -> friend(n, false)).put("partidas", r.get("n"));
        }
        return new ArrayList<>(out.values());
    }

    private static Map<String, Object> friend(String name, boolean configured) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("nome", name);
        f.put("configurado", configured);
        f.put("partidas", 0);
        return f;
    }

    /**
     * A colleague took the permission back: the screenshots and the readings (the collector's own command), the records
     * in the database with everything made from them, the elo and the profile link. For good; a match the user also
     * played, saved from the user's side, stays. Returns how many matches left the database.
     */
    public int forgetFriend(String name) throws IOException, InterruptedException {
        String who = name == null ? "" : name.trim();
        Map<String, Object> cfg = readConfig();
        if (who.isEmpty() || "principal".equals(who) || links(cfg.get("contas")).containsKey(who)) {
            throw new IllegalArgumentException("Não é a conta de um colega: " + who);
        }
        run(List.of(python, root.resolve("tools/coletor/coletor.py").toString(), "esquecer", "--", who), null);
        List<Long> gone = jdbc.queryForList("SELECT id FROM partida_importada WHERE colega = 1 AND conta = ?", Long.class, who);
        for (long id : gone) {
            for (RealMatchScreenService.Table t : RealMatchScreenService.TABLES) {
                if (!"partida_importada".equals(t.name)) {
                    jdbc.update("DELETE FROM " + t.name + " WHERE " + t.join + " = ?", id);
                }
            }
            jdbc.update("DELETE FROM partida_importada WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM elo_conta WHERE conta = ?", who);
        Map<String, String> left = links(cfg.get("colegas"));
        if (left.remove(who) != null) {
            writeConfig((String) cfg.get("link_perfil"), cfg.get("retencao_dias") instanceof Number ? ((Number) cfg.get("retencao_dias")).intValue() : null,
                    cfg.get("serial") == null ? null : String.valueOf(cfg.get("serial")), null, left);
        }
        return gone.size();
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
        return run(cmd, job, true);
    }

    /** As {@link #run(List, Job)}; `echo` = false keeps the output out of the job's log (the job can still stop it). */
    String run(List<String> cmd, Job job, boolean echo) throws IOException, InterruptedException {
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
                if (job != null && echo) {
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

    /** An account name as a YAML key (quoted unless plain letters, digits, "-" and "_"). */
    static String yamlKey(String name) {
        return name.matches("[\\p{L}0-9_-]+") ? name : "'" + name.replace("'", "''") + "'";
    }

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

    /** {name: link} of a section of the config (name: link, or name: {link_perfil: link}). */
    static Map<String, String> links(Object section) {
        Map<String, String> out = new LinkedHashMap<>();
        if (section instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) section).entrySet()) {
                Object v = e.getValue() instanceof Map ? ((Map<?, ?>) e.getValue()).get("link_perfil") : e.getValue();
                if (v != null && !String.valueOf(v).isBlank()) {
                    out.put(String.valueOf(e.getKey()), String.valueOf(v).trim());
                }
            }
        }
        return out;
    }

    public Map<String, Object> writeConfig(String link, Integer retention, String serial) throws IOException {
        return writeConfig(link, retention, serial, null, null);
    }

    public Map<String, Object> writeConfig(String link, Integer retention, String serial, Map<String, String> accounts) throws IOException {
        return writeConfig(link, retention, serial, accounts, null);
    }

    /**
     * The config written again: the main profile link, the retention, the phone's serial, the user's other accounts and
     * the colleagues who gave permission (name -> profile link: "coletar --conta <nome>"). {@code accounts} or
     * {@code friends} null keeps the ones already in the file. The same name in both is refused: two people's matches
     * would be one account's.
     */
    public Map<String, Object> writeConfig(String link, Integer retention, String serial, Map<String, String> accounts,
                                           Map<String, String> friends) throws IOException {
        Map<String, Object> before = readConfig();
        Map<String, String> own = section(accounts == null ? links(before.get("contas")) : accounts);
        Map<String, String> others = section(friends == null ? links(before.get("colegas")) : friends);
        for (Map.Entry<String, String> f : others.entrySet()) {
            if (own.containsKey(f.getKey())) {
                throw new IllegalArgumentException("\"" + f.getKey() + "\" já é uma conta sua: use outro nome para o colega.");
            }
            if (own.containsValue(f.getValue()) || f.getValue().equals(link == null ? null : link.trim())
                    || java.util.Collections.frequency(others.values(), f.getValue()) > 1) {
                throw new IllegalArgumentException("O link de \"" + f.getKey() + "\" já está em outra conta.");
            }
        }
        Path c = config();
        Files.createDirectories(c.getParent());
        StringBuilder sb = new StringBuilder("# Fora do projeto: os perfis que o coletor abre (escrito pelo app, Draft e partida › Fim da partida).\n");
        if (link != null && !link.isBlank()) {
            sb.append("link_perfil: ").append(link.trim()).append('\n');
        }
        if (retention != null) {
            sb.append("retencao_dias: ").append(retention).append('\n');
        }
        if (serial != null && !serial.isBlank()) {
            sb.append("serial: ").append(serial.trim()).append('\n');
        }
        write(sb, "contas", "Outras contas suas (coletor.py coletar --conta <nome>)", own);
        write(sb, "colegas", "Contas de colegas que deram permissão (coletor.py coletar --colegas)", others);
        Files.writeString(c, sb.toString(), StandardCharsets.UTF_8);
        return readConfig();
    }

    /** The named links of a section, without blanks (a blank link takes the account out) and without the main account. */
    private static Map<String, String> section(Map<String, String> links) {
        Map<String, String> out = new LinkedHashMap<>();
        links.forEach((name, url) -> {
            if (name != null && !name.isBlank() && url != null && !url.isBlank() && !"principal".equals(name.trim())) {
                if (!url.trim().matches("[a-zA-Z][a-zA-Z0-9+.-]*://\\S+")) {
                    throw new IllegalArgumentException("O link de \"" + name.trim() + "\" não parece um link de perfil.");
                }
                out.put(name.trim(), url.trim());
            }
        });
        return out;
    }

    private static void write(StringBuilder sb, String key, String comment, Map<String, String> links) {
        if (!links.isEmpty()) {
            sb.append("# ").append(comment).append('\n').append(key).append(":\n");
            links.forEach((name, url) -> sb.append("  ").append(yamlKey(name)).append(": ").append(url).append('\n'));
        }
    }
}
