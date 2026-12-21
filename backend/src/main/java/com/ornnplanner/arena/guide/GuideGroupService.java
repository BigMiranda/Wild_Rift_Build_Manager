package com.ornnplanner.arena.guide;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Rodada 34, part 2: the library of champion groups the guides' conditions point to (`grupo`, `inimigos_grupo`,
 * `aliados_grupo`), table guia_grupo. The user's groups carry their own words; the AI's are made from the threat profiles
 * of Rodada 28 (the lane profile's label and damage type of each champion) and carry the measured reason: the label's
 * advice and the best measured response to it (respostas_<patch>.yml). Making them again replaces only the AI's.
 */
@Service
public class GuideGroupService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final JdbcTemplate jdbc;
    private final ObjectProvider<com.ornnplanner.arena.style.ThreatProfileService> profiles;
    private final GuideSettings settings;
    private final String responsesPath;
    private volatile Map<String, Guide.Group> cache;

    public GuideGroupService(JdbcTemplate jdbc, ObjectProvider<com.ornnplanner.arena.style.ThreatProfileService> profiles,
                             GuideSettings settings,
                             @Value("${planner.responses-path:./src/main/resources/seed/respostas_7_3h.yml}") String responsesPath) {
        this.jdbc = jdbc;
        this.profiles = profiles;
        this.settings = settings;
        this.responsesPath = responsesPath;
    }

    /** Every group, by name. */
    public List<Guide.Group> list() {
        List<Guide.Group> out = new ArrayList<>(map().values());
        out.sort((a, b) -> a.nome.compareToIgnoreCase(b.nome));
        return out;
    }

    /** The groups by key (cached until one is saved or made). */
    public Map<String, Guide.Group> map() {
        Map<String, Guide.Group> c = cache;
        if (c != null) {
            return c;
        }
        Map<String, Guide.Group> out = new LinkedHashMap<>();
        try {
            jdbc.query("SELECT * FROM guia_grupo ORDER BY nome COLLATE NOCASE", rs -> {
                Guide.Group g = new Guide.Group();
                g.id = rs.getLong("id");
                g.chave = rs.getString("chave");
                g.nome = rs.getString("nome");
                g.motivo = rs.getString("motivo");
                g.origem = rs.getString("origem");
                try {
                    g.campeoes = JSON.readValue(rs.getString("campeoes"), new TypeReference<List<String>>() { });
                    String m = rs.getString("medida");
                    g.medida = m == null ? null : JSON.readValue(m, new TypeReference<Map<String, Object>>() { });
                } catch (Exception e) {
                    g.campeoes = new ArrayList<>();
                }
                out.put(g.chave, g);
            });
        } catch (org.springframework.dao.DataAccessException e) {
            return Map.of();   // an export from before v51: no groups
        }
        cache = out;
        return out;
    }

    /** Saves a group (new when it has no id); the key comes from the name the first time and never changes after. */
    public Guide.Group save(Guide.Group g) {
        if (g.nome == null || g.nome.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Um grupo precisa de um nome.");
        }
        List<String> champions = new ArrayList<>();
        for (String c : g.campeoes == null ? List.<String>of() : g.campeoes) {
            if (c != null && !c.isBlank() && champions.stream().noneMatch(x -> x.equalsIgnoreCase(c.trim()))) {
                champions.add(c.trim());
            }
        }
        if (champions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Um grupo precisa de pelo menos um campeão.");
        }
        g.campeoes = champions;
        g.nome = g.nome.trim();
        g.origem = "ia".equals(g.origem) ? "ia" : "usuario";
        String now = Instant.now().toString();
        if (g.id != null) {
            Map<String, Guide.Group> all = map();
            Guide.Group old = all.values().stream().filter(x -> g.id.equals(x.id)).findFirst().orElse(null);
            if (old == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            g.chave = old.chave;
            // a group the user edits becomes theirs: making the AI's again leaves it alone
            jdbc.update("UPDATE guia_grupo SET nome = ?, campeoes = ?, motivo = ?, origem = ?, medida = ?, atualizado_em = ? WHERE id = ?",
                    g.nome, write(g.campeoes), g.motivo, "usuario", null, now, g.id);
            g.origem = "usuario";
            g.medida = null;
        } else {
            g.chave = uniqueKey(g.chave == null || g.chave.isBlank() ? slug(g.nome) : g.chave);
            jdbc.update("INSERT INTO guia_grupo (chave, nome, campeoes, motivo, origem, medida, atualizado_em) VALUES (?,?,?,?,?,?,?)",
                    g.chave, g.nome, write(g.campeoes), g.motivo, g.origem, g.medida == null ? null : write(g.medida), now);
            g.id = jdbc.queryForObject("SELECT id FROM guia_grupo WHERE chave = ?", Long.class, g.chave);
        }
        cache = null;
        return g;
    }

    public void delete(long id) {
        jdbc.update("DELETE FROM guia_grupo WHERE id = ?", id);
        cache = null;
    }

    /**
     * The AI's groups from the threat profiles: one per lane label and damage type with at least `minimo` champions (seed
     * `grupos_ia`), named by them ("contato repetitivo · físico"), the reason being the label's advice and the best measured
     * response to it. The AI's groups made before are replaced; the user's stay.
     */
    @SuppressWarnings("unchecked")
    public List<Guide.Group> generate() {
        com.ornnplanner.arena.style.ThreatProfileService tp = profiles.getIfAvailable();
        if (tp == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sem perfis de ameaça nesta versão.");
        }
        Map<String, Object> cfg = settings.block("grupos_ia");
        int min = cfg.get("minimo") instanceof Number ? ((Number) cfg.get("minimo")).intValue() : 3;
        Map<String, Object> seed = tp.seed();
        Map<String, Object> labels = seed.get("rotulos") instanceof Map ? (Map<String, Object>) seed.get("rotulos") : Map.of();
        Map<String, Map<String, Object>> best = bestResponses();
        // label|damage -> champions, fights
        Map<String, List<String>> members = new TreeMap<>();
        Map<String, Integer> fights = new TreeMap<>();
        Map<String, String> names = new TreeMap<>();
        tp.tags(null).forEach((champion, tag) -> {
            if (tag == null || tag.lanes == null) {
                return;
            }
            for (com.ornnplanner.arena.style.ThreatProfileModel.Label l : tag.lanes.labels) {
                String key = l.key + "|" + (tag.lanes.damageType == null ? "" : tag.lanes.damageType);
                members.computeIfAbsent(key, k -> new ArrayList<>()).add(tag.champion == null ? champion : tag.champion);
                fights.merge(key, tag.lanes.fights, Integer::sum);
                names.put(key, l.name + (tag.lanes.damageType == null ? "" : " · " + tag.lanes.damageType));
            }
        });
        jdbc.update("DELETE FROM guia_grupo WHERE origem = 'ia'");
        cache = null;
        List<Guide.Group> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : members.entrySet()) {
            if (e.getValue().size() < min) {
                continue;
            }
            String label = e.getKey().substring(0, e.getKey().indexOf('|'));
            Object def = labels.get(label);
            String advice = def instanceof Map && ((Map<String, Object>) def).get("dica") != null ? String.valueOf(((Map<String, Object>) def).get("dica")) : null;
            Map<String, Object> r = best.get(label);
            StringBuilder why = new StringBuilder("medido: o perfil de rota da Rodada 28 dá «" + names.get(e.getKey()) + "» a estes campeões, em "
                    + fights.get(e.getKey()) + " lutas");
            if (advice != null) {
                why.append("; ").append(advice);
            }
            if (r != null) {
                why.append("; a resposta medida: ").append(r.get("nome")).append(" (+").append(fmt(r.get("delta"))).append(" pontos, em ")
                        .append(r.get("pares")).append(" pares)");
            }
            Guide.Group g = new Guide.Group();
            g.nome = names.get(e.getKey());
            g.chave = "ia-" + slug(e.getKey().replace('|', '-'));
            g.campeoes = e.getValue();
            g.motivo = why.toString();
            g.origem = "ia";
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("rotulo", label);
            m.put("lutas", fights.get(e.getKey()));
            if (r != null) {
                m.put("resposta", r);
            }
            g.medida = m;
            if (map().containsKey(g.chave)) {
                continue;   // the user made a group with this key: theirs stays
            }
            out.add(save(g));
        }
        return out;
    }

    /** The best measured response of each profile label (the largest delta among the recipes; respostas_<patch>.yml). */
    @SuppressWarnings("unchecked")
    private Map<String, Map<String, Object>> bestResponses() {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        Path p = Path.of(responsesPath);
        try (InputStream in = Files.exists(p) ? Files.newInputStream(p)
                : getClass().getResourceAsStream("/seed/" + p.getFileName())) {
            if (in == null) {
                return out;
            }
            Map<String, Object> y = new Yaml().load(in);
            Object gen = y == null ? null : y.get("gerado");
            List<Object> recipes = gen instanceof Map && ((Map<String, Object>) gen).get("receitas") instanceof List
                    ? (List<Object>) ((Map<String, Object>) gen).get("receitas") : List.of();
            for (Object o : recipes) {
                if (!(o instanceof Map)) {
                    continue;
                }
                Map<String, Object> r = (Map<String, Object>) o;
                String label = String.valueOf(r.get("perfil"));
                Map<String, Object> had = out.get(label);
                if (had == null || num(r.get("delta")) > num(had.get("delta"))) {
                    out.put(label, r);
                }
            }
        } catch (Exception e) {
            return out;   // no responses measured: the reasons go without them
        }
        return out;
    }

    private String uniqueKey(String base) {
        String key = base.isBlank() ? "grupo" : base;
        int i = 2;
        while (map().containsKey(key)) {
            key = base + "-" + i++;
        }
        return key;
    }

    static String slug(String s) {
        String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    private static String fmt(Object o) {
        return String.format(Locale.ROOT, "%.1f", num(o)).replace('.', ',');
    }

    private static String write(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
