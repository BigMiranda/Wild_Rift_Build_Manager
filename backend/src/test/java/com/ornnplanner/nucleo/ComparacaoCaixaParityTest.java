package com.ornnplanner.nucleo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.api.CaixaController;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.BuildDelta;
import com.ornnplanner.arena.QuickCompare;
import com.ornnplanner.arena.QuickCompareService;
import com.ornnplanner.arena.SeenBy;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The site's item comparison ({@link ComparacaoCaixa}) answers what the app's does ({@code /api/quick/...} and the
 * passives' values), bit for bit, with everything the browser receives passing through JSON text; then the same
 * requests in the core compiled for the browser, in Node ({@code tools/comparacao_paridade.mjs}), skipped when the
 * browser build or Node is missing.
 */
@SpringBootTest(properties = {"server.port=0"})
class ComparacaoCaixaParityTest {

    static final ObjectMapper JSON = NucleoJson.mapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("comparacao-caixa");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    PlannerService planner;

    @Autowired
    ReferenceRepository reference;

    @Autowired
    QuickCompareService quick;

    @Autowired
    ArenaService arena;

    @Autowired
    CaixaController caixa;

    @Test
    @SuppressWarnings("unchecked")
    void theSitesComparisonIsTheApps() throws Exception {
        Map<String, UnitProfile> units = new LinkedHashMap<>();
        reference.findUnits().forEach(u -> units.put(u.code, u));
        Map<String, Object> seeds = PlannerParityTest.seeds();
        seeds.put("planos", SeedYaml.load(new ClassPathResource("seed/planos_7_3h.yml")));
        seeds.put("mapa_rift", SeedYaml.load(new ClassPathResource("seed/mapa_7_3d.yml")));
        String tree = Json.write(Planejador.tree(seeds, planner.referenceData(), units), true);
        String fightText = caixa.seeds();
        Map<String, Object> fight = (Map<String, Object>) Json.parse(fightText);
        Planejador p = Planejador.of(Json.parse(tree));
        Pedido shared = Pedido.withSeeds(fight.get("catalogo"), fight.get("mapa"), fight.get("rift"), fight.get("regras"));
        Object brains = Json.parse(caixa.brains());
        ComparacaoCaixa site = new ComparacaoCaixa(p, ArenaCaixa.of(p, shared, fight.get("niveis"), brains));

        List<Object> cases = new ArrayList<>();
        int cards = 0;
        int fitting = 0;
        for (Case c : cases(units)) {
            Object app = app(c);
            String asked = "{\"acao\":\"" + c.action + "\",\"pedido\":" + JSON.writeValueAsString(c.body) + "}";
            Object core = site.handle(Json.parse(asked));
            String expected = plain(Json.write(encoded(c.action, app), true));
            assertEquals(expected, plain(Json.write(core, true)), c.name);
            // and the screens read it as they read the app's answer (Jackson's JSON): same values, past the nulls
            List<String> diff = new ArrayList<>();
            PlannerParityTest.sameShape("", Json.parse(plain(JSON.writeValueAsString(app))), Json.parse(expected), diff);
            assertEquals(List.of(), diff, "the app's JSON against the core's: " + c.name);
            cards += app instanceof QuickCompare.Result ? ((QuickCompare.Result) app).cards.size() : 0;
            if (app instanceof Map) {
                fitting += ((Map<Long, QuickCompare.Fit>) app).values().stream().filter(f -> f.fits).count();
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("nome", c.name);
            m.put("pedido", asked);
            m.put("esperado", expected);
            cases.add(m);
        }
        assertTrue(cards > 40, "cards: " + cards);
        assertTrue(fitting > 50, "items that fit: " + fitting);
        inTheBrowser(tree, fightText, Json.write(Map.of("niveis", fight.get("niveis"), "cerebros", brains), true), cases);
    }

    private static final class Case {
        String name;
        String action;
        Object body;
    }

    private static Case ask(String name, String action, Object body) {
        Case c = new Case();
        c.name = name + " " + action;
        c.action = action;
        c.body = body;
        return c;
    }

    /** The time an answer took is the only thing that may differ. */
    private static String plain(String json) {
        return json.replaceFirst("\"ms\":[^,}]+", "\"ms\":0");
    }

    private Object app(Case c) {
        switch (c.action) {
            case "compare":
                return quick.compare((QuickCompare.Request) c.body);
            case "suggest":
                return quick.suggest((QuickCompare.Request) c.body);
            case "fits":
                return quick.fits((QuickCompare.Request) c.body);
            case "delta":
                return quick.delta((QuickCompare.DeltaRequest) c.body);
            default:
                return arena.effectValues(((QuickCompare.Request) c.body).build, ((QuickCompare.Request) c.body).minute);
        }
    }

    @SuppressWarnings("unchecked")
    private static Object encoded(String action, Object o) {
        if (o instanceof QuickCompare.Result) {
            return PlannerCodec.encQuickCompareResult((QuickCompare.Result) o);
        }
        if (o instanceof BuildDelta.Delta) {
            return PlannerCodec.encBuildDeltaDelta((BuildDelta.Delta) o);
        }
        if ("fits".equals(action)) {
            Map<String, Object> m = new LinkedHashMap<>();
            ((Map<Long, QuickCompare.Fit>) o).forEach((id, f) -> m.put(String.valueOf(id), PlannerCodec.encQuickCompareFit(f)));
            return m;
        }
        return o;
    }

    /** Several champions: a slot, a new purchase, under effects, an item that evolves; every kind of question. */
    private List<Case> cases(Map<String, UnitProfile> units) {
        List<ItemDef> shop = new ArrayList<>();
        ItemDef evolved = null;
        for (ItemDef i : planner.referenceData().items.values()) {
            if (i.cost >= 2500 && !i.boots() && "aprimorado".equals(i.section)) {
                shop.add(i);
            }
            if ("evolucao".equals(i.section) && planner.evolveAfter(i.name) != null) {
                evolved = i;
            }
        }
        List<Case> out = new ArrayList<>();
        int k = 0;
        for (UnitProfile u : units.values()) {
            if (k >= 5) {
                break;
            }
            BuildData.Build b = new BuildData.Build();
            b.name = "comparar " + u.code;
            b.unitCode = u.code;
            b.goldPerMin = 650 + 40 * k;
            b.xpPerMin = 600 + 30 * k;
            for (int i = 0; i < 4; i++) {
                b.steps.add(new BuildData.Step(shop.get((k * 7 + i * 5) % shop.size()).id, true));
            }
            b.spells = new ArrayList<>(List.of("Flash", "Incendiar"));
            QuickCompare.Request slot = request(b, k % 4, shop, k);
            out.add(ask(u.code + " no lugar", "compare", slot));
            QuickCompare.Request extra = request(b, null, shop, k + 3);
            extra.atMinute = k % 2 == 0 ? null : 9.5;
            if (evolved != null) {
                extra.candidates.add(evolved.id);
            }
            extra.effects = new ArrayList<>(List.of(new SeenBy.Applied("Cutelo Negro", SeenBy.ARMOR_SHRED, 0.3),
                    new SeenBy.Applied("Presas da Serpente", SeenBy.SHIELD_CUT, 0.45)));
            extra.physicalShare = 0.7;
            out.add(ask(u.code + " compra nova sob efeitos", "compare", extra));
            QuickCompare.Request best = request(b, 1, shop, k);
            best.criterion = List.of("mista", "fisica", "magica", "ouro").get(k % 4);
            out.add(ask(u.code, "suggest", best));
            out.add(ask(u.code, "fits", request(b, k % 2 == 0 ? 2 : null, shop, k)));
            QuickCompare.DeltaRequest d = new QuickCompare.DeltaRequest();
            d.build = b;
            d.minute = 14.0 + k;
            if (k % 2 == 0) {
                d.change = BuildDelta.Change.item(0, shop.get(k + 9).id, null);
            } else {
                List<Long> order = new ArrayList<>();
                for (int i = 3; i >= 0; i--) {
                    order.add(b.steps.get(i).itemId);
                }
                d.change = BuildDelta.Change.order(order);
            }
            out.add(ask(u.code, "delta", d));
            QuickCompare.Request v = request(b, null, shop, k);
            v.minute = 16.0;
            out.add(ask(u.code, "valores", v));
            k++;
        }
        return out;
    }

    private static QuickCompare.Request request(BuildData.Build b, Integer slot, List<ItemDef> shop, int k) {
        QuickCompare.Request r = new QuickCompare.Request();
        r.build = b;
        r.slot = slot;
        for (int i = 0; i < 3; i++) {
            r.candidates.add(shop.get((k * 11 + i * 4 + 2) % shop.size()).id);
        }
        return r;
    }

    /** The same requests in the core compiled for the browser, in Node. */
    @SuppressWarnings("unchecked")
    private static void inTheBrowser(String tree, String seeds, String arenaData, List<Object> cases) throws Exception {
        Path wasm = PlannerParityTest.NUCLEO_WASM;
        assumeTrue(Files.exists(wasm), "no browser build: " + wasm);
        Path dir = Paths.get("target/comparacao-paridade");
        Files.createDirectories(dir);
        Files.write(dir.resolve("planejador.json"), tree.getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("sementes.json"), seeds.getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("arena.json"), arenaData.getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("pedidos.json"), Json.write(cases, true).getBytes(StandardCharsets.UTF_8));
        String node = System.getProperty("nucleo.node", "node");
        Process p;
        try {
            p = new ProcessBuilder(node, Paths.get("../tools/comparacao_paridade.mjs").toString(), wasm.toString(), dir.toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        } catch (IOException e) {
            assumeTrue(false, "no node: " + node);
            return;
        }
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        assertEquals(0, p.waitFor(), out);
        Map<String, Object> r = (Map<String, Object>) Json.parse(out.substring(out.lastIndexOf('\n') + 1));
        System.out.println("comparação no navegador: " + r);
        assertEquals(r.get("total"), r.get("iguais"), String.valueOf(r.get("diferentes")));
    }
}
