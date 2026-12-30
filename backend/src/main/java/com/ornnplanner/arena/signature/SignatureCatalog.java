package com.ornnplanner.arena.signature;

import com.ornnplanner.seed.SeedYaml;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rodada 40: each champion's measured signature (seed {@code assinatura_medida_<patch>.yml}, written by
 * {@code SignatureCampaignTest}): per minute the shares and rates of {@link SignatureItems#pack}, and which orders of
 * items the real fights confirmed.
 */
@Component
public class SignatureCatalog {

    private final Map<String, Object> seed;

    public SignatureCatalog(@Value("${planner.seed.signature-measured:classpath:seed/assinatura_medida_7_3i.yml}") Resource file) {
        this.seed = SeedYaml.load(file);
    }

    public Map<String, Object> champions() {
        return SignatureFights.map(seed.get("campeoes"));
    }

    /** A champion's reading ({patch, minuto_dos_itens, minutos: {6: ..}, defesa, duelo}); null = not measured. */
    public Map<String, Object> of(String champion) {
        Map<String, Object> c = SignatureFights.map(champions().get(champion));
        if (c.isEmpty()) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeao", champion);
        out.put("patch", seed.get("patch"));
        out.put("minuto_dos_itens", seed.get("minuto_dos_itens"));
        Map<String, Object> minutes = new LinkedHashMap<>();
        ((Map<?, ?>) c).forEach((k, v) -> {
            if (String.valueOf(k).matches("\\d+")) {
                minutes.put(String.valueOf(k), v);
            } else {
                out.put(String.valueOf(k), v);
            }
        });
        out.put("minutos", minutes);
        return out;
    }
}
