package com.ornnplanner.arena.style;

import com.ornnplanner.seed.RuneCatalog;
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

/** Rodada 28: the game plans of {@code planos_<patch>.yml} (all EST) and their resolution for a fighter. */
@Component
public class PlanCatalog {

    private final Map<String, Object> seed;
    private final RuneCatalog runes;

    public PlanCatalog(@Value("${planner.seed.plans:classpath:seed/planos_7_3h.yml}") Resource file, RuneCatalog runes) {
        this.runes = runes;
        try (InputStream in = file.getInputStream()) {
            Map<String, Object> s = new Yaml().load(in);
            this.seed = s == null ? new LinkedHashMap<>() : s;
        } catch (IOException e) {
            throw new IllegalStateException("planos: " + e.getMessage(), e);
        }
    }

    public Map<String, Object> seed() {
        return seed;
    }

    /** The plans in the seed's order: key, name (pt / en), description, resource. */
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> plans = GamePlan.map(seed.get("planos"));
        if (plans == null) {
            return out;
        }
        plans.forEach((k, v) -> {
            Map<String, Object> p = GamePlan.map(v);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("chave", k);
            row.put("nome", p.get("nome"));
            row.put("nome_en", p.get("nome_en"));
            row.put("descricao", p.get("descricao"));
            row.put("descricao_en", p.get("descricao_en"));
            row.put("recurso", p.get("recurso"));
            row.put("est", true);
            out.add(row);
        });
        return out;
    }

    public boolean known(String key) {
        Map<String, Object> plans = GamePlan.map(seed.get("planos"));
        return plans != null && plans.containsKey(key);
    }

    /** The keystone's window for a plan (troca | cutucada), or null. */
    public String windowOf(String keystone) {
        return keystone == null ? null : runes.find(keystone).map(r -> r.window).orElse(null);
    }

    public boolean isKeystone(String name) {
        return runes.catalog().keystones.stream().anyMatch(r -> r.name.equals(name));
    }

    /** The keystones that open a window of this kind, in the catalog's order. */
    public List<String> keystonesWith(String window) {
        List<String> out = new ArrayList<>();
        for (RuneCatalog.Rune r : runes.catalog().keystones) {
            if (window != null && window.equals(r.window)) {
                out.add(r.name);
            }
        }
        return out;
    }

    /** The plan {@code key} for a fighter with this sheet and keystone (null = no such plan). */
    public GamePlan resolve(String key, Map<String, Object> kit, String keystone) {
        return key == null || key.isBlank() ? null : GamePlan.resolve(seed, key, kit, keystone, windowOf(keystone));
    }
}
