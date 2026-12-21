package com.ornnplanner.arena.guide;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Rodada 34: the guides' settings, from seed guias_<patch>.yml (exits, stars, the AI notes' warning, names). */
@Component
public class GuideSettings {

    public final int maxExits;
    public final GuideStars.Ruler ruler;
    public final String calibrationWarning;
    /** The whole seed, for the parts that read their own blocks (names of the exits, the campaign). */
    public final Map<String, Object> raw;

    @SuppressWarnings("unchecked")
    public GuideSettings(@Value("${planner.seed.guides:classpath:seed/guias_7_3h.yml}") Resource file) throws IOException {
        Map<String, Object> m;
        try (InputStream in = file.getInputStream()) {
            m = (Map<String, Object>) new Yaml().load(in);
        }
        raw = m == null ? new LinkedHashMap<>() : m;
        Map<String, Object> exits = (Map<String, Object>) raw.getOrDefault("saidas", Map.of());
        maxExits = exits.get("maximo") instanceof Number ? ((Number) exits.get("maximo")).intValue() : 10;
        ruler = GuideStars.Ruler.of((Map<String, Object>) raw.get("estrelas"));
        Object w = raw.get("aviso_calibracao");
        calibrationWarning = w == null ? "pelo simulador (ainda não confere com o real)" : String.valueOf(w);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> block(String key) {
        Object b = raw.get(key);
        return b instanceof Map ? (Map<String, Object>) b : Map.of();
    }
}
