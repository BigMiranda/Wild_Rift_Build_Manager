package com.ornnplanner.nucleo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.UnitProfile;
import com.ornnplanner.repo.ReferenceRepository;
import com.ornnplanner.seed.NucleoJson;
import com.ornnplanner.seed.SeedYaml;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 38: a build's timeline from the core's planner ({@link Planejador}, what the browser runs) is the app's
 * ({@code PlannerService.calculate}), bit for bit, with everything the browser receives passing through JSON text: the
 * seeds, the reference data, the units and the build. Then the same builds in the core compiled for the browser
 * ({@code nucleo/target/navegador/nucleo.wasm}) in Node ({@code tools/planejador_paridade.mjs}), skipped when the
 * browser build or Node is missing ({@code -Dnucleo.node=<node>} picks the Node).
 */
@SpringBootTest(properties = {"server.port=0"})
class PlannerParityTest {

    static final ObjectMapper JSON = NucleoJson.mapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("planejador");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    PlannerService planner;

    @Autowired
    ReferenceRepository reference;

    /** The seed files the planner reads, under the tree's names (the app's current ones). */
    static Map<String, Object> seeds() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runas", SeedYaml.load(new ClassPathResource("seed/runas_7_3h.yml")));
        m.put("feiticos", SeedYaml.load(new ClassPathResource("seed/feiticos_7_3h.yml")));
        m.put("precos", SeedYaml.load(new ClassPathResource("seed/precos_status.yml")));
        m.put("campeoes", SeedYaml.load(new ClassPathResource("seed/campeoes_7_3h.yml")));
        m.put("efeitos_itens", SeedYaml.load(new ClassPathResource("seed/efeitos_itens_7_3h.yml")));
        m.put("regras_loja", SeedYaml.load(new ClassPathResource("seed/regras_loja.yml")));
        m.put("kits", SeedYaml.load(new ClassPathResource("seed/kits_7_3h.yml")));
        m.put("lentidao", SeedYaml.load(new ClassPathResource("seed/lentidao_7_3f.yml")));
        m.put("objetivos", SeedYaml.load(new ClassPathResource("seed/objetivos_7_3d.yml")));
        m.put("retratos", new LinkedHashMap<String, Object>());
        return m;
    }

    @Test
    void theBrowsersTimelineIsTheApps() throws Exception {
        Map<String, UnitProfile> units = new LinkedHashMap<>();
        reference.findUnits().forEach(u -> units.put(u.code, u));
        Object tree = Json.parse(Json.write(Planejador.tree(seeds(), planner.referenceData(), units), true));
        Planejador browser = Planejador.of(tree);

        List<BuildData.Build> builds = builds(units);
        assertTrue(builds.size() >= 20, "builds: " + builds.size());
        int points = 0;
        List<Object> cases = new ArrayList<>();
        for (BuildData.Build b : builds) {
            String app = Json.write(PlannerCodec.encModelTimelineResult(planner.calculate(b)), true);
            String sent = JSON.writeValueAsString(b);
            String core = Json.write(browser.timeline(Json.parse(sent)), true);
            assertEquals(app, core, b.name);
            // and the screens read it as they read the app's answer (Jackson's JSON): same values, past the nulls
            Object jackson = Json.parse(JSON.writeValueAsString(planner.calculate(b)));
            List<String> diff = new ArrayList<>();
            sameShape("", jackson, Json.parse(core), diff);
            assertEquals(List.of(), diff, "the app's JSON against the core's: " + b.name);
            points += planner.calculate(b).series.size();
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("nome", b.name);
            c.put("build", sent);
            c.put("esperado", app);
            cases.add(c);
        }
        assertTrue(points > 500, "series points: " + points);
        inTheBrowser(Json.write(tree, true), cases);
    }

    /** The same builds in the core compiled for the browser, in Node. */
    @SuppressWarnings("unchecked")
    private static void inTheBrowser(String tree, List<Object> cases) throws Exception {
        Path build = NUCLEO_WASM;
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(build), "no browser build: " + build);
        Path dir = Paths.get("target/planejador-paridade");
        Files.createDirectories(dir);
        Files.write(dir.resolve("planejador.json"), tree.getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("builds.json"), Json.write(cases, true).getBytes(StandardCharsets.UTF_8));
        String node = System.getProperty("nucleo.node", "node");
        Process p;
        try {
            p = new ProcessBuilder(node, Paths.get("../tools/planejador_paridade.mjs").toString(), build.toString(), dir.toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        } catch (IOException e) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "no node: " + node);
            return;
        }
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        assertEquals(0, p.waitFor(), out);
        Map<String, Object> r = (Map<String, Object>) Json.parse(out.substring(out.lastIndexOf('\n') + 1));
        System.out.println("planejador no navegador: " + r);
        assertEquals(r.get("total"), r.get("iguais"), String.valueOf(r.get("diferentes")));
    }

    /**
     * Whether a screen reads the core's tree as the app's: every value of the app's answer is there and equal (numbers
     * as doubles); the core may write more (nulls, fields the app's JSON leaves out), never other values.
     */
    @SuppressWarnings("unchecked")
    static void sameShape(String at, Object app, Object core, List<String> diff) {
        if (diff.size() > 20) {
            return;
        }
        if (app instanceof Map) {
            if (!(core instanceof Map)) {
                diff.add(at + ": not an object in the core");
                return;
            }
            for (Map.Entry<String, Object> e : ((Map<String, Object>) app).entrySet()) {
                Map<String, Object> c = (Map<String, Object>) core;
                if (e.getValue() == null) {
                    continue;
                }
                if (!c.containsKey(e.getKey())) {
                    diff.add(at + "." + e.getKey() + ": missing in the core");
                } else {
                    sameShape(at + "." + e.getKey(), e.getValue(), c.get(e.getKey()), diff);
                }
            }
        } else if (app instanceof List) {
            List<Object> a = (List<Object>) app;
            if (!(core instanceof List) || ((List<Object>) core).size() != a.size()) {
                diff.add(at + ": another list in the core");
                return;
            }
            for (int i = 0; i < a.size(); i++) {
                sameShape(at + "[" + i + "]", a.get(i), ((List<Object>) core).get(i), diff);
            }
        } else if (app instanceof Number) {
            if (!(core instanceof Number) || ((Number) app).doubleValue() != ((Number) core).doubleValue()) {
                diff.add(at + ": " + app + " in the app, " + core + " in the core");
            }
        } else if (!String.valueOf(app).equals(String.valueOf(core))) {
            diff.add(at + ": " + app + " in the app, " + core + " in the core");
        }
    }

    static final Path NUCLEO_WASM = Paths.get("../nucleo/target/navegador/nucleo.wasm");

    /** Builds that touch every part of the assembly: items with effects, runes with rates, skill orders, the ragdoll. */
    private List<BuildData.Build> builds(Map<String, UnitProfile> units) {
        List<ItemDef> shop = new ArrayList<>();
        for (ItemDef i : planner.referenceData().items.values()) {
            if (i.cost >= 2500 && !"bota".equalsIgnoreCase(i.category)) {
                shop.add(i);
            }
        }
        assertTrue(shop.size() > 30, "items: " + shop.size());
        Map<String, Object> runes = SeedYaml.load(new ClassPathResource("seed/runas_7_3h.yml"));
        @SuppressWarnings("unchecked")
        List<String> keystones = new ArrayList<>(((Map<String, Object>) runes.get("fundamentais")).keySet());
        @SuppressWarnings("unchecked")
        List<String> minor = new ArrayList<>(((Map<String, Object>) runes.get("runas")).keySet());
        List<BuildData.Build> out = new ArrayList<>();
        int k = 0;
        for (String code : units.keySet()) {
            if (k >= 24) {
                break;
            }
            BuildData.Build b = new BuildData.Build();
            b.name = "paridade " + code;
            b.unitCode = code;
            b.goldPerMin = 650 + 25 * (k % 5);
            b.xpPerMin = 600 + 30 * (k % 4);
            b.steps = new ArrayList<>();
            for (int s = 0; s < 6; s++) {
                b.steps.add(new BuildData.Step(shop.get((k * 7 + s * 5) % shop.size()).id, s % 2 == 0));
            }
            b.runePage = new BuildData.RunePage();
            b.runePage.keystone = keystones.get(k % keystones.size());
            b.runePage.primaryRunes = new ArrayList<>(List.of(minor.get(k % minor.size()), minor.get((k + 3) % minor.size()),
                    minor.get((k + 6) % minor.size())));
            b.runePage.secondaryRune = minor.get((k + 9) % minor.size());
            BuildData.RatePeriod p = new BuildData.RatePeriod();
            p.start = 2;
            p.perMinute = 1.5;
            b.runePage.rates = new LinkedHashMap<>();
            b.runePage.rates.put(b.runePage.keystone, new ArrayList<>(List.of(p)));
            b.championSetup = new BuildData.ChampionSetup();
            b.championSetup.skillOrder = k % 2 == 0 ? List.of(1, 2, 3) : List.of(3, 1, 2);
            out.add(b);
            k++;
        }
        return out;
    }
}
