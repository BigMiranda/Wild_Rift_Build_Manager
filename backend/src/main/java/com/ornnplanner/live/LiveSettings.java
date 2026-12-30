package com.ornnplanner.live;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The stream's settings (the phone's picture, the recordings, the chat), kept in {@code aprendizado}, which is never exported. */
@Component
@Profile("!" + PublicMode.PROFILE)
public class LiveSettings {

    private static final String KEY = "aovivo_ajustes";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private Map<String, Map<String, Object>> kept;

    public LiveSettings(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public synchronized Map<String, Object> of(String part) {
        return new LinkedHashMap<>(all().getOrDefault(part, Map.of()));
    }

    /** Changes only what {@code patch} has. */
    public synchronized Map<String, Object> change(String part, Map<String, Object> patch) {
        Map<String, Object> next = of(part);
        next.putAll(patch);
        all().put(part, next);
        try {
            jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                    + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado", KEY, JSON.writeValueAsString(kept), Instant.now().toString());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return next;
    }

    private Map<String, Map<String, Object>> all() {
        if (kept == null) {
            kept = new LinkedHashMap<>();
            List<String> rows = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, KEY);
            if (!rows.isEmpty()) {
                try {
                    kept = JSON.readValue(rows.get(0), new TypeReference<LinkedHashMap<String, Map<String, Object>>>() { });
                } catch (JsonProcessingException e) {
                    kept = new LinkedHashMap<>();     // unreadable: the defaults
                }
            }
        }
        return kept;
    }
}
