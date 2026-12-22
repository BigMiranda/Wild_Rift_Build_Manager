package com.ornnplanner.arena.style;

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

/**
 * Each champion's power timing, as measured (seed {@code poder_medido_<patch>.yml}, written by
 * {@code PowerCurveReportTest} from {@link PowerCurveService}'s fights through {@link PowerCurveModel}). Read by the
 * guides' conditions, in the app and in the public version alike.
 */
@Component
public class PowerCurveCatalog {

    /** One champion's timing. */
    public static class Power {
        public String campeao;
        public String rota;
        /** cedo | sempre | meio | fim (null = the curve says nothing safe). */
        public String forma;
        /** What the conditions compare: the shape, the marks (vantagem, acumulos) and the peak (pico_1..pico_4). */
        public List<String> keys = new ArrayList<>();
        /** Late minus early strength against its lane's peers, in the lane's spreads. */
        public Double tendencia;
        /** The peak: from which level and how many finished items it is at its best. */
        public Integer picoNivel;
        public Integer picoItens;
        /** Strength against its lane's peers per moment (in spreads: 0 = the lane's average). */
        public Map<String, Double> curva = new LinkedHashMap<>();
        /** How sure the shape is: alta | media | baixa. */
        public String confianca;
        /** What the measure does not see in this champion (null = nothing known). */
        public String ressalva;
    }

    private final Map<String, Power> byName = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    public PowerCurveCatalog(@Value("${planner.seed.power-measured:classpath:seed/poder_medido_7_3h.yml}") Resource file) {
        Map<String, Object> seed;
        try (InputStream in = file.getInputStream()) {
            seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        PowerCurveService.map(seed == null ? null : seed.get("campeoes")).forEach((name, o) -> {
            Map<String, Object> m = (Map<String, Object>) o;
            Power p = new Power();
            p.campeao = name;
            p.rota = (String) m.get("rota");
            p.forma = (String) m.get("forma");
            p.tendencia = m.get("tendencia") == null ? null : PowerCurveService.num(m.get("tendencia"));
            Map<String, Object> peak = PowerCurveService.map(m.get("pico"));
            p.picoNivel = peak.get("nivel") == null ? null : (int) PowerCurveService.num(peak.get("nivel"));
            p.picoItens = peak.get("itens") == null ? null : (int) PowerCurveService.num(peak.get("itens"));
            PowerCurveService.map(m.get("curva")).forEach((k, v) -> p.curva.put(k, PowerCurveService.num(v)));
            p.confianca = (String) m.get("confianca");
            p.ressalva = (String) m.get("ressalva");
            if (p.forma != null) {
                p.keys.add(p.forma);
            }
            if (m.get("marcas") instanceof List) {
                ((List<Object>) m.get("marcas")).forEach(x -> p.keys.add(String.valueOf(x)));
            }
            if (p.picoItens != null) {
                p.keys.add("pico_" + Math.max(1, Math.min(4, p.picoItens)));
            }
            byName.put(name.toLowerCase(java.util.Locale.ROOT), p);
        });
    }

    /** A champion's timing (null = not measured). */
    public Power of(String champion) {
        return champion == null ? null : byName.get(champion.toLowerCase(java.util.Locale.ROOT));
    }

    public List<Power> all() {
        return new ArrayList<>(byName.values());
    }
}
