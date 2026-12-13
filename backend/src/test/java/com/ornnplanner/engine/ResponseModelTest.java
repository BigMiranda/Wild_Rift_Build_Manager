package com.ornnplanner.engine;

import com.ornnplanner.arena.style.ResponseModel;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 28, part 4: the recipe from the pairs' deltas, and the generated file that keeps the hand-written part. */
class ResponseModelTest {

    private static final Map<String, Object> CRITERIA = Map.of("limiar", 3, "z", 1.96, "cobertura", 0.6, "minimo_pares", 3);

    private static ResponseModel.Pair pair(String me, String opp, String response, double points) {
        ResponseModel.Pair p = new ResponseModel.Pair();
        p.me = me;
        p.opponent = opp;
        p.group = "Lutador · duelista · troca_longa";
        p.profile = List.of("contato_repetitivo", "fisico");
        p.response = response;
        p.responseName = response;
        p.delta.put(ResponseModel.POINTS, points);
        p.delta.put("vida_final", points / 100);
        return p;
    }

    private static List<ResponseModel.Pair> pairs(String response, double... points) {
        List<ResponseModel.Pair> out = new ArrayList<>();
        for (int i = 0; i < points.length; i++) {
            out.add(pair("eu" + i, "ele" + i, response, points[i]));
        }
        return out;
    }

    private static ResponseModel.Entry only(List<ResponseModel.Entry> es, String profile) {
        return es.stream().filter(e -> e.profile.equals(profile)).findFirst().orElseThrow();
    }

    @Test
    void aResponseWithNoEffectGivesZeroAndStaysOut() {
        List<ResponseModel.Entry> es = ResponseModel.aggregate(CRITERIA, pairs("nada", 0, 0, 0, 0, 0));
        ResponseModel.Entry e = only(es, "contato_repetitivo");
        assertEquals(0, e.mean, 1e-9);
        assertEquals("neutra", e.verdict);
        String file = ResponseModel.write("7.3h", "2026-12-13", CRITERIA, es, null);
        assertTrue(file.contains("receitas: []"));
        assertTrue(file.contains("ruins: []"));
    }

    @Test
    void aSteadyGainEntersAndASteadyLossIsKeptAsBad() {
        List<ResponseModel.Pair> ps = new ArrayList<>(pairs("boa", 6, 5, 7, 4, 6));
        ps.addAll(pairs("ruim", -6, -5, -7, -4, -6));
        List<ResponseModel.Entry> es = ResponseModel.aggregate(CRITERIA, ps);
        ResponseModel.Entry good = es.stream().filter(e -> e.response.equals("boa") && e.profile.equals("fisico")).findFirst().orElseThrow();
        ResponseModel.Entry bad = es.stream().filter(e -> e.response.equals("ruim") && e.profile.equals("fisico")).findFirst().orElseThrow();
        assertEquals("entra", good.verdict);
        assertTrue(good.low > 0);
        assertEquals(1.0, good.agree, 1e-9);
        assertEquals(0.056, good.others.get("vida_final"), 1e-9);
        assertEquals("ruim", bad.verdict);
        Map<String, Object> y = new Yaml().load(ResponseModel.write("7.3h", "2026-12-13", CRITERIA, es, null));
        Map<String, Object> gen = (Map<String, Object>) y.get("gerado");
        assertEquals(2, ((List<?>) gen.get("receitas")).size(), "one per profile label");
        assertEquals(2, ((List<?>) gen.get("ruins")).size());
    }

    @Test
    void aMixedResponseNamesThePairsThatDisagree() {
        List<ResponseModel.Entry> es = ResponseModel.aggregate(CRITERIA, pairs("mista", 12, 10, -8, 9, -6));
        ResponseModel.Entry e = only(es, "fisico");
        assertEquals("neutra", e.verdict);
        assertEquals(2, e.disagree.size());
        assertTrue(e.disagree.get(0).startsWith("eu2 x ele2"));
        assertEquals("poucos", only(ResponseModel.aggregate(CRITERIA, pairs("rara", 9, 9)), "fisico").verdict);
    }

    @Test
    void theHandWrittenPartIsNeverOverwritten() {
        String first = ResponseModel.write("7.3h", "2026-12-13", CRITERIA, List.of(), null);
        String mine = first.replace("a_mao: []", "a_mao:\n  # contra Teemo, compro RM cedo\n  - {perfil: cutucada, resposta: bota_rm}");
        String again = ResponseModel.write("7.3h", "2026-12-14", CRITERIA,
                ResponseModel.aggregate(CRITERIA, pairs("boa", 6, 5, 7, 4, 6)), mine);
        assertTrue(again.contains("# contra Teemo, compro RM cedo\n  - {perfil: cutucada, resposta: bota_rm}"));
        assertTrue(again.contains("2026-12-14"));
        Map<String, Object> y = new Yaml().load(again);
        assertEquals(1, ((List<?>) y.get("a_mao")).size());
    }
}
