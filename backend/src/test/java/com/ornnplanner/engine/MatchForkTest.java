package com.ornnplanner.engine;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.MatchService;
import com.ornnplanner.arena.rift.MacroPolicy;
import com.ornnplanner.arena.rift.MatchModel;
import com.ornnplanner.arena.rift.MatchState;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 27, part 2: a fork's copies play the same match up to the decision, so they reach it in the same state (the
 * same win probability, no selection bias), and each copy is deterministic. Part 1: the match keeps a state every 5
 * minutes.
 */
@SpringBootTest(properties = {"server.port=0"})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MatchForkTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("match-fork").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    MatchService matches;
    @Autowired
    BuildRepository builds;
    @Autowired
    PlannerService planner;

    private final ObjectMapper json = com.ornnplanner.seed.NucleoJson.mapper();
    private MatchModel.Request request;
    private final Map<String, Long> ids = new LinkedHashMap<>();

    @BeforeAll
    void builds() {
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        request = new MatchModel.Request();
        request.limit = 20;
        String[][] team = {{"ORNN", "Coração de Aço"}, {"RUMBLE", "Cutelo Negro"}, {"RENEKTON", "Cutelo Negro"},
            {"DARIUS", "Cutelo Negro"}, {"ORNN", "Égide de Fogo Solar"}};
        long folder = builds.insertFolder("Bifurcação");
        List<Long> saved = new ArrayList<>();
        for (String[] t : team) {
            BuildData.Build b = new BuildData.Build();
            b.folderId = folder;
            b.name = t[0] + " " + t[1];
            b.unitCode = t[0];
            b.goldPerMin = 700;
            b.xpPerMin = 700;
            b.steps = new ArrayList<>(List.of(new BuildData.Step(ids.get(t[1]), true),
                    new BuildData.Step(ids.get("Égide de Fogo Solar".equals(t[1]) ? "Coração de Aço" : "Égide de Fogo Solar"), true)));
            saved.add(builds.insertBuild(b));
        }
        for (int side = 0; side < 2; side++) {
            for (long id : saved) {
                MatchModel.Slot s = new MatchModel.Slot();
                s.buildId = id;
                s.team = side;
                request.slots.add(s);
            }
        }
    }

    /** The seat 0's (Ornn: Coração de Aço, Égide) next purchase after its first item: these two items in this order. */
    private MatchService.Fork fork(String first, String second, long after) {
        MatchService.Fork f = new MatchService.Fork();
        f.seat = 0;
        f.atSteps = 1;
        f.minSeconds = 0;
        f.order = List.of(ids.get("Coração de Aço"), ids.get(first), ids.get(second));
        f.after = after;
        f.later = List.of(300.0);
        return f;
    }

    private String print(MatchService.Forked f) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append(f.result.winner).append('@').append(f.result.seconds);
        for (MatchModel.Player p : f.result.players) {
            sb.append(" | ").append(p.goldEarned).append('/').append(p.deaths).append('/').append(p.order);
        }
        sb.append(" later ").append(json.writeValueAsString(f.later));
        return sb.toString();
    }

    @Test
    void everyCopyReachesTheDecisionInTheSameState() throws Exception {
        MatchService.Draft d = matches.draft(request);
        MacroPolicy script = matches.scripted();
        MatchService.Forked a = matches.run(d, 7, 20, script, script, fork("Égide de Fogo Solar", "Cutelo Negro", 1), false);
        MatchService.Forked b = matches.run(d, 7, 20, script, script, fork("Cutelo Negro", "Égide de Fogo Solar", 1), false);
        MatchService.Forked c = matches.run(d, 7, 20, script, script, fork("Égide de Fogo Solar", "Cutelo Negro", 2), false);
        assertNotNull(a.at);
        assertTrue(a.at.t > 0 && a.at.spent[0] > 0, "decided after the first item, at " + a.at.t);
        assertEquals(json.writeValueAsString(a.at), json.writeValueAsString(b.at), "another item, the same state at the decision");
        assertEquals(json.writeValueAsString(a.at), json.writeValueAsString(c.at), "another seed after it, the same state at the decision");
        assertTrue(a.applied && b.applied);
        // the decision changed the seat's build in that copy only (its timeline: components first, then the item)
        List<Long> ob = b.result.players.get(0).order;
        List<Long> oa = a.result.players.get(0).order;
        long cutelo = ids.get("Cutelo Negro");
        long egide = ids.get("Égide de Fogo Solar");
        assertTrue(ob.contains(cutelo) && ob.indexOf(cutelo) < ob.indexOf(egide), "copy b: " + ob);
        assertTrue(oa.indexOf(egide) < oa.indexOf(cutelo), "copy a: " + oa);
        // a state 5 minutes after the decision
        assertEquals(1, a.later.size());
        assertEquals(a.at.t + 300, a.later.get(0).t, 0.25);
        // after the decision the seeds differ: the matches do too
        assertNotEquals(print(a), print(c));
    }

    @Test
    void aCopyIsDeterministic() throws Exception {
        MatchService.Draft d = matches.draft(request);
        MacroPolicy script = matches.scripted();
        String one = print(matches.run(d, 8, 20, script, script, fork("Cutelo Negro", "Égide de Fogo Solar", 3), false));
        String two = print(matches.run(matches.draft(request), 8, 20, script, script, fork("Cutelo Negro", "Égide de Fogo Solar", 3), false));
        assertEquals(one, two);
    }

    /** The champions a batch of matches shares (the pool) change nothing: the same matches, also played at the same time. */
    @Test
    void aBatchThatSharesItsChampionsPlaysTheSameMatches() throws Exception {
        MacroPolicy script = matches.scripted();
        List<BuildData.Build> chosen = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Integer> teams = new ArrayList<>();
        for (MatchModel.Slot s : request.slots) {
            BuildData.Build b = builds.findBuild(s.buildId).orElseThrow();
            chosen.add(b);
            names.add(b.name);
            teams.add(s.team);
        }
        List<String> roles = matches.draft(request).roles();
        List<String> styles = java.util.Collections.nCopies(chosen.size(), null);
        List<String> alone = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            alone.add(print(matches.run(matches.draftOf(chosen, names, teams, roles, styles), 20 + k, 12, script, script, null, false)));
        }
        MatchService.Pool pool = new MatchService.Pool();
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(3);
        try {
            List<java.util.concurrent.Future<String>> together = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                long seed = 20 + k;
                together.add(ex.submit(() -> print(matches.run(matches.draftOf(chosen, names, teams, roles, styles, pool), seed, 12, script, script, null, false))));
            }
            for (int k = 0; k < 3; k++) {
                assertEquals(alone.get(k), together.get(k).get(), "seed " + (20 + k));
            }
        } finally {
            ex.shutdownNow();
        }
    }

    @Test
    void theMatchKeepsAStateEveryFiveMinutes() {
        MatchService.Draft d = matches.draft(request);
        MatchModel.Result r = matches.run(d, 9, 20, matches.scripted(), matches.scripted());
        assertEquals((int) Math.floor(r.seconds / 300 + 1e-9), r.states.size(), "states at 5, 10, 15... until " + r.seconds);
        MatchState s = r.states.get(0);
        assertEquals(300, s.t, 0.25);
        assertEquals(10, s.seats());
        for (int i = 0; i < 10; i++) {
            assertTrue(s.gold[i] >= 500, "gold " + s.gold[i]);
            assertTrue(s.stats[i][0] > 0, "max health");
            assertTrue(s.spent[i] <= s.gold[i] + 1);
        }
    }
}
