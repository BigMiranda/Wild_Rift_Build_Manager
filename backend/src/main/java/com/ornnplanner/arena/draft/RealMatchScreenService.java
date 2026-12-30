package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Rodada 29, part 1: a real match on a screen of its own. Everything the database keeps of one match reaches this
 * screen: each table of a match ({@link #TABLES}) comes whole, every column, its JSON columns parsed, so a field the
 * reader starts to read (or a column a later round adds) shows without touching this class; {@code RealMatchScreenTest}
 * fails when one does not. Around the stored rows, what the screen derives: the length, the lanes (estimated), the
 * lane opponent, the last calibration of the match and the verdict, and where the match is out of the user's normal.
 * Private: never in the public profile, and every table here is dropped by the public export.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RealMatchScreenService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    /** A table of a match: its name, the column that joins it to the match, the screen's key and whether it is one row. */
    public static final class Table {
        public final String name;
        public final String join;
        public final String key;
        public final boolean single;
        /** Its columns that hold JSON: parsed on the screen. */
        public final Set<String> json;

        Table(String name, String join, String key, boolean single, String... json) {
            this.name = name;
            this.join = join;
            this.key = key;
            this.single = single;
            this.json = Set.of(json);
        }
    }

    /** Every table that keeps something of a match, in the order the screen reads them. */
    public static final List<Table> TABLES = List.of(
            new Table("partida_importada", "id", "partida", true, "graficos", "sugestoes"),
            new Table("partida_importada_jogador", "partida_id", "jogadores", false, "medidas"),
            new Table("partida_anotacao", "partida_id", "anotacao_registro", true, "dados"),
            new Table("partida_detalhe_usuario", "partida_id", "detalhes", false, "caminho"),
            new Table("partida_simulacao", "partida_id", "simulacoes_salvas", false, "pedido", "parcial", "resultado"),
            new Table("partida_proposta", "partida_id", "propostas_salvas", false, "pedido", "parcial", "resultado"),
            new Table("aplicacao_partida_jogo", "partida_id", "aplicacoes", false, "resultado"),
            new Table("partida_item_simulado", "partida_id", "itens_simulados", true, "resultado"));

    private final JdbcTemplate jdbc;
    private final ImportedMatchService matches;
    private final RealCalibrationService calibration;
    private final WinFactorsService winFactors;
    private final LiveGameRepository games;
    private final LeagueService league;
    private final UserPathService paths;

    public RealMatchScreenService(JdbcTemplate jdbc, ImportedMatchService matches, RealCalibrationService calibration,
                                  WinFactorsService winFactors, LiveGameRepository games, LeagueService league, UserPathService paths) {
        this.jdbc = jdbc;
        this.matches = matches;
        this.calibration = calibration;
        this.winFactors = winFactors;
        this.games = games;
        this.league = league;
        this.paths = paths;
    }

    private AccountRankService ranks;

    /** The account's elo beside each match of the list (optional: the list reads without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setRanks(AccountRankService ranks) {
        this.ranks = ranks;
    }

    // ------------------------------------------------------------------ the list

    /**
     * The real matches for the list screen, newest first: the list's columns, the ten champions by player and the
     * length. The filters and the order are the screen's (a few dozen matches).
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<Long, Map<String, Object>> champs = new LinkedHashMap<>();
        for (Map<String, Object> p : jdbc.queryForList("SELECT partida_id, lado, n, campeao, confirmado FROM partida_importada_jogador ORDER BY partida_id, lado, n")) {
            long id = ((Number) p.get("partida_id")).longValue();
            champs.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(p.get("lado") + String.valueOf(p.get("n")), p.get("campeao"));
        }
        Map<Long, Integer> durations = new LinkedHashMap<>();
        for (Map<String, Object> m : jdbc.queryForList("SELECT id, graficos FROM partida_importada")) {
            Integer d = duration(read(m.get("graficos")));
            if (d != null) {
                durations.put(((Number) m.get("id")).longValue(), d);
            }
        }
        List<Map<String, Object>> all = matches.imported(null, null, null, null);
        Map<Long, Map<String, Object>> elo = Map.of();
        if (ranks != null) {
            try {
                elo = ranks.forMatches(all);
            } catch (RuntimeException e) {
                elo = Map.of();   // no elo_conta yet
            }
        }
        for (Map<String, Object> m : all) {
            Map<String, Object> x = new LinkedHashMap<>(m);
            long id = ((Number) m.get("id")).longValue();
            x.put("campeoes", champs.getOrDefault(id, Map.of()));
            x.put("duracao", durations.get(id));
            x.put("elo", elo.get(id));
            x.put("detalhes", count("partida_detalhe_usuario", id));
            x.put("simulacoes", count("partida_simulacao", id));
            x.put("propostas", count("partida_proposta", id));
            x.put("aplicacoes", count("aplicacao_partida_jogo", id));
            out.add(x);
        }
        return out;
    }

    private int count(String table, long id) {
        try {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE partida_id = ?", Integer.class, id);
            return n == null ? 0 : n;
        } catch (RuntimeException e) {
            return 0;   // a table of a later part, not created yet
        }
    }

    // ------------------------------------------------------------------ one match

    /** Everything of one match: the stored rows of {@link #TABLES} whole, and what the screen derives from them. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> screen(long id) {
        Map<String, Object> out = new LinkedHashMap<>(stored(id));
        Map<String, Object> m = (Map<String, Object>) out.get("partida");
        if (m == null) {
            throw new IllegalArgumentException("Partida " + id + " não existe.");
        }
        List<Map<String, Object>> players = (List<Map<String, Object>>) out.get("jogadores");
        for (Map<String, Object> p : players) {
            p.put("jogador", p.get("lado") + String.valueOf(p.get("n")));
        }
        Map<String, Object> note = (Map<String, Object>) out.get("anotacao_registro");
        Map<String, Object> form = note == null ? null : (Map<String, Object>) note.get("dados");
        out.put("anotacao", form);
        // part 2: each player's loadout (reading + corrections, "corrigido pelo usuário" by kind) and the paths given
        Map<String, Object> gear = new LinkedHashMap<>();
        for (Map<String, Object> p : players) {
            gear.put(String.valueOf(p.get("jogador")), UserPathService.gear((Map<String, Object>) p.get("medidas"), form, String.valueOf(p.get("jogador"))));
        }
        out.put("equipamento", gear);
        // what the executions added to each victim's damage before mitigation ({victim: {attacker: amount}})
        Map<String, List<String>> held = new LinkedHashMap<>();
        for (Map<String, Object> p : players) {
            String who = String.valueOf(p.get("jogador"));
            held.put(who, PreMitigation.with(PreMitigation.names((Map<String, Object>) gear.get(who)), p.get("campeao")));
        }
        Map<String, Object> executions = new LinkedHashMap<>();
        for (Map<String, Object> p : players) {
            Object measures = p.get("medidas");
            Map<String, Double> added = measures instanceof Map ? PreMitigation.added((Map<String, Object>) measures, PreMitigation.holders(held)) : Map.of();
            if (!added.isEmpty()) {
                executions.put(String.valueOf(p.get("jogador")), added);
            }
        }
        out.put("execucoes", executions);
        out.put("caminhos", paths.ofMatch(id));
        String me = m.get("meu_indice") == null ? null : (m.get("meu_lado") == null ? "a" : String.valueOf(m.get("meu_lado"))) + m.get("meu_indice");
        out.put("meu", me);
        Integer minutes = duration((Map<String, Object>) m.get("graficos"));
        Map<String, Object> length = new LinkedHashMap<>();
        length.put("minutos", minutes);
        length.put("fonte", "pontos do gráfico de ouro (EST)");
        out.put("duracao", length);
        Map<String, String> lanes = lanes(players);
        out.put("rotas", lanes);
        out.put("adversario_rota", laneOpponent(me, lanes, form));
        Map<String, Object> legacy = matches.match(id);
        out.put("retratos", legacy.get("retratos"));
        out.put("patches", legacy.get("patches"));
        out.put("patch_calendario", legacy.get("patch_calendario"));
        out.put("acompanhada", followed(m.get("live_game_id")));
        out.put("calibracao", calibrationOf(id));
        out.put("vitoria", winOf(id));
        return out;
    }

    /**
     * The stored rows of one match, every column of every table of {@link #TABLES} (JSON parsed): a one-row table as an
     * object (null when it has no row), the others as lists.
     */
    public Map<String, Object> stored(long id) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Table t : TABLES) {
            List<Map<String, Object>> rows = new ArrayList<>();
            try {
                for (Map<String, Object> r : jdbc.queryForList("SELECT * FROM " + t.name + " WHERE " + t.join + " = ? ORDER BY rowid", id)) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    r.forEach((k, v) -> row.put(k, t.json.contains(k) ? parse(v) : v));
                    rows.add(row);
                }
            } catch (RuntimeException e) {
                // a table of a later part not created yet: nothing stored
            }
            out.put(t.key, t.single ? (rows.isEmpty() ? null : rows.get(0)) : rows);
        }
        return out;
    }

    /**
     * The inventory of what the database can keep of a match: each table of {@link #TABLES} with its columns (from the
     * schema), and the keys found in its JSON columns across every match stored (paths, lists as {@code []}).
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> inventory() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Table t : TABLES) {
            List<String> cols = new ArrayList<>();
            for (Map<String, Object> c : jdbc.queryForList("PRAGMA table_info(" + t.name + ")")) {
                cols.add(String.valueOf(c.get("name")));
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tabela", t.name);
            row.put("chave_na_tela", t.key);
            row.put("colunas", cols);
            Map<String, Set<String>> keys = new TreeMap<>();
            for (String c : cols) {
                if (!t.json.contains(c)) {
                    continue;
                }
                Set<String> paths = new java.util.TreeSet<>();
                for (String v : jdbc.queryForList("SELECT " + c + " FROM " + t.name + " WHERE " + c + " IS NOT NULL", String.class)) {
                    paths(parse(v), "", paths, 0);
                }
                keys.put(c, paths);
            }
            row.put("chaves_json", keys);
            out.add(row);
        }
        return out;
    }

    /** The key paths of a JSON value (a player's view names collapse: a1..i5 and numbers become {@code *}). */
    @SuppressWarnings("unchecked")
    static void paths(Object v, String at, Set<String> out, int depth) {
        if (depth > 6) {
            return;
        }
        if (v instanceof Map) {
            for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
                String k = e.getKey().matches("[ai][1-5]|[0-9]+") ? "*" : e.getKey();
                String p = at.isEmpty() ? k : at + "." + k;
                out.add(p);
                paths(e.getValue(), p, out, depth + 1);
            }
        } else if (v instanceof List) {
            for (Object o : (List<Object>) v) {
                paths(o, at + "[]", out, depth + 1);
            }
        }
    }

    /** The match's length in minutes: the gold chart's points, one a minute (EST; the reader does not read the clock). */
    @SuppressWarnings("unchecked")
    static Integer duration(Map<String, Object> charts) {
        if (charts == null) {
            return null;
        }
        Object gold = charts.get("ouro");
        List<Object> points = gold instanceof Map ? (List<Object>) ((Map<String, Object>) gold).getOrDefault("pontos", List.of()) : List.of();
        return points.size() > 1 ? points.size() - 1 : null;
    }

    /**
     * Each player's lane, estimated (the reader does not read lanes): each team's likeliest assignment by the meta's
     * presence of each champion in each lane, as the calibration's lane fights (Rodada 25, part 5).
     */
    Map<String, String> lanes(List<Map<String, Object>> players) {
        return lanes(players, league);
    }

    /** {@link #lanes(List)} over any rows with "lado", "n" and "campeao" (Partidas › Relatórios reads them too). */
    static Map<String, String> lanes(List<Map<String, Object>> players, LeagueService league) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String side : List.of("a", "i")) {
            List<String> keys = new ArrayList<>();
            List<double[]> ws = new ArrayList<>();
            for (Map<String, Object> p : players) {
                if (side.equals(p.get("lado"))) {
                    keys.add(side + p.get("n"));
                    Object c = p.get("campeao");
                    ws.add(c == null ? new double[] {1, 1, 1, 1, 1} : league.laneWeights(String.valueOf(c), RealCalibrationService.LANES));
                }
            }
            if (keys.size() != RealCalibrationService.LANES.size()) {
                continue;
            }
            LaneAssignment.Result a = LaneAssignment.of(RealCalibrationService.LANES.size(), ws);
            for (int i = 0; i < keys.size(); i++) {
                out.put(keys.get(i), RealCalibrationService.LANES.get(a.best[i]));
            }
        }
        return out;
    }

    /** The lane opponent of the user's player: the form's (oponente_rota), else the enemy in the same lane (EST). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> laneOpponent(String me, Map<String, String> lanes, Map<String, Object> form) {
        if (me == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("de", me);
        Object told = form == null ? null : form.get("oponente_rota");
        if (told instanceof Map && ((Map<String, Object>) told).get("jogador") != null) {
            out.put("jogador", ((Map<String, Object>) told).get("jogador"));
            out.put("fonte", "anotacao");
            return out;
        }
        out.put("jogador", opponentOf(me, lanes));
        out.put("fonte", "estimativa");
        return out;
    }

    /** The enemy in a player's lane by the estimated lanes (null when the lanes are unknown). */
    static String opponentOf(String key, Map<String, String> lanes) {
        String lane = lanes.get(key);
        if (lane == null) {
            return null;
        }
        String enemySide = key.startsWith("a") ? "i" : "a";
        for (Map.Entry<String, String> e : lanes.entrySet()) {
            if (e.getKey().startsWith(enemySide) && lane.equals(e.getValue())) {
                return e.getKey();
            }
        }
        return null;
    }

    private Map<String, Object> followed(Object liveGameId) {
        if (!(liveGameId instanceof Number)) {
            return null;
        }
        long gid = ((Number) liveGameId).longValue();
        for (Map<String, Object> g : games.list()) {
            if (((Number) g.get("id")).longValue() == gid) {
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("id", gid);
                out.put("nome", g.get("name"));
                return out;
            }
        }
        return Map.of("id", gid);
    }

    /**
     * The newest calibration that fought this match: its row of the match (each player's simulated and real shares), the
     * run's set, variant and whether it followed; and the verdict (the last test-set run, Rodada 25).
     */
    @SuppressWarnings("unchecked")
    Map<String, Object> calibrationOf(long id) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map<String, Object> run : jdbc.queryForList("SELECT id, resultado FROM calibracao_real ORDER BY id DESC")) {
            Map<String, Object> r = read(run.get("resultado"));
            for (Object o : (List<Object>) r.getOrDefault("lutas", List.of())) {
                Map<String, Object> row = (Map<String, Object>) o;
                if (row.get("id") instanceof Number && ((Number) row.get("id")).longValue() == id) {
                    out.put("criado_em", r.get("criado_em"));
                    out.put("conjunto", r.get("conjunto"));
                    out.put("variante", r.get("variante"));
                    out.put("acompanha", r.get("acompanha"));
                    out.put("luta", row);
                    break;
                }
            }
            if (out.containsKey("luta")) {
                break;
            }
            for (Object o : (List<Object>) r.getOrDefault("fora", List.of())) {
                Map<String, Object> left = (Map<String, Object>) o;
                if (left.get("id") instanceof Number && ((Number) left.get("id")).longValue() == id && !out.containsKey("fora")) {
                    out.put("fora", left.get("motivo"));
                }
            }
        }
        try {
            out.put("veredito", calibration.latest().get("veredito"));
        } catch (IOException e) {
            out.put("veredito", null);
        }
        return out;
    }

    /** Where this match is out of the user's normal in "what weighs on the win" (the last training of every match). */
    @SuppressWarnings("unchecked")
    Map<String, Object> winOf(long id) {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            Map<String, Object> last = (Map<String, Object>) winFactors.latest(null, null).get("ultimo");
            if (last != null) {
                out.put("treinado_em", last.get("treinado_em"));
                Object outside = last.get("fora_do_normal") instanceof Map ? ((Map<String, Object>) last.get("fora_do_normal")).get(String.valueOf(id)) : null;
                out.put("fora_do_normal", outside == null ? List.of() : outside);
            }
        } catch (IOException | RuntimeException e) {
            // no training yet
        }
        return out;
    }

    static Object parse(Object v) {
        if (!(v instanceof String)) {
            return v;
        }
        try {
            return JSON.readValue((String) v, Object.class);
        } catch (IOException e) {
            return v;   // not JSON after all: as stored
        }
    }

    static Map<String, Object> read(Object json) {
        if (json == null) {
            return null;
        }
        if (json instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) json;
            return m;
        }
        try {
            return JSON.readValue(String.valueOf(json), new TypeReference<Map<String, Object>>() { });
        } catch (IOException e) {
            return null;
        }
    }
}
