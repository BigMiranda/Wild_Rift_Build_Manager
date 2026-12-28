package com.ornnplanner.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The OBS scene the app controls ({@code docs/ao-vivo-obs.md}): one JSON the frontend's obsScene.js writes and reads, kept
 * in {@code aprendizado} (never exported) and in memory, because the OBS page asks for it every second.
 */
@Component
public class ObsSceneStore {

    private static final String KEY = "obs_cena";
    private static final int MAX_CHARS = 20_000;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private Map<String, Object> kept;
    private String version = "-";

    public ObsSceneStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The scene (empty = never set: the page draws the default one). */
    public synchronized Map<String, Object> read() {
        if (kept == null) {
            kept = Map.of();
            try {
                List<Map<String, Object>> rows = jdbc.queryForList("SELECT valor, atualizado FROM aprendizado WHERE chave = ?", KEY);
                if (!rows.isEmpty()) {
                    kept = JSON.readValue(String.valueOf(rows.get(0).get("valor")), new TypeReference<LinkedHashMap<String, Object>>() { });
                    version = String.valueOf(rows.get(0).get("atualizado"));
                }
            } catch (DataAccessException | JsonProcessingException e) {
                kept = Map.of();   // no table (the public copy) or an unreadable row: the default scene
            }
        }
        return kept;
    }

    public synchronized String version() {
        read();
        return version;
    }

    public synchronized Map<String, Object> write(Map<String, Object> next) {
        String text;
        try {
            text = JSON.writeValueAsString(next);
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cena ilegível.");
        }
        if (text.length() > MAX_CHARS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A cena está grande demais: encurte o letreiro.");
        }
        String now = Instant.now().toString();
        jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado", KEY, text, now);
        kept = new LinkedHashMap<>(next);
        version = now;
        return kept;
    }
}
