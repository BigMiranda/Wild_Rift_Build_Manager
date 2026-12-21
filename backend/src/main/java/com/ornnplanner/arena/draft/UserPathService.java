package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.engine.Model;
import com.ornnplanner.engine.TimelineEngine;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.service.PlannerService;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 29, part 2: the details the user gives of a real match's player: the path of its build (the order of the
 * items, the minute each one closed, the components bought on the way, the ability order), saved in
 * {@code partida_detalhe_usuario}. A path is a story of the build that was read: the server refuses one whose final
 * items, runes or spells are not the read ones (or the user's corrections of the reading), and says what differs.
 * Correcting the reading is another thing ({@code correcoes} of the form, "corrigir item/runa lido"): saving details
 * never changes the reading. The suggestion (the progression model's likeliest order that ends in the read build, and
 * the minutes by the player's gold spread over the match) is an estimate until the user confirms it.
 *
 * <p>The path's JSON: {@code {itens: [{nome, minuto, componentes: [nome]}], runas: [..], feiticos: [..], habilidades:
 * ["1", "2", "3", "R", ..], estimado: {ordem, minutos}}}.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class UserPathService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final String AUTHOR = "usuario";

    private final JdbcTemplate jdbc;
    private final RealCalibrationService calibration;
    private final ImportedMatchService matches;
    private final PlannerService planner;

    public UserPathService(JdbcTemplate jdbc, RealCalibrationService calibration, ImportedMatchService matches, PlannerService planner) {
        this.jdbc = jdbc;
        this.calibration = calibration;
        this.matches = matches;
        this.planner = planner;
    }

    /** The path does not end in the build read: what differs, one line per kind. */
    public static class Mismatch extends IllegalArgumentException {
        public final List<String> differences;

        Mismatch(List<String> differences) {
            super("O caminho não termina na build lida: " + String.join("; ", differences)
                    + ". Para mudar a leitura, use \"corrigir item/runa lido\" no Equipamento.");
            this.differences = differences;
        }
    }

    // ------------------------------------------------------------------ the gear read

    /**
     * One player's loadout read, with the user's corrections of the reading ({@code correcoes} of the form): the item,
     * rune and spell names, and which kinds the user corrected ("corrigido pelo usuário" against "lido").
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> gear(Map<String, Object> measures, Map<String, Object> form, String key) {
        Map<String, Object> read = measures == null ? Map.of() : (Map<String, Object>) measures.getOrDefault("equipamento", Map.of());
        Map<String, Object> fixes = form == null ? Map.of() : (Map<String, Object>) form.getOrDefault("correcoes", Map.of());
        Map<String, Object> fix = (Map<String, Object>) fixes.get(key);
        Map<String, Object> g = RealCalibrationService.corrected(read, fix);
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> fixed = new LinkedHashMap<>();
        for (String kind : List.of("itens", "runas", "feiticos")) {
            List<String> names = new ArrayList<>();
            for (Object o : (List<Object>) g.getOrDefault(kind, List.of())) {
                Object n = o instanceof Map ? ((Map<String, Object>) o).get("nome") : null;
                if (n != null && !String.valueOf(n).isBlank()) {
                    names.add(String.valueOf(n).trim());
                } else if (!"itens".equals(kind)) {
                    names.add(null);   // a rune or spell slot keeps its place
                }
            }
            out.put(kind, names);
            fixed.put(kind, fix != null && fix.get(kind) instanceof List);
        }
        out.put("corrigido", fixed);
        return out;
    }

    /** A player's loadout as the match keeps it now (reading + corrections). */
    @SuppressWarnings("unchecked")
    public Map<String, Object> gearOf(long matchId, String key) {
        List<String> rows = jdbc.queryForList("SELECT medidas FROM partida_importada_jogador WHERE partida_id = ? AND lado = ? AND n = ?", String.class,
                matchId, key.substring(0, 1), Integer.parseInt(key.substring(1)));
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Jogador " + key + " não está na partida " + matchId + ".");
        }
        return gear(read(rows.get(0)), matches.annotation(matchId), key);
    }

    // ------------------------------------------------------------------ the rule of saving

    /**
     * What differs between a path and the build read: the final items (boots included, as a multiset), the runes and the
     * spells (a path without runes or spells takes the read ones). Empty = the path ends in the read build.
     */
    @SuppressWarnings("unchecked")
    public static List<String> differences(Map<String, Object> path, Map<String, Object> gear) {
        List<String> out = new ArrayList<>();
        List<String> finals = new ArrayList<>();
        for (Object o : (List<Object>) path.getOrDefault("itens", List.of())) {
            Object n = o instanceof Map ? ((Map<String, Object>) o).get("nome") : o;
            if (n != null && !String.valueOf(n).isBlank()) {
                finals.add(String.valueOf(n).trim());
            }
        }
        List<String> read = new ArrayList<>((List<String>) gear.getOrDefault("itens", List.of()));
        diff("itens finais", finals, read, out);
        for (String kind : List.of("runas", "feiticos")) {
            if (path.get(kind) instanceof List) {
                List<String> mine = new ArrayList<>();
                for (Object o : (List<Object>) path.get(kind)) {
                    if (o != null && !String.valueOf(o).isBlank()) {
                        mine.add(String.valueOf(o).trim());
                    }
                }
                List<String> theirs = new ArrayList<>();
                for (Object o : (List<Object>) gear.getOrDefault(kind, List.of())) {
                    if (o != null) {
                        theirs.add(String.valueOf(o));
                    }
                }
                diff(kind, mine, theirs, out);
            }
        }
        return out;
    }

    /** A multiset's difference, in words: "itens finais: faltam X; sobram Y". */
    private static void diff(String what, List<String> mine, List<String> read, List<String> out) {
        List<String> missing = new ArrayList<>(read);
        List<String> extra = new ArrayList<>();
        for (String n : mine) {
            if (!missing.remove(n)) {
                extra.add(n);
            }
        }
        if (!missing.isEmpty() || !extra.isEmpty()) {
            List<String> parts = new ArrayList<>();
            if (!missing.isEmpty()) {
                parts.add("faltam " + String.join(", ", missing));
            }
            if (!extra.isEmpty()) {
                parts.add("sobram " + String.join(", ", extra));
            }
            out.add(what + ": " + String.join(" e ", parts));
        }
    }

    /**
     * Checks a path against the match: the build read (else {@link Mismatch}), a component only of its item's recipe,
     * and minutes that never go back. Fills the runes and spells the path leaves out with the read ones.
     */
    @SuppressWarnings("unchecked")
    Map<String, Object> checked(long matchId, String key, Map<String, Object> path) {
        Map<String, Object> gear = gearOf(matchId, key);
        List<String> diffs = differences(path, gear);
        if (((List<Object>) path.getOrDefault("itens", List.of())).isEmpty()) {
            diffs.add(0, "o caminho não tem itens");
        }
        if (!diffs.isEmpty()) {
            throw new Mismatch(diffs);
        }
        Map<String, Object> out = new LinkedHashMap<>(path);
        out.putIfAbsent("runas", gear.get("runas"));
        out.putIfAbsent("feiticos", gear.get("feiticos"));
        Map<String, Model.ItemDef> byName = itemsByName();
        double last = -1;
        List<Map<String, Object>> steps = new ArrayList<>();
        for (Object o : (List<Object>) path.get("itens")) {
            Map<String, Object> step = new LinkedHashMap<>(o instanceof Map ? (Map<String, Object>) o : Map.of("nome", String.valueOf(o)));
            String name = String.valueOf(step.get("nome")).trim();
            step.put("nome", name);
            Model.ItemDef item = byName.get(name);
            if (step.get("componentes") instanceof List && item != null) {
                Set<String> recipe = recipe(item, byName);
                for (Object c : (List<Object>) step.get("componentes")) {
                    if (!recipe.contains(String.valueOf(c))) {
                        throw new IllegalArgumentException(c + " não é componente de " + name + ".");
                    }
                }
            }
            if (step.get("minuto") instanceof Number) {
                double m = ((Number) step.get("minuto")).doubleValue();
                if (m < 0 || m < last - 1e-9) {
                    throw new IllegalArgumentException("Os minutos não podem voltar: " + name + " fechou em " + m + " depois de um item em " + last + ".");
                }
                last = m;
            }
            steps.add(step);
        }
        out.put("itens", steps);
        return out;
    }

    // ------------------------------------------------------------------ the table

    /** Saves (or replaces) a player's path, after {@link #checked}. Returns the row as stored. */
    public Map<String, Object> save(long matchId, String key, Map<String, Object> path) throws IOException {
        Map<String, Object> ok = checked(matchId, key, path);
        String patch = jdbc.queryForObject("SELECT patch FROM partida_importada WHERE id = ?", String.class, matchId);
        String now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
        jdbc.update("INSERT INTO partida_detalhe_usuario (partida_id, jogador, caminho, autor, criado_em, atualizado_em, patch) VALUES (?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT(partida_id, jogador) DO UPDATE SET caminho = excluded.caminho, atualizado_em = excluded.atualizado_em, patch = excluded.patch",
                matchId, key, JSON.writeValueAsString(ok), AUTHOR, now, now, patch);
        return find(matchId, key);
    }

    public void delete(long matchId, String key) {
        jdbc.update("DELETE FROM partida_detalhe_usuario WHERE partida_id = ? AND jogador = ?", matchId, key);
    }

    /** A player's stored path (null = none), the path parsed. */
    public Map<String, Object> find(long matchId, String key) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM partida_detalhe_usuario WHERE partida_id = ? AND jogador = ?", matchId, key);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> r = new LinkedHashMap<>(rows.get(0));
        r.put("caminho", read(r.get("caminho")));
        return r;
    }

    /**
     * Every stored path of a match by player, each with whether it still ends in the build read (a correction of the
     * reading made after it may leave it behind).
     */
    public Map<String, Object> ofMatch(long matchId) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map<String, Object> r : jdbc.queryForList("SELECT jogador FROM partida_detalhe_usuario WHERE partida_id = ? ORDER BY jogador", matchId)) {
            String key = String.valueOf(r.get("jogador"));
            Map<String, Object> row = find(matchId, key);
            @SuppressWarnings("unchecked")
            List<String> diffs = differences((Map<String, Object>) row.get("caminho"), gearOf(matchId, key));
            row.put("termina_na_lida", diffs.isEmpty());
            row.put("diferencas", diffs);
            out.put(key, row);
        }
        return out;
    }

    // ------------------------------------------------------------------ the suggestion

    /**
     * The first draft of a player's path: the progression model's likeliest order that ends in the build read (the
     * calibration's, Rodada 25; the read order when the match cannot be fought), and each item's minute by the player's
     * gold spread evenly over the match from the starting gold. Everything marked as an estimate. With the recipes of the
     * items, for the editor's components.
     */
    public Map<String, Object> suggest(long matchId, String key) {
        Map<String, Object> gear = gearOf(matchId, key);
        @SuppressWarnings("unchecked")
        List<String> read = (List<String>) gear.get("itens");
        Map<String, Model.ItemDef> byName = itemsByName();
        List<String> order = new ArrayList<>(read);
        String source = "leitura";
        RealCalibrationService.Ready r = calibration.match(matchId);
        RealCalibrationService.Player p = r.players.stream().filter(x -> x.key.equals(key)).findFirst().orElse(null);
        if (r.skip == null && p != null && p.itemNames.size() == read.size()) {
            List<String> ordered = new ArrayList<>();
            Map<Long, String> names = new LinkedHashMap<>();
            for (int i = 0; i < p.items.size(); i++) {
                names.put(p.items.get(i), p.itemNames.get(i));
            }
            for (Long id : calibration.estimatedOrder(r, p)) {
                ordered.add(names.get(id));
            }
            if (ordered.size() == read.size()) {
                order = ordered;
                source = "progressao";
            }
        }
        Double gold = p != null ? p.gold : null;
        Integer minutes = RealMatchScreenService.duration(RealMatchScreenService.read(
                jdbc.queryForObject("SELECT graficos FROM partida_importada WHERE id = ?", String.class, matchId)));
        List<Map<String, Object>> steps = new ArrayList<>();
        double spent = 0;
        double total = 0;
        for (String n : order) {
            total += byName.containsKey(n) ? byName.get(n).cost : 0;
        }
        double earned = gold != null && gold > 0 ? gold : total;
        double perMinute = minutes == null || minutes <= 0 ? 0 : Math.max(1, (earned - TimelineEngine.STARTING_GOLD) / minutes);
        for (String n : order) {
            spent += byName.containsKey(n) ? byName.get(n).cost : 0;
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("nome", n);
            s.put("minuto", perMinute <= 0 ? null : Math.round(2 * Math.max(0, spent - TimelineEngine.STARTING_GOLD) / perMinute) / 2.0);
            s.put("componentes", List.of());
            steps.add(s);
        }
        Map<String, Object> path = new LinkedHashMap<>();
        path.put("itens", steps);
        path.put("runas", gear.get("runas"));
        path.put("feiticos", gear.get("feiticos"));
        path.put("estimado", Map.of("ordem", true, "minutos", true));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("caminho", path);
        out.put("fonte_ordem", source);
        out.put("ouro_por_minuto", perMinute <= 0 ? null : Math.round(perMinute));
        Map<String, Object> recipes = new LinkedHashMap<>();
        for (String n : read) {
            Model.ItemDef it = byName.get(n);
            recipes.put(n, it == null ? List.of() : new ArrayList<>(recipe(it, byName)));
        }
        out.put("receitas", recipes);
        out.put("leitura", gear);
        return out;
    }

    // ------------------------------------------------------------------ the catalog

    private Map<String, Model.ItemDef> itemsByName() {
        Map<String, Model.ItemDef> out = new LinkedHashMap<>();
        for (Model.ItemDef i : planner.itemViews()) {
            out.put(i.name, i);
        }
        return out;
    }

    /** Every item in an item's recipe tree (its components, theirs, and so on), cheapest first within a level. */
    static Set<String> recipe(Model.ItemDef item, Map<String, Model.ItemDef> byName) {
        Map<Long, Model.ItemDef> byId = new LinkedHashMap<>();
        byName.values().forEach(i -> byId.put(i.id, i));
        Set<String> out = new LinkedHashSet<>();
        List<Model.ItemDef> level = new ArrayList<>(List.of(item));
        for (int depth = 0; depth < 4 && !level.isEmpty(); depth++) {
            List<Model.ItemDef> next = new ArrayList<>();
            for (Model.ItemDef it : level) {
                for (Model.ComponentRef c : it.components) {
                    Model.ItemDef ci = byId.get(c.itemId);
                    if (ci != null && out.add(ci.name)) {
                        next.add(ci);
                    }
                }
            }
            next.sort((a, b) -> Integer.compare(a.cost, b.cost));
            level = next;
        }
        return out;
    }

    static Map<String, Object> read(Object json) {
        if (json == null) {
            return null;
        }
        try {
            return JSON.readValue(String.valueOf(json), new TypeReference<Map<String, Object>>() { });
        } catch (IOException e) {
            return null;
        }
    }
}
