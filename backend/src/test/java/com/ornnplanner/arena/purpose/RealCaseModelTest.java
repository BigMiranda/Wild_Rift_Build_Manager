package com.ornnplanner.arena.purpose;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 22, part 2: the real cases (pure). */
class RealCaseModelTest {

    private static Map<String, Map<String, Double>> presence() {
        Map<String, Map<String, Double>> p = new LinkedHashMap<>();
        p.put("Barão", new LinkedHashMap<>(Map.of("Eu", 0.3, "A", 0.5, "B", 0.2, "C", 0.1, "D", 0.05)));
        p.put("Selva", new LinkedHashMap<>(Map.of("J1", 0.4, "J2", 0.3, "A", 0.1)));
        p.put("Meio", new LinkedHashMap<>(Map.of("M1", 0.5, "M2", 0.5)));
        p.put("Dragão", new LinkedHashMap<>(Map.of("D1", 0.6, "D2", 0.4)));
        p.put("Suporte", new LinkedHashMap<>(Map.of("S1", 0.5, "S2", 0.5)));
        return p;
    }

    @Test
    void theMostPresentOpponentsComeFirstAndWeighByPresence() {
        RealCaseModel.Budget b = new RealCaseModel.Budget();
        b.opponents = 3;
        b.minutes = List.of(10.0);
        b.types = List.of("rota");
        List<RealCaseModel.Case> cases = RealCaseModel.cases("Eu", "Barão", presence(), b, 7);
        assertEquals(List.of("A", "B", "C"), cases.stream().map(c -> c.opponent).distinct().collect(java.util.stream.Collectors.toList()));
        assertEquals(0.5 / 0.8, cases.get(0).opponentWeight, 1e-9);
        assertEquals(1.0, cases.stream().mapToDouble(c -> c.weight).sum(), 1e-9);
    }

    @Test
    void compositionsAreDeterministicAndNeverRepeatAChampion() {
        RealCaseModel.Budget b = new RealCaseModel.Budget();
        b.compositions = 3;
        List<RealCaseModel.Case> one = RealCaseModel.cases("Eu", "Barão", presence(), b, 3);
        List<RealCaseModel.Case> two = RealCaseModel.cases("Eu", "Barão", presence(), b, 3);
        assertEquals(one.size(), two.size());
        for (int i = 0; i < one.size(); i++) {
            assertEquals(one.get(i).key(), two.get(i).key());
            Set<String> all = new LinkedHashSet<>(one.get(i).allies);
            all.addAll(one.get(i).enemies);
            all.add("Eu");
            all.add(one.get(i).opponent);
            assertEquals(2 + one.get(i).allies.size() + one.get(i).enemies.size(), all.size(), one.get(i).key());
        }
    }

    @Test
    void aFrontlinerReadsHeldEnemiesAndTheStartAndStructuresOnlyInTheLane() {
        Map<String, Double> victory = Map.of("inicia", 0.3, "segura", 0.3, "vivo", 0.25, "controle", 0.15);
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("duracao", 30.0);
        m.put("tempo_vivo", 30.0);
        m.put("segura", 60.0);       // 2 enemies on average
        m.put("controle", 12.0);     // 4 s every 10 s
        m.put("iniciou", 1.0);
        RealCaseModel.Reading full = RealCaseModel.read(victory, m, 0, "equipe", 14, Map.of("segura", 2.0, "controle", 0.4));
        assertEquals(1.0, full.score, 1e-9);
        m.put("iniciou", 0.0);
        m.put("segura", 15.0);
        RealCaseModel.Reading half = RealCaseModel.read(victory, m, 0, "equipe", 14, Map.of("segura", 2.0, "controle", 0.4));
        assertTrue(half.score < 0.6, String.valueOf(half.score));
        Map<String, Double> split = Map.of("estruturas", 0.5, "duelo", 0.5);
        assertTrue(RealCaseModel.read(split, m, 0, "rota", 14, Map.of()).parts.containsKey("estruturas"));
        assertTrue(!RealCaseModel.read(split, m, 0, "dupla", 14, Map.of()).parts.containsKey("estruturas"));
    }
}
