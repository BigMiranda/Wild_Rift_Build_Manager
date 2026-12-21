package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 22, part 2: a small real-case run of an Ornn build, the same twice (deterministic across threads). */
@SpringBootTest(properties = {"server.port=0", "planner.meta-path=./target/sem-meta/meta.json"})
class RealCaseServiceTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("real-cases").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    RealCaseService cases;
    @Autowired
    PlannerService planner;

    static BuildData.Build ornn(PlannerService planner) {
        BuildData.Build b = new BuildData.Build();
        b.name = "Ornn caso real";
        b.unitCode = "ORNN";
        b.goldPerMin = 650;
        b.xpPerMin = 650;
        b.steps = new ArrayList<>();
        for (String n : List.of("Coração de Aço", "Passos de Mercúrio", "Égide de Fogo Solar", "Armadura de Espinhos")) {
            long id = planner.itemViews().stream().filter(i -> n.equals(i.name)).findFirst().orElseThrow().id;
            b.steps.add(new BuildData.Step(id, true));
        }
        return b;
    }

    @Test
    void aSmallRunIsTheSameTwiceAndReadsThePurpose() {
        RealCaseModel.Budget b = new RealCaseModel.Budget();
        b.opponents = 2;
        b.minutes = List.of(14.0);
        b.types = List.of("rota", "equipe");
        b.paces = List.of("padrao", "atras");
        BuildData.Build build = ornn(planner);
        RealCaseService.Report one = cases.measure(build, "linha_de_frente_que_inicia", "Barão", b, 5, null, null);
        RealCaseService.Report two = cases.measure(build, "linha_de_frente_que_inicia", "Barão", b, 5, null, null);
        assertEquals(8, one.fights);
        assertTrue(one.cells.stream().allMatch(c -> c.error == null), one.cells.stream().map(c -> String.valueOf(c.error)).toString());
        assertEquals(one.note, two.note, 1e-12);
        for (int i = 0; i < one.cells.size(); i++) {
            assertEquals(one.cells.get(i).score, two.cells.get(i).score, 1e-12, one.cells.get(i).kase.key());
        }
        assertFalse(one.byPace.isEmpty());
        assertTrue(one.cells.get(0).parts.containsKey("segura"), one.cells.get(0).parts.toString());
        assertTrue(one.note > 0 && one.note <= 100, String.valueOf(one.note));
    }
}
