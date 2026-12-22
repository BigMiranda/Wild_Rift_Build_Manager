package com.ornnplanner.nucleo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.api.CaixaController;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.ArenaSetup;
import com.ornnplanner.arena.SkillLevels;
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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 38, step 3: a scenario of the Arena screen fought by the core's {@link ArenaCaixa} (what the box runs, from the
 * same JSON the browser gets: the planner's tree, the fight's seeds, the levels and the brains) is the app's
 * {@code ArenaService.run}, fingerprint for fingerprint; and the screen reads the core's result as it reads the app's.
 */
@SpringBootTest(properties = {"server.port=0"})
class ArenaCaixaParityTest {

    static final ObjectMapper JSON = NucleoJson.mapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("arena-caixa");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    PlannerService planner;

    @Autowired
    ReferenceRepository reference;

    @Autowired
    ArenaService arena;

    @Autowired
    CaixaController caixa;

    @Autowired
    SkillLevels levels;

    @Test
    @SuppressWarnings("unchecked")
    void theBoxsArenaIsTheApps() throws Exception {
        Map<String, UnitProfile> units = new LinkedHashMap<>();
        reference.findUnits().forEach(u -> units.put(u.code, u));
        Map<String, Object> seeds = PlannerParityTest.seeds();
        seeds.put("planos", SeedYaml.load(new ClassPathResource("seed/planos_7_3h.yml")));
        seeds.put("mapa_rift", SeedYaml.load(new ClassPathResource("seed/mapa_7_3d.yml")));
        Object tree = Json.parse(Json.write(Planejador.tree(seeds, planner.referenceData(), units), true));
        Map<String, Object> fight = (Map<String, Object>) Json.parse(caixa.seeds());
        Pedido shared = Pedido.withSeeds(fight.get("catalogo"), fight.get("mapa"), null, null);
        ArenaCaixa box = ArenaCaixa.of(Planejador.of(tree), shared, fight.get("niveis"), Json.parse(caixa.brains()));

        List<ArenaSetup.Scenario> scenarios = scenarios(units);
        assertTrue(scenarios.size() >= 8, "scenarios: " + scenarios.size());
        for (ArenaSetup.Scenario sc : scenarios) {
            // the screen's JSON: the builds inline (the app never writes them back: write-only)
            com.fasterxml.jackson.databind.node.ObjectNode node = JSON.valueToTree(sc);
            for (int i = 0; i < sc.fighters.size(); i++) {
                if (sc.fighters.get(i).build != null) {
                    ((com.fasterxml.jackson.databind.node.ObjectNode) node.get("fighters").get(i))
                            .set("build", JSON.valueToTree(sc.fighters.get(i).build));
                }
            }
            String sent = JSON.writeValueAsString(node);
            ArenaModel.Result app = arena.run(JSON.readValue(sent, ArenaSetup.Scenario.class));
            Map<String, Object> core = box.run(Json.parse(sent));
            ArenaModel.Result back = FightCodec.decArenaModelResult(core);
            assertEquals(Impressao.all(app), Impressao.all(back), sc.name);
            List<String> diff = new ArrayList<>();
            PlannerParityTest.sameShape("", Json.parse(JSON.writeValueAsString(app)), Json.parse(Json.write(core, true)), diff);
            assertEquals(List.of(), diff, "the app's JSON against the core's: " + sc.name);
        }
    }

    /** 1 x 1, 2 x 2 and 3 x 3 with every kind of brain, a plan, a level, a ragdoll wearing items and one standing. */
    private List<ArenaSetup.Scenario> scenarios(Map<String, UnitProfile> units) {
        List<ItemDef> shop = new ArrayList<>();
        for (ItemDef i : planner.referenceData().items.values()) {
            if (i.cost >= 2500 && !"bota".equalsIgnoreCase(i.category)) {
                shop.add(i);
            }
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> sheets = (Map<String, Object>) arena.kits().get("campeoes");
        List<String> codes = new ArrayList<>();
        for (UnitProfile u : units.values()) {
            if (sheets.containsKey(u.name) && codes.size() < 12) {
                codes.add(u.code);
            }
        }
        String[] brains = {"script", "tactical", "auto", "tactical_stand"};
        String level = levels.keys().isEmpty() ? null : levels.keys().get(0);
        List<ArenaSetup.Scenario> out = new ArrayList<>();
        int k = 0;
        for (int size = 1; size <= 3; size++) {
            for (int v = 0; v < 3; v++) {
                ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
                sc.name = size + "x" + size + " #" + v;
                sc.duration = 20;
                for (int team = 0; team < 2; team++) {
                    for (int i = 0; i < size; i++) {
                        ArenaSetup.Slot s = new ArenaSetup.Slot();
                        s.team = team;
                        s.build = build(codes.get(k % codes.size()), shop, k);
                        s.minute = 8.0 + 4 * (k % 4);
                        s.brain = brains[k % brains.length];
                        if (k % 5 == 2) {
                            s.plan = k % 2 == 0 ? "trocar_recuar" : "segurar";
                        }
                        if (k % 7 == 3 && level != null) {
                            s.skill = level;
                            s.skillSeed = 17L * k;
                        }
                        sc.fighters.add(s);
                        k++;
                    }
                }
                out.add(sc);
            }
        }
        ArenaSetup.Scenario dummies = new ArenaSetup.Scenario();
        dummies.name = "bonecos";
        dummies.duration = 15;
        ArenaSetup.Slot me = new ArenaSetup.Slot();
        me.build = build(codes.get(0), shop, 3);
        me.minute = 14.0;
        me.brain = "tactical";
        dummies.fighters.add(me);
        ArenaSetup.Slot worn = new ArenaSetup.Slot();
        worn.team = 1;
        worn.dummy = new ArenaModel.Dummy();
        worn.dummy.items = new ArrayList<>(List.of(shop.get(1).id, shop.get(4).id));
        dummies.fighters.add(worn);
        ArenaSetup.Slot plain = new ArenaSetup.Slot();
        plain.team = 1;
        plain.dummy = new ArenaModel.Dummy();
        plain.dummy.behavior = "reage";
        dummies.fighters.add(plain);
        out.add(dummies);
        return out;
    }

    private BuildData.Build build(String code, List<ItemDef> shop, int k) {
        BuildData.Build b = new BuildData.Build();
        b.name = "arena " + code + " " + k;
        b.unitCode = code;
        b.goldPerMin = 650 + 25 * (k % 5);
        b.xpPerMin = 600 + 30 * (k % 4);
        b.steps = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            b.steps.add(new BuildData.Step(shop.get((k * 7 + i * 5) % shop.size()).id, true));
        }
        b.spells = new ArrayList<>(List.of("Flash", "Incendiar"));
        return b;
    }
}
