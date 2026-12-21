package com.ornnplanner.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.style.ResponseModel;
import com.ornnplanner.arena.style.ResponseService;
import com.ornnplanner.arena.style.ThreatProfileService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 28, part 7: the profile tags beside the portraits and the recipe, in both versions. The local app computes
 * them from the kept fights; the public one reads what the export wrote (table {@code public_profile}): the Arena's
 * profiles, styles and recipe, never the counts of the user's real matches.
 */
@RestController
@RequestMapping("/api/etiquetas-perfil")
public class ProfileTagsController {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    private final ObjectProvider<ThreatProfileService> threats;
    private final ObjectProvider<ResponseService> responses;
    private final JdbcTemplate jdbc;

    public ProfileTagsController(ObjectProvider<ThreatProfileService> threats, ObjectProvider<ResponseService> responses,
                                 JdbcTemplate jdbc) {
        this.threats = threats;
        this.responses = responses;
        this.jdbc = jdbc;
    }

    /** Champion → tag, for the champions given (every profiled one when none). */
    @GetMapping
    public Map<String, Object> tags(@RequestParam(required = false) List<String> campeoes) {
        // an exported database (the public version, or the static site's generation over a copy of it) has them written
        Map<String, Object> all = stored("tag:");
        ThreatProfileService ts = threats.getIfAvailable();
        if (ts != null && all.isEmpty()) {
            return new LinkedHashMap<>(ts.tags(campeoes));
        }
        if (campeoes == null || campeoes.isEmpty()) {
            return all;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (String c : campeoes) {
            if (all.containsKey(c)) {
                out.put(c, all.get(c));
            }
        }
        return out;
    }

    /** The recipe as written (the responses that enter and the bad ones), by profile and group. */
    @SuppressWarnings("unchecked")
    @GetMapping("/receita")
    public List<Object> recipe() {
        Object r = stored("receita").get("");
        if (r instanceof List) {
            return (List<Object>) r;
        }
        ResponseService rs = responses.getIfAvailable();
        return rs == null ? List.of() : new ArrayList<>(rs.written());
    }

    /** The export's rows whose key starts with the prefix (the rest of the key → the parsed JSON). */
    private Map<String, Object> stored(String prefix) {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT key, data FROM public_profile WHERE key LIKE ? ORDER BY key", prefix + "%")) {
                out.put(String.valueOf(row.get("key")).substring(prefix.length()),
                        JSON.readValue(String.valueOf(row.get("data")), new TypeReference<Object>() { }));
            }
        } catch (IOException | org.springframework.dao.DataAccessException e) {
            // an export made before part 7 has no table: no tags
        }
        return out;
    }

    /** The rows the export writes: "tag:&lt;champion&gt;" and "receita". */
    public static Map<String, Object> exportRows(ThreatProfileService ts, ResponseService rs) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (ts != null) {
            ts.tags(null).forEach((k, v) -> out.put("tag:" + k, v));
        }
        if (rs != null) {
            List<ResponseModel.Entry> recipe = rs.written();
            out.put("receita", recipe);
        }
        return out;
    }
}
