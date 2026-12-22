package com.ornnplanner.arena;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.style.PowerCurveModel;
import com.ornnplanner.arena.style.PowerCurveService;
import com.ornnplanner.arena.style.StyleService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The power timing's fights (opt-in), over a <b>copy</b> of the database (it is opened as it is: give a copy). Each fight
 * is a line of {@code power.out}; the ones already there are not fought again, so a stopped run goes on where it was.
 *
 * <pre>./mvnw test -Dtest=PowerCurveReportTest -Dpower.report=data/copy.db -Dpower.out=target/poder/lutas.jsonl
 *   [-Dpower.champions=Darius,Jinx -Dpower.minutes=20 -Dpower.threads=10]</pre>
 */
@SpringBootTest(properties = {"server.port=0", "spring.datasource.hikari.maximum-pool-size=14"})   // the fights only read
@EnabledIfSystemProperty(named = "power.report", matches = ".+")
class PowerCurveReportTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("planner.db-path", () -> System.getProperty("power.report"));
    }

    @Autowired
    PowerCurveService power;
    @Autowired
    ChampionProfiles profiles;

    @Autowired
    LeagueService league;
    @Autowired
    StyleService styles;
    @Autowired
    PlannerService planner;

    /**
     * The seed {@code poder_medido} from the fights kept ({@code -Dpower.write=src/main/resources/seed/poder_medido_7_3h.yml}):
     * the curve and the shape of {@link PowerCurveModel}, the finished items at the peak from the natural progression, the
     * stacks from the champion's effects and sheet, and the caveats of what the sheet does not play.
     */
    @Test
    @EnabledIfSystemProperty(named = "power.write", matches = ".+")
    @SuppressWarnings("unchecked")
    void writesTheMeasuredSeed() throws Exception {
        List<PowerCurveModel.Fight> fights = new ArrayList<>();
        for (String l : Files.readAllLines(Paths.get(System.getProperty("power.out", "target/poder/lutas.jsonl")), StandardCharsets.UTF_8)) {
            Map<String, Object> m = JSON.readValue(l, Map.class);
            fights.add(new PowerCurveModel.Fight((String) m.get("campeao"), (String) m.get("rota"), (String) m.get("tipo"), num(m, "minuto"),
                    num(m, "dif"), num(m, "margem"), num(m, "nivel")));
            String key = (String) m.get("chave");
            fights.get(fights.size() - 1).block = key.substring(key.indexOf('|') + 1);
        }
        Map<String, Object> seed = power.seed();
        Map<String, Object> gaps = (Map<String, Object>) seed.get("lacunas_que_mudam");
        Map<String, Object> perMinute = (Map<String, Object>) seed.get("acumulos");
        List<Object> textStacks = (List<Object>) seed.get("cresce_com_acumulos");
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        Map<String, Object> out = new TreeMap<>(java.text.Collator.getInstance(new Locale("pt", "BR")));
        for (PowerCurveModel.Curve c : PowerCurveModel.read(fights, seed)) {
            Map<String, Object> kit = styles.kitOf(c.champion);
            List<String> caveats = new ArrayList<>();
            boolean blind = false;
            for (Object g : kit == null || !(kit.get("lacunas") instanceof List) ? List.of() : (List<Object>) kit.get("lacunas")) {
                if (gaps.containsKey(String.valueOf(g))) {
                    caveats.add(String.valueOf(gaps.get(String.valueOf(g))));
                    blind = true;
                }
            }
            boolean inText = textStacks.contains(c.champion);
            if (inText) {
                caveats.add("os acúmulos não contam na medição");
                blind = true;
            }
            boolean stacks = inText || perMinute.containsKey(c.champion) || kit != null && kit.containsKey("acumulos_permanentes");
            // what the sheet misses only grows with time: a champion that already rises without it keeps its shape
            blind &= !PowerCurveModel.LATE.equals(c.shape);
            boolean rough = kit == null || "D".equals(kit.get("qualidade"));
            if (rough) {
                caveats.add("ficha estimada (qualidade D)");
            }
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("rota", c.lane);
            x.put("forma", blind ? null : c.shape);
            x.put("tendencia", blind ? null : c.trend);
            x.put("confianca", blind || c.shape == null ? null : rough ? "baixa" : c.sure);
            List<String> marks = new ArrayList<>();
            if (c.needsLead) {
                marks.add("vantagem");
            }
            if (stacks) {
                marks.add("acumulos");
            }
            x.put("marcas", marks);
            if (c.peakMinute != null && !blind) {
                double sum = 0;
                for (int i = 0; i < 24; i++) {
                    sum += league.items(c.champion, c.peakMinute, List.of("Darius"), 7919L * i + 1, null).stream().map(items::get)
                            .filter(d -> d != null && "aprimorado".equals(d.section) && !d.boots()).count();
                }
                Map<String, Object> peak = new LinkedHashMap<>();
                peak.put("nivel", c.peakLevel);
                peak.put("itens", (int) Math.max(1, Math.round(sum / 24)));
                peak.put("minuto", c.peakMinute);
                x.put("pico", peak);
            }
            x.put("curva", c.moments);
            x.put("vantagem", c.edge);
            x.put("erro", c.error);
            if (!caveats.isEmpty()) {
                x.put("ressalva", String.join("; ", caveats));
            }
            x.values().removeIf(java.util.Objects::isNull);
            out.put(c.champion, x);
        }
        DumperOptions o = new DumperOptions();
        o.setAllowUnicode(true);
        o.setWidth(300);
        o.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);
        StringBuilder sb = new StringBuilder("# GERADO por PowerCurveReportTest (-Dpower.write): o tempo de poder medido na Arena, " + fights.size() + " lutas.\n"
                + "# As regras estão em poder_7_3h.yml. curva: desvios acima ou abaixo dos colegas da rota; tendencia: fim menos cedo;\n"
                + "# erro: o erro padrão da tendencia; vantagem: o que ouro e nível a mais mudam, em desvios da rota.\n"
                + "patch: 7.3h\ncampeoes:\n");
        out.forEach((n, x) -> sb.append("  ").append(n.contains("'") || n.contains(".") ? "\"" + n + "\"" : n).append(": ").append(new Yaml(o).dump(x).trim()).append('\n'));
        Files.write(Paths.get(System.getProperty("power.write")), sb.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println("poder: " + out.size() + " campeões escritos");
    }

    private static double num(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).doubleValue();
    }

    @Test
    @DisabledIfSystemProperty(named = "power.write", matches = ".+")
    void fights() throws Exception {
        Path out = Paths.get(System.getProperty("power.out", "target/poder/lutas.jsonl"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Set<String> have = new HashSet<>();
        if (Files.exists(out)) {
            for (String l : Files.readAllLines(out, StandardCharsets.UTF_8)) {
                have.add(String.valueOf(JSON.readValue(l, Map.class).get("chave")));
            }
        }
        String only = System.getProperty("power.champions");
        List<String> names = new ArrayList<>();
        if (only != null) {
            names.addAll(Arrays.asList(only.split(",")));
        } else {
            profiles.all().forEach(p -> names.add(p.name));
        }
        long end = System.currentTimeMillis() + Math.round(60000 * Double.parseDouble(System.getProperty("power.minutes", "20")));
        ExecutorService pool = Executors.newFixedThreadPool(Integer.getInteger("power.threads", 10));
        List<Future<?>> all = new ArrayList<>();
        int[] count = new int[2];
        long t0 = System.currentTimeMillis();
        for (String n : names) {
            for (PowerCurveService.Spec s : power.specs(n)) {
                if (have.contains(s.key())) {
                    continue;
                }
                all.add(pool.submit(() -> {
                    if (System.currentTimeMillis() > end) {
                        return;
                    }
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("chave", s.key());
                    row.put("campeao", s.champion);
                    row.put("rota", s.lane);
                    row.put("tipo", s.type);
                    row.put("minuto", s.minute);
                    row.put("dif", s.shift);
                    row.put("oponente", s.opponent);
                    try {
                        row.putAll(power.fight(s));
                        String line = JSON.writeValueAsString(row) + "\n";
                        synchronized (count) {
                            Files.write(out, line.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                            count[0]++;
                        }
                    } catch (Exception e) {
                        synchronized (count) {
                            if (count[1]++ < 5) {
                                System.out.println(s.key() + ": " + e);
                            }
                        }
                    }
                }));
            }
        }
        for (Future<?> f : all) {
            f.get();
        }
        pool.shutdown();
        System.out.println("poder: " + all.size() + " pedidas, " + count[0] + " lutadas, " + count[1] + " com erro, "
                + (System.currentTimeMillis() - t0) / 1000 + " s");
    }
}
