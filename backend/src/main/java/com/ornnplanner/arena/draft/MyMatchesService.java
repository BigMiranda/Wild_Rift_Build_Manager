package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The user's own real matches, one short line each, for the stream (docs/ao-vivo-obs.md): what the frontend's
 * myMatches.js turns into the favorite items and the ticker's sentences. Only the user's side of each match (their
 * loadout, corrections included, and numbers) and the enemy champions: no names, and never a colleague's match. Read
 * again only when a match is imported or corrected. Local only.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class MyMatchesService {

    /** One of the user's matches. */
    public static class Row {
        public long id;
        public String data;
        public String coleta;
        public String conta;
        public String campeao;
        public boolean venceu;
        public Integer minutos;
        /** Finished items by id, in the order of the end screen; the boots apart, always as their upgraded pair. */
        public List<Long> itens = new ArrayList<>();
        public Long bota;
        public String runa;
        /** Item id -> the number the game drew over its icon (Coração de Aço's health gained). */
        public Map<Long, Integer> acumulos = new LinkedHashMap<>();
        /** Item id -> what the game counted for it in the match, by kind (dano, mitigado, cura, anticura, ouro; null = not read); boots as they were held. */
        public Map<Long, Map<String, Double>> contou = new LinkedHashMap<>();
        /** What the damage thrown at the user was mostly made of: fisica, mista or magica (the reports' cuts); null = not read. */
        public String golpes;
        public Double sofrido;
        public Double evitado;
        public Double causado;
        public Double participacao;
        public List<String> inimigos = new ArrayList<>();
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long LOOK_EVERY = 10_000;

    private final JdbcTemplate jdbc;
    private final Supplier<List<? extends Model.ItemDef>> shop;
    private List<Row> rows = List.of();
    private String version = "-";
    private long lookedAt;

    @Autowired
    public MyMatchesService(JdbcTemplate jdbc, PlannerService planner) {
        this(jdbc, planner::itemViews);
    }

    MyMatchesService(JdbcTemplate jdbc, Supplier<List<? extends Model.ItemDef>> shop) {
        this.jdbc = jdbc;
        this.shop = shop;
    }

    /** The user's confirmed matches, oldest first. */
    public synchronized List<Row> rows() {
        look();
        return rows;
    }

    /** Changes when the rows do. */
    public synchronized String version() {
        look();
        return version;
    }

    private void look() {
        long now = System.currentTimeMillis();
        if (now - lookedAt < LOOK_EVERY) {
            return;   // the OBS page asks every second
        }
        lookedAt = now;
        String stamp = jdbc.queryForObject("SELECT COUNT(*) || '.' || COALESCE(MAX(id), 0) || '.' || COALESCE(SUM(estado = 'confirmada'), 0) || '.' "
                + "|| COALESCE(MAX(lido_em), '') || '.' || (SELECT COALESCE(MAX(updated_at), '') FROM partida_anotacao) FROM partida_importada WHERE colega IS NULL", String.class);
        if (!version.equals(stamp)) {
            rows = read();
            version = stamp;
        }
    }

    private List<Row> read() {
        Map<String, Model.ItemDef> byName = new LinkedHashMap<>();
        Map<Long, Long> upgraded = new LinkedHashMap<>();
        for (Model.ItemDef i : shop.get()) {
            byName.put(i.name, i);
            if (i.boots() && i.finished()) {
                i.components.forEach(c -> upgraded.put(c.itemId, i.id));
            }
        }
        Map<Long, List<String>> enemies = new LinkedHashMap<>();
        jdbc.query("SELECT p.id, j.campeao FROM partida_importada p JOIN partida_importada_jogador j ON j.partida_id = p.id AND j.lado <> COALESCE(p.meu_lado, 'a') "
                + "WHERE p.colega IS NULL AND j.campeao IS NOT NULL ORDER BY p.id, j.n", rs -> {
            enemies.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2).trim());
        });
        // who executes in each match (by an item or by its own kit): it leaves the damage before mitigation
        Map<Long, java.util.Set<String>> executing = new LinkedHashMap<>();
        for (String name : CountedStats.load().executes()) {
            jdbc.query("SELECT j.partida_id, j.lado || j.n, j.medidas, j.campeao FROM partida_importada_jogador j JOIN partida_importada p ON p.id = j.partida_id "
                    + "WHERE p.colega IS NULL AND (instr(j.medidas, ?) > 0 OR j.campeao = ?)", rs -> {
                if (PreMitigation.with(PreMitigation.names(map(json(rs.getString(3)).get("equipamento"))), rs.getString(4)).contains(name)) {
                    executing.computeIfAbsent(rs.getLong(1), k -> new java.util.LinkedHashSet<>()).add(rs.getString(2));
                }
            }, name, name);
        }
        List<Row> out = new ArrayList<>();
        for (Map<String, Object> m : jdbc.queryForList("SELECT p.id, p.data_hora, p.coletado_em, p.conta, p.resultado, p.graficos, p.meu_lado, p.meu_indice, j.campeao, j.medidas, a.dados "
                + "FROM partida_importada p JOIN partida_importada_jogador j ON j.partida_id = p.id AND j.lado = COALESCE(p.meu_lado, 'a') AND j.n = p.meu_indice "
                + "LEFT JOIN partida_anotacao a ON a.partida_id = p.id "
                + "WHERE p.colega IS NULL AND p.resultado IS NOT NULL AND j.campeao IS NOT NULL AND COALESCE(p.estado, 'confirmada') = 'confirmada' "
                + "ORDER BY p.data_hora, p.id")) {
            Row r = new Row();
            r.id = ((Number) m.get("id")).longValue();
            r.data = text(m.get("data_hora"));
            r.coleta = text(m.get("coletado_em"));
            r.conta = m.get("conta") == null ? "principal" : text(m.get("conta"));
            r.campeao = text(m.get("campeao")).trim();
            r.venceu = "vitoria".equals(m.get("resultado"));
            Object points = map(map(json(m.get("graficos"))).get("ouro")).get("pontos");
            r.minutos = points instanceof List && ((List<?>) points).size() > 1 ? ((List<?>) points).size() - 1 : null;
            r.inimigos = enemies.getOrDefault(r.id, List.of());
            Map<String, Object> measures = PreMitigation.without(json(m.get("medidas")), executing.getOrDefault(r.id, java.util.Set.of()));
            String key = (m.get("meu_lado") == null ? "a" : m.get("meu_lado")) + "" + m.get("meu_indice");
            Map<String, Object> gear = RealCalibrationService.corrected(map(measures.get("equipamento")), map(map(json(m.get("dados")).get("correcoes")).get(key)));
            for (Object o : list(gear.get("itens"))) {
                Model.ItemDef it = byName.get(text(map(o).get("nome")));
                if (it == null) {
                    continue;
                }
                if (it.boots()) {
                    Long pair = it.finished() ? Long.valueOf(it.id) : upgraded.get(it.id);
                    r.bota = pair == null ? r.bota : pair;   // the plain first boots say nothing of the choice
                } else if (it.finished() && !r.itens.contains(it.id)) {
                    r.itens.add(it.id);
                    if (map(o).get("acumulos") instanceof Number) {
                        r.acumulos.put(it.id, ((Number) map(o).get("acumulos")).intValue());
                    }
                }
            }
            for (Object o : list(map(measures.get("estatisticas")).get("itens"))) {
                Model.ItemDef it = byName.get(text(map(o).get("nome")));
                boolean held = it != null && (it.finished() || it.boots()) && list(gear.get("itens")).stream().anyMatch(x -> it.name.equals(map(x).get("nome")));
                Map<String, Double> c = held ? counted(CountedStats.load().of("itens", it.name), list(map(o).get("numeros"))) : Map.of();
                if (!c.isEmpty()) {
                    r.contou.put(it.id, c);
                }
            }
            r.golpes = thrown(list(map(map(map(measures.get("dicas")).get("dano_sofrido")).get("Dano pré-mitigação sofrido")).get("linhas")));
            List<Object> runes = list(gear.get("runas"));
            r.runa = runes.isEmpty() ? null : text(map(runes.get(0)).get("nome"));
            Map<String, Object> general = map(measures.get("geral"));
            r.sofrido = number(general, "Total de dano sofrido", "valor");
            r.causado = number(general, "Dano causado", "valor");
            r.participacao = number(general, "Participação em confrontos de equipe", "pct");
            Double raw = number(map(measures.get("dano_sofrido")), "Dano pré-mitigação sofrido", "valor");
            r.evitado = raw == null || r.sofrido == null || r.sofrido <= 0 || raw < r.sofrido ? null : raw - r.sofrido;
            out.add(r);
        }
        return out;
    }

    private static final java.util.Set<String> KINDS = java.util.Set.of("dano", "mitigado", "cura", "anticura", "ouro");

    /**
     * An item's numbers of one match by kind: the first of each kind, the one the reader seldom loses (a wrapped sentence runs
     * over the lower ones). Null = it should be there and was not read, so that whoever averages knows how many are
     * missing. The damage to minions only is left out.
     */
    static Map<String, Double> counted(List<CountedStats.Label> labels, List<Object> numbers) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (numbers.size() > labels.size()) {
            return out;   // another row's numbers
        }
        for (int i = 0; i < labels.size(); i++) {
            CountedStats.Label l = labels.get(i);
            if (l.unidade == null && KINDS.contains(l.tipo) && !l.rotulo.contains("tropas") && !out.containsKey(l.tipo)) {
                out.put(l.tipo, i < numbers.size() && numbers.get(i) instanceof Number ? (Double) ((Number) numbers.get(i)).doubleValue() : null);
            }
        }
        return out;
    }

    /** The kind of the damage thrown at a player, by the reports' cuts (relatorio_partidas.yml, composicao). */
    static String thrown(List<Object> lines) {
        double physical = 0;
        double magic = 0;
        double all = 0;
        for (Object l : lines) {
            Map<String, Object> d = map(map(l).get("dano"));
            for (Map.Entry<String, Object> e : d.entrySet()) {
                double v = e.getValue() instanceof Number ? ((Number) e.getValue()).doubleValue() : 0;
                all += v;
                physical += "fisico".equals(e.getKey()) ? v : 0;
                magic += "magico".equals(e.getKey()) ? v : 0;
            }
        }
        RealMatchReportModel.Settings cuts = new RealMatchReportModel.Settings();
        return all <= 0 ? null : physical / all >= cuts.physicalMin ? "fisica" : magic / all >= cuts.magicMin ? "magica" : "mista";
    }

    private static String text(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static Double number(Map<String, Object> view, String column, String what) {
        Object v = map(view.get(column)).get(what);
        return v instanceof Number ? ((Number) v).doubleValue() : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        return o instanceof List ? (List<Object>) o : List.of();
    }

    private static Map<String, Object> json(Object o) {
        try {
            return o == null ? Map.of() : JSON.readValue(String.valueOf(o), new TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }
}
