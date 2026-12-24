package com.ornnplanner.arena.impact;

import com.ornnplanner.seed.SeedYaml;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Each patch as a reader wants it: the changes in words (seed {@code notas_patches.yml}) and what the newest complete
 * impact run measured for the changed champions and items. The champions the run reaches through other builds stay in the
 * tool: here only what the notes name.
 */
@Component
public class PatchNotes {

    private final PatchImpactService impact;

    public PatchNotes(PatchImpactService impact) {
        this.impact = impact;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> seed() {
        return (List<Map<String, Object>>) SeedYaml.load(new ClassPathResource("seed/notas_patches.yml")).get("patches");
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> runs = impact.runs();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : seed()) {
            Map<String, Object> m = new LinkedHashMap<>(p);
            m.put("medido", runs.stream()
                    .filter(r -> Objects.equals(r.get("de"), p.get("anterior")) && Objects.equals(r.get("para"), p.get("patch"))
                            && "completo".equals(r.get("orcamento")))
                    .findFirst().map(r -> measured(impact.run(((Number) r.get("id")).longValue()))).orElse(null));
            out.add(m);
        }
        return out;
    }

    /** {campeoes: {name: {forca, ruido, ruido_duelos, partes}}, itens: {name: {custo: [before, after], ouro: [before, after]}}} of a run. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> measured(Map<String, Object> run) {
        Map<String, Object> champions = new LinkedHashMap<>();
        for (Map<String, Object> r : (List<Map<String, Object>>) run.getOrDefault("ranking", List.of())) {
            if (ImpactModel.DIRECT.equals(r.get("kind")) && r.get("force") != null) {
                Map<String, Object> parts = new LinkedHashMap<>((Map<String, Object>) r.getOrDefault("parts", Map.of()));
                parts.remove(ImpactModel.SCORE);   // only says which campaigns to run again
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("forca", r.get("force"));
                m.put("ruido", r.get("noise"));
                m.put("ruido_duelos", r.get("duelsNoise"));
                m.put("partes", parts);
                champions.put(String.valueOf(r.get("champion")), m);
            }
        }
        Map<String, Object> items = new LinkedHashMap<>();
        for (Map<String, Object> i : (List<Map<String, Object>>) run.getOrDefault("itens", List.of())) {
            Map<String, Object> before = (Map<String, Object>) i.get("antes");
            Map<String, Object> after = (Map<String, Object>) i.get("depois");
            if (before != null && after != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("custo", List.of(before.get("cost"), after.get("cost")));
                m.put("ouro", List.of(before.get("effective"), after.get("effective")));
                items.put(String.valueOf(i.get("item")), m);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeoes", champions);
        out.put("itens", items);
        return out;
    }
}
