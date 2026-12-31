package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the analysis after a match reads of the end screens (local only, docs/ao-vivo-analise.md): the collected match tied
 * to a followed one, only the numbers the screen draws. Read only; the players' names are never in the database.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class AfterMatchService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> TYPES = List.of("fisico", "magico", "verdadeiro");
    private static final String GATHERS = "Coração de Aço";
    /** The database is asked at most this often (ms): the OBS page asks for its version many times a second. */
    private static final long EVERY = 2_000;

    private final JdbcTemplate jdbc;
    /** The estimates of what each item's stats did (null = none, in tests). */
    private final RealItemValueService values;
    private Long estimatedOf;
    private String estimatedAt;
    private Map<String, Object> estimated = Map.of();
    private Long game;
    private long asked;
    private String version = "-";

    public AfterMatchService(JdbcTemplate jdbc, @Lazy RealItemValueService values) {
        this.jdbc = jdbc;
        this.values = values;
    }

    /** Changes when the match of a followed one is collected or read again; "-" = not collected yet. */
    public synchronized String version(long gameId) {
        long now = System.currentTimeMillis();
        if (game == null || game != gameId || now - asked > EVERY) {
            asked = now;
            game = gameId;
            List<String> found = jdbc.query("SELECT id, lido_em, estado FROM partida_importada WHERE live_game_id = ? ORDER BY id DESC LIMIT 1",
                    (rs, i) -> rs.getString(1) + "@" + rs.getString(2) + rs.getString(3), gameId);
            version = found.isEmpty() ? "-" : found.get(0);
        }
        return version;
    }

    /**
     * {id, venceu, eu (a1..i5: a = the user's side), curvas: {ouro, exp} ([[second, ours minus theirs]]), eventos: {objetivos:
     * [{t, lado: nos | eles, oque: torre (the first) | dragao | arauto | barao | anciao}], lutas: [{t, lado, grande}]}, jogadores:
     * {a1: {campeao, causou, bruto (before armor and the like, without the executions: PreMitigation), sofreu, cura, ouro, participacao, itens, runas, por (who hit
     * them: {campeao, valor, fisico, magico, verdadeiro})}}, numeros: {itens, runas: [{nome, numeros, icone, rotulos}],
     * estimativas: {item: [{oque (armadura | resistencia_magica | vida | dano_ataque | poder_habilidade), valor}]}}} of the
     * match collected for a followed one; null = none yet.
     */
    public Map<String, Object> of(long gameId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, resultado, meu_lado, meu_indice, graficos, lido_em FROM partida_importada WHERE live_game_id = ? ORDER BY id DESC LIMIT 1", gameId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> m = rows.get(0);
        String me = m.get("meu_indice") == null ? null : (m.get("meu_lado") == null ? "a" : m.get("meu_lado")) + String.valueOf(m.get("meu_indice"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", m.get("id"));
        out.put("venceu", m.get("resultado") == null ? null : "vitoria".equals(m.get("resultado")));
        out.put("eu", me);
        JsonNode charts = tree(m.get("graficos"));
        Map<String, Object> curves = new LinkedHashMap<>();
        for (String k : List.of("ouro", "exp")) {
            curves.put(k, curve(charts.path(k)));
        }
        out.put("curvas", curves);
        out.put("eventos", JSON.convertValue(charts.path("eventos").isObject() ? charts.path("eventos") : null, Object.class));
        Map<String, Object> players = new LinkedHashMap<>();
        List<Map<String, Object>> seats = jdbc.queryForList("SELECT lado, n, campeao, medidas FROM partida_importada_jogador WHERE partida_id = ? ORDER BY lado, n", m.get("id"));
        Map<String, Map<String, Object>> measures = new LinkedHashMap<>();
        Map<String, List<String>> held = new LinkedHashMap<>();
        for (Map<String, Object> p : seats) {
            String key = String.valueOf(p.get("lado")) + p.get("n");
            measures.put(key, JSON.convertValue(tree(p.get("medidas")), new TypeReference<Map<String, Object>>() { }));
            held.put(key, PreMitigation.with(PreMitigation.names(equipment(measures.get(key))), p.get("campeao")));
        }
        Set<String> executing = PreMitigation.holders(held);
        for (Map<String, Object> p : seats) {
            String key = String.valueOf(p.get("lado")) + p.get("n");
            // the game counts an execution as thousands of true damage before mitigation: it stays out, as in the reports
            JsonNode read = JSON.valueToTree(PreMitigation.without(measures.get(key), executing));
            players.put(key, player(p.get("campeao"), read));
            if (key.equals(me)) {
                out.put("numeros", Map.of("itens", counted(read, "itens"), "runas", counted(read, "runas"),
                        "estimativas", estimates(((Number) m.get("id")).longValue(), key, String.valueOf(m.get("lido_em")))));
            }
        }
        out.put("jogadores", players);
        return out;
    }

    /** [[second, value]] of a chart. The game puts its dots at 0:00, 0:30 and then every minute (tools/leitor/eventos.py). */
    private static List<List<Double>> curve(JsonNode chart) {
        List<List<Double>> out = new ArrayList<>();
        if (chart.path("curva").size() > 0) {
            chart.path("curva").forEach(p -> out.add(List.of(p.path(0).asDouble(), p.path(1).asDouble())));
            return out;
        }
        int i = 0;
        for (JsonNode p : chart.path("pontos")) {
            if (p.isNumber()) {
                out.add(List.of(Math.max(0, 60.0 * i - 30), p.asDouble()));
            }
            i++;
        }
        return out;
    }

    /** What each of the user's items did by its stats, estimated from the real damage; worked out once per reading. */
    @SuppressWarnings("unchecked")
    private synchronized Map<String, Object> estimates(long match, String key, String read) {
        if (values == null) {
            return Map.of();
        }
        if (estimatedOf == null || estimatedOf != match || !read.equals(estimatedAt)) {
            Map<String, Object> out = new LinkedHashMap<>();
            try {
                for (Map<String, Object> i : (List<Map<String, Object>>) values.items(match, key).getOrDefault("itens", List.of())) {
                    List<Map<String, Object>> lines = new ArrayList<>();
                    for (RealItemValueService.Estimate e : (List<RealItemValueService.Estimate>) i.getOrDefault("estimativas", List.of())) {
                        lines.add(Map.of("oque", e.kind, "valor", Math.round(e.value)));
                    }
                    out.put(String.valueOf(i.get("nome")), lines);
                }
            } catch (Exception e) {
                out.clear();   // the analysis goes on without the estimates
            }
            estimated = out;
            estimatedOf = match;
            estimatedAt = read;
        }
        return estimated;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> equipment(Map<String, Object> measures) {
        return measures.get("equipamento") instanceof Map ? (Map<String, Object>) measures.get("equipamento") : null;
    }

    private static Map<String, Object> player(Object champion, JsonNode m) {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("campeao", champion);
        x.put("causou", number(m, "geral", "Dano causado"));
        JsonNode dealt = m.path("dicas").path("geral").path("Dano causado").path("linhas");
        x.put("tipos", types(dealt, number(m, "geral", "Dano causado")));
        x.put("em", lines(dealt));
        x.put("bruto", number(m, "dano_sofrido", "Dano pré-mitigação sofrido"));
        x.put("sofreu", number(m, "geral", "Total de dano sofrido"));
        x.put("cura", number(m, "geral", "Total de cura e Escudo"));
        x.put("ouro", number(m, "geral", "Total de ouro"));
        JsonNode share = m.path("geral").path("Participação em confrontos de equipe").path("pct");
        x.put("participacao", share.isNumber() ? share.asDouble() : null);
        List<Map<String, Object>> items = new ArrayList<>();
        m.path("equipamento").path("itens").forEach(i -> {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("nome", i.path("nome").asText(null));
            one.put("acumulos", !i.path("acumulos").isNumber() ? null
                    : GATHERS.equals(i.path("nome").asText()) ? Stacks.byDamage(i.path("acumulos").asInt(), damageOf(m, GATHERS)) : (Integer) i.path("acumulos").asInt());
            items.add(one);
        });
        x.put("itens", items);
        List<String> runes = new ArrayList<>();
        m.path("equipamento").path("runas").forEach(r -> runes.add(r.path("nome").asText(null)));
        x.put("runas", runes);
        x.put("por", lines(m.path("dicas").path("dano_sofrido").path("Dano pré-mitigação sofrido").path("linhas")));
        return x;
    }

    /** A tooltip's lines, a champion each, with the damage by its type. */
    private static List<Map<String, Object>> lines(JsonNode tooltip) {
        List<Map<String, Object>> out = new ArrayList<>();
        tooltip.forEach(l -> {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("campeao", l.path("campeao").asText(null));
            one.put("valor", l.path("valor").asDouble());
            TYPES.forEach(k -> one.put(k, l.path("dano").path(k).asDouble()));
            out.add(one);
        });
        return out;
    }

    /** All the damage by its type; null = the lines do not add up to the total the game shows, so some was not read. */
    private static Map<String, Double> types(JsonNode tooltip, Double total) {
        Map<String, Double> sum = new LinkedHashMap<>();
        tooltip.forEach(l -> TYPES.forEach(k -> sum.merge(k, l.path("dano").path(k).asDouble(), Double::sum)));
        double all = sum.getOrDefault("fisico", 0.0) + sum.getOrDefault("magico", 0.0) + sum.getOrDefault("verdadeiro", 0.0);
        return total == null || total <= 0 || Math.abs(all - total) > 0.02 * total ? null : sum;
    }

    /** What the game counted of an item's damage; null = not read. */
    private static Double damageOf(JsonNode m, String item) {
        for (JsonNode i : m.path("estatisticas").path("itens")) {
            if (item.equals(i.path("nome").asText()) && i.path("numeros").path(0).isNumber()) {
                return i.path("numeros").path(0).asDouble();
            }
        }
        return null;
    }

    /** What the game counted for each of the user's items or runes, with the words that say what each number is. */
    private static List<Map<String, Object>> counted(JsonNode m, String tab) {
        Map<String, List<CountedStats.Label>> labels = CountedStats.load().all().getOrDefault(tab, Map.of());
        List<Map<String, Object>> out = new ArrayList<>();
        m.path("estatisticas").path(tab).forEach(i -> {
            Map<String, Object> one = new LinkedHashMap<>();
            String name = i.path("nome").asText();
            List<Double> numbers = new ArrayList<>();
            i.path("numeros").forEach(n -> numbers.add(n.isNumber() ? n.asDouble() : null));
            one.put("nome", name);
            one.put("numeros", numbers);
            one.put("rotulos", labels.getOrDefault(name, List.of()));
            out.add(one);
        });
        return out;
    }

    private static Double number(JsonNode m, String view, String column) {
        JsonNode v = m.path(view).path(column).path("valor");
        return v.isNumber() ? v.asDouble() : null;
    }

    private static JsonNode tree(Object text) {
        try {
            return JSON.readTree(text == null ? "{}" : String.valueOf(text));
        } catch (java.io.IOException | DataAccessException e) {
            return JSON.createObjectNode();
        }
    }
}
