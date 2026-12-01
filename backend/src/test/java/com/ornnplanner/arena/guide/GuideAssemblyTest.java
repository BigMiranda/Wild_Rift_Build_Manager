package com.ornnplanner.arena.guide;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 22, part 4: a guide assembled from real cases (pure, synthetic cases). */
class GuideAssemblyTest {

    static GuideAssembly.Candidate cand(String label, Long... order) {
        GuideAssembly.Candidate c = new GuideAssembly.Candidate();
        c.label = label;
        c.order = new ArrayList<>(List.of(order));
        c.boots = Set.of(9L);
        return c;
    }

    static GuideAssembly.CaseScores at(boolean healer, double core, double anti) {
        GuideAssembly.CaseScores c = new GuideAssembly.CaseScores();
        Guide.Context ctx = new Guide.Context();
        Guide.Enemy opp = new Guide.Enemy();
        opp.mechanics = healer ? List.of("cura") : List.of("linha_de_frente");
        opp.subclasses = List.of("Colosso");
        opp.damage = "fisico";
        ctx.laneOpponent = opp;
        ctx.enemies = List.of(opp);
        c.ctx = ctx;
        c.scores = new double[] {core, anti};
        return c;
    }

    @Test
    void aCandidateThatBeatsTheCoreOnlyAgainstHealersBecomesThatBranch() {
        // core: 1, 2, boots 9, 3; anti-heal: 1, 2, boots 9, 7 (the 4th item differs)
        List<GuideAssembly.Candidate> cands = List.of(cand("núcleo", 1L, 2L, 9L, 3L), cand("anti-cura", 1L, 2L, 9L, 7L));
        List<GuideAssembly.CaseScores> cases = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            cases.add(at(false, 0.6, 0.5));   // no healer: the core wins
        }
        for (int i = 0; i < 4; i++) {
            cases.add(at(true, 0.3, 0.55));   // a healer across the lane: anti-heal wins by 25 points
        }
        GuideAssembly.Result r = GuideAssembly.assemble(cands, cases, 3, 0.1, 4);
        assertEquals(1, r.branches.size(), r.branches.toString());
        GuideAssembly.Found f = r.branches.get(0);
        assertEquals("anti-cura", f.label);
        assertTrue(f.condition.type.endsWith("_mecanica") && "cura".equals(f.condition.value), f.when);
        assertEquals(0.4, f.support, 1e-9);
        assertTrue(r.guideNote > r.coreNote, r.guideNote + " vs " + r.coreNote);
        // the tree, as a branched build: the common start hoisted, the branch only the 4th item
        GuideGraph.Shape s = GuideGraph.shape(r.nodes);
        assertEquals(List.of(1L, 2L, 9L, 3L), GuideGraphTest.ids(s.core));
        assertEquals(1, s.branches.size());
        assertEquals(3, s.branches.get(0).at);
        assertEquals(List.of(7L), GuideGraphTest.ids(s.branches.get(0).steps));
    }

    @Test
    void noBranchWhenNoCandidateGainsEnough() {
        List<GuideAssembly.Candidate> cands = List.of(cand("núcleo", 1L, 2L), cand("outra", 1L, 4L));
        List<GuideAssembly.CaseScores> cases = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            cases.add(at(i % 2 == 0, 0.5, 0.51));
        }
        GuideAssembly.Result r = GuideAssembly.assemble(cands, cases, 3, 0.1, 4);
        assertTrue(r.branches.isEmpty());
        assertEquals(List.of(1L, 2L), GuideGraphTest.ids(GuideGraph.shape(r.nodes).core));
    }
}
