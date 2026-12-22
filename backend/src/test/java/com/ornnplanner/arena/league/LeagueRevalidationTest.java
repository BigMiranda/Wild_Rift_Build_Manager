package com.ornnplanner.arena.league;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ai.PolicyRepository;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The AIs in use measured with older fight rules are measured again; the others, and the AIs out of use, are not. */
class LeagueRevalidationTest {

    private final LeagueService league = mock(LeagueService.class);
    private final LeagueHierarchy hierarchy = mock(LeagueHierarchy.class);
    private final PolicyRepository policies = mock(PolicyRepository.class);
    private final LeagueRevalidation job = new LeagueRevalidation(league, hierarchy, policies);

    private static PolicyRepository.Record ai(long id, String owner) {
        PolicyRepository.Record r = new PolicyRepository.Record();
        r.id = id;
        r.champion = owner;
        r.objective = "liga";
        r.accepted = true;
        return r;
    }

    private static LeagueService.Saved matrix(long policy, String champion, int rules) {
        LeagueService.Saved s = new LeagueService.Saved();
        s.policyId = policy;
        s.champion = champion;
        s.matrix = new LeagueModel.Matrix();
        s.matrix.rules = rules;
        return s;
    }

    @Test
    void onlyTheAisInUseOfOlderRules() {
        PolicyRepository.Record old = ai(1, "Ornn");
        PolicyRepository.Record ornn = ai(2, "Ornn");
        PolicyRepository.Record tank = ai(3, "class:Tanque");
        when(policies.list(null)).thenReturn(List.of(old, ornn, tank));
        when(hierarchy.inUse("Ornn")).thenReturn(ornn);
        when(hierarchy.inUse("class:Tanque")).thenReturn(tank);
        // newest first: Ornn's own AI is of today, the class AI playing Ornn and its rotation are not
        when(league.matrices()).thenReturn(List.of(matrix(2, "Ornn", LeagueModel.FIGHT_RULES), matrix(3, "Ornn", 1),
                matrix(3, "*", 1), matrix(2, "Ornn", 1), matrix(1, "Ornn", 1)));
        Map<String, List<PolicyRepository.Record>> work = job.stale();
        assertEquals(List.of("*|class:Tanque", "Ornn"), List.copyOf(work.keySet()));
        assertEquals(List.of(tank), work.get("Ornn"));
    }

    @Test
    void withNothingOldItEndsAtOnce() {
        when(policies.list(null)).thenReturn(List.of());
        when(league.matrices()).thenReturn(List.of());
        assertFalse(job.start(1).running);
        verify(league, never()).validateMany(any(), any(), anyInt(), any());
    }

    @Test
    void aMatrixFromBeforeIsOfTheFirstRulesAndTheSeedFollowsTheCode() throws Exception {
        assertEquals(1, new ObjectMapper().readValue("{\"fights\":3}", LeagueModel.Matrix.class).rules);
        assertEquals(LeagueModel.FIGHT_RULES, LeagueModel.matrix(List.of(), new boolean[0], new boolean[0]).rules);
        try (InputStream in = getClass().getResourceAsStream("/seed/regras_luta.yml")) {
            Map<?, ?> seed = new org.yaml.snakeyaml.Yaml().load(in);
            assertEquals(LeagueModel.FIGHT_RULES, seed.get("versao"));
            assertTrue(((Map<?, ?>) seed.get("historico")).containsKey(LeagueModel.FIGHT_RULES));
        }
    }
}
