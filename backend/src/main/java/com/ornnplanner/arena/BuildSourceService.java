package com.ornnplanner.arena;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.draft.RealMatchOpenService;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A fighter's build in the Arena without a saved one: a champion's builds that the app already knows, each turned into a
 * build that is not saved (the Arena's {@code Slot.build}). The sources: a real match's player (the build "abrir em…"
 * gives, {@link RealMatchOpenService#build}), the newest Discovery of the champion (its standard kit, its ranked ones and
 * its niches: order, rune page, gold and experience as the Discovery measured them) and the natural progression's most
 * likely complete builds (Rodada 19). Runes and spells not given by a source come from the champion's base build
 * ({@link LeagueService#base}: its first saved build, else none).
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class BuildSourceService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    /** The most real matches and Discovery ranked kits listed. */
    static final int MAX_MATCHES = 40;
    static final int MAX_RANKED = 5;
    static final int PROGRESSIONS = 3;

    private final JdbcTemplate jdbc;
    private final RealMatchOpenService realMatches;
    private final DiscoveryRepository discovery;
    private final ProgressionService progression;
    private final LeagueService league;
    private final PlannerService planner;

    public BuildSourceService(JdbcTemplate jdbc, RealMatchOpenService realMatches, DiscoveryRepository discovery,
                              ProgressionService progression, LeagueService league, PlannerService planner) {
        this.jdbc = jdbc;
        this.realMatches = realMatches;
        this.discovery = discovery;
        this.progression = progression;
        this.league = league;
        this.planner = planner;
    }

    /** What can be picked for a champion: {campeao, partidas, descoberta, progressao}. */
    public Map<String, Object> options(String champion) {
        String name = progression.nameOf(champion);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeao", name);
        out.put("unitCode", league.unitOf(name));
        out.put("partidas", matches(name));
        out.put("descoberta", discoveryOptions(name));
        out.put("progressao", progressionOptions(name));
        return out;
    }

    /** The build of one option ({@code fonte}: partida with partida + jogador, descoberta or progressao with id). */
    @SuppressWarnings("unchecked")
    public BuildData.Build build(String champion, String source, Long match, String player, String id) {
        String name = progression.nameOf(champion);
        if ("partida".equals(source)) {
            if (match == null || player == null) {
                throw new IllegalArgumentException("Informe a partida e o jogador.");
            }
            return (BuildData.Build) realMatches.build(match, player).get("build");
        }
        if ("descoberta".equals(source)) {
            Map<String, Object> kit = kits(name).get(id);
            if (kit == null) {
                throw new IllegalArgumentException("Esta build da Descoberta não existe mais: " + id);
            }
            BuildData.Build b = base(name);
            b.name = name + " · Descoberta · " + kitLabel(id, kit);
            b.note = "Da Descoberta de " + name + " (" + kitLabel(id, kit) + "), não salva.";
            for (Long item : ids(kit.get("order"))) {
                b.steps.add(new BuildData.Step(item, true));
            }
            if (kit.get("runePage") instanceof Map) {
                b.runePage = JSON.convertValue(kit.get("runePage"), BuildData.RunePage.class);
            }
            if (kit.get("goldPerMin") instanceof Number) {
                b.goldPerMin = Math.round(((Number) kit.get("goldPerMin")).doubleValue());
            }
            if (kit.get("xpPerMin") instanceof Number) {
                b.xpPerMin = Math.round(((Number) kit.get("xpPerMin")).doubleValue());
            }
            return b;
        }
        if ("progressao".equals(source)) {
            int k = parse(id);
            List<ProgressionService.ContinuationView> cs = progression.answer(name, List.of(), List.of(), List.of(), null, PROGRESSIONS).continuations;
            if (k < 0 || k >= cs.size()) {
                throw new IllegalArgumentException("Sem progressão natural " + (k + 1) + " para " + name + ".");
            }
            BuildData.Build b = base(name);
            b.name = name + " · progressão natural " + (k + 1);
            b.note = "A " + (k + 1) + "ª build mais provável da progressão natural de " + name + " (Rodada 19), não salva.";
            for (ProgressionService.Step s : cs.get(k).steps) {
                b.steps.add(new BuildData.Step(s.itemId, true));
            }
            return b;
        }
        throw new IllegalArgumentException("Fonte desconhecida: " + source);
    }

    // ------------------------------------------------------------------ real matches

    private List<Map<String, Object>> matches(String champion) {
        List<Map<String, Object>> out = new ArrayList<>();
        jdbc.query("SELECT j.partida_id, j.lado, j.n, p.data_hora, p.resultado, p.meu_lado, p.meu_indice, p.conta, p.colega "
                + "FROM partida_importada_jogador j JOIN partida_importada p ON p.id = j.partida_id "
                + "WHERE LOWER(j.campeao) = LOWER(?) AND j.confirmado = 1 "
                + "ORDER BY p.data_hora DESC, j.partida_id DESC LIMIT " + MAX_MATCHES, rs -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    String side = rs.getString("lado");
                    int n = rs.getInt("n");
                    String mine = rs.getString("meu_lado");
                    String result = rs.getString("resultado");
                    boolean you = side.equals(mine) && n == rs.getInt("meu_indice");
                    m.put("partida", rs.getLong("partida_id"));
                    m.put("jogador", side + n);
                    m.put("data", rs.getString("data_hora"));
                    m.put("resultado", result == null ? null : side.equals(mine) ? result
                            : "vitoria".equals(result) ? "derrota" : "derrota".equals(result) ? "vitoria" : result);
                    boolean friend = rs.getInt("colega") == 1;
                    m.put("voce", you && !friend);
                    m.put("colega", you && friend);
                    m.put("conta", rs.getString("conta"));
                    out.add(m);
                }, champion);
        return out;
    }

    // ------------------------------------------------------------------ the Discovery

    /** The newest finished Discovery's kits of a champion by id: standard, ranked:i, nicho:<name>. */
    @SuppressWarnings("unchecked")
    Map<String, Map<String, Object>> kits(String champion) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        DiscoveryRepository.DiscoveryRow row = discovery.latestDoneAnyPatch(league.unitOf(champion));
        if (row == null || row.result == null) {
            return out;
        }
        Map<String, Object> d;
        try {
            d = (Map<String, Object>) JSON.readValue(row.result, Map.class).get("discovery");
        } catch (Exception e) {
            return out;
        }
        if (d == null) {
            return out;
        }
        if (d.get("standard") instanceof Map) {
            out.put("padrao", (Map<String, Object>) d.get("standard"));
        }
        List<Object> ranked = d.get("ranked") instanceof List ? (List<Object>) d.get("ranked") : List.of();
        for (int i = 0; i < ranked.size() && i < MAX_RANKED; i++) {
            if (ranked.get(i) instanceof Map) {
                out.put("ranqueada:" + i, (Map<String, Object>) ranked.get(i));
            }
        }
        if (d.get("niches") instanceof Map) {
            ((Map<String, Object>) d.get("niches")).forEach((k, v) -> {
                if (v instanceof Map) {
                    out.put("nicho:" + k, (Map<String, Object>) v);
                }
            });
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> discoveryOptions(String champion) {
        List<Map<String, Object>> out = new ArrayList<>();
        kits(champion).forEach((id, kit) -> {
            if (ids(kit.get("order")).isEmpty()) {
                return;
            }
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", id);
            o.put("rotulo", kitLabel(id, kit));
            List<Long> shown = shown(kit);
            Map<Long, Model.ItemDef> defs = planner.referenceData().items;
            List<String> names = new ArrayList<>();
            shown.forEach(i -> names.add(defs.get(i).name));
            o.put("itens", names);
            o.put("ids", shown);
            o.put("nota", score(kit));
            Object page = kit.get("runePage");
            o.put("runa", kit.get("keystone") != null ? kit.get("keystone") : page instanceof Map ? ((Map<String, Object>) page).get("keystone") : null);
            out.add(o);
        });
        return out;
    }

    /** The kit's score as the Discovery shows it: the final one, else the measured or estimated one. */
    static Long score(Map<String, Object> kit) {
        for (String k : List.of("finalScore", "confirmed", "score", "mean")) {
            if (kit.get(k) instanceof Number) {
                return Math.round(((Number) kit.get(k)).doubleValue());
            }
        }
        return null;
    }

    static String kitLabel(String id, Map<String, Object> kit) {
        if ("padrao".equals(id)) {
            return "padrão";
        }
        if (id.startsWith("ranqueada:")) {
            return (Integer.parseInt(id.substring("ranqueada:".length())) + 1) + "ª ranqueada";
        }
        return "nicho " + id.substring("nicho:".length());
    }

    /** The kit's finished items and boots, in the order bought. */
    private List<Long> shown(Map<String, Object> kit) {
        List<Long> mine = ids(kit.get("items"));
        if (kit.get("boots") instanceof Number) {
            mine.add(((Number) kit.get("boots")).longValue());
        }
        List<Long> out = new ArrayList<>();
        for (Long id : ids(kit.get("order"))) {
            if (mine.contains(id) && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the natural progression

    private List<Map<String, Object>> progressionOptions(String champion) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<ProgressionService.ContinuationView> cs;
        try {
            cs = progression.answer(champion, List.of(), List.of(), List.of(), null, PROGRESSIONS).continuations;
        } catch (RuntimeException e) {
            return out;
        }
        for (int i = 0; i < cs.size(); i++) {
            Map<String, Object> o = new LinkedHashMap<>();
            List<String> items = new ArrayList<>();
            List<Long> ids = new ArrayList<>();
            cs.get(i).steps.forEach(s -> {
                items.add(s.name);
                ids.add(s.itemId);
            });
            o.put("id", String.valueOf(i));
            o.put("rotulo", (i + 1) + "ª mais provável");
            o.put("itens", items);
            o.put("ids", ids);
            o.put("probabilidade", cs.get(i).probability);
            out.add(o);
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    /** The champion's base build, copied: runes, spells, gold and experience, with no purchases. */
    private BuildData.Build base(String champion) {
        BuildData.Build b = JSON.convertValue(league.base(champion), BuildData.Build.class);
        b.id = null;
        b.steps = new ArrayList<>();
        return b;
    }

    private List<Long> ids(Object list) {
        List<Long> out = new ArrayList<>();
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        if (list instanceof List) {
            for (Object o : (List<?>) list) {
                if (o instanceof Number && items.containsKey(((Number) o).longValue())) {
                    out.add(((Number) o).longValue());
                }
            }
        }
        return out;
    }

    private static int parse(String id) {
        try {
            return Integer.parseInt(id);
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
