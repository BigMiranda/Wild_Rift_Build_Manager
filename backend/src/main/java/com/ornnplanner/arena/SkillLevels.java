package com.ornnplanner.arena;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rodada 35: the players' levels of the seed niveis_ia_<patch>.yml ({@link SkillLevel}). */
@Component
public class SkillLevels {

    private final Map<String, SkillLevel> levels = new LinkedHashMap<>();
    private final Map<String, Object> raw;

    @SuppressWarnings("unchecked")
    public SkillLevels(@Value("${planner.seed.levels:classpath:seed/niveis_ia_7_3h.yml}") Resource file) {
        try (InputStream in = file.getInputStream()) {
            Object o = new Yaml().load(in);
            raw = o instanceof Map ? (Map<String, Object>) o : Map.of();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        Object ls = raw.get("niveis");
        if (ls instanceof Map) {
            ((Map<String, Object>) ls).forEach((k, v) -> levels.put(k, SkillLevel.of(k, v instanceof Map ? (Map<String, Object>) v : null)));
        }
    }

    /** The level by key (null or unknown = null: no limitation). */
    public SkillLevel get(String key) {
        return key == null ? null : levels.get(key);
    }

    public boolean known(String key) {
        return key == null || key.isBlank() || levels.containsKey(key);
    }

    /** The keys, hardest first (the seed's order). */
    public List<String> keys() {
        return new ArrayList<>(levels.keySet());
    }

    public List<SkillLevel> all() {
        return new ArrayList<>(levels.values());
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> block(String name) {
        Object o = raw.get(name);
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    /** A fighter's own seed: the scenario's level seed and its place in the scenario (splitmix, any thread). */
    public static long fighterSeed(long seed, int index) {
        long z = seed * 0x9E3779B97F4A7C15L + (index + 1) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
