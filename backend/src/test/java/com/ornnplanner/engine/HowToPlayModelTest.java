package com.ornnplanner.engine;

import com.ornnplanner.arena.style.HowToPlayModel;
import com.ornnplanner.arena.style.ResponseModel;
import com.ornnplanner.arena.style.StyleRatingModel;
import com.ornnplanner.arena.style.ThreatProfileModel;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 28, part 5: the "Como jogar" card is the seed's templates filled with measures, nothing else. */
class HowToPlayModelTest {

    private static Map<String, Object> seed() throws Exception {
        try (InputStream in = HowToPlayModelTest.class.getResourceAsStream("/seed/como_jogar_7_3h.yml")) {
            return new Yaml().load(in);
        }
    }

    private static ThreatProfileModel.Phase phase(String key, int fights, double won, double trade) {
        ThreatProfileModel.Phase p = new ThreatProfileModel.Phase();
        p.phase = key;
        p.fights = fights;
        p.measures.put("venceu", won);
        p.measures.put("sobreviveu", won);
        p.measures.put("troca_media", trade);
        p.measures.put("trocas_por_min", 6.0);
        p.measures.put("corpo", 0.5);
        p.damageType = "físico";
        p.damageTypeEn = "physical";
        ThreatProfileModel.Label l = new ThreatProfileModel.Label();
        l.key = "contato_repetitivo";
        l.name = "contato repetitivo";
        l.nameEn = "repeated contact";
        p.labels.add(l);
        return p;
    }

    private static HowToPlayModel.Input input() {
        HowToPlayModel.Input in = new HowToPlayModel.Input();
        in.champion = "Teste";
        in.styleKey = "Barão|x|troca_longa|K";
        in.planName = "Troca longa";
        in.planText = "Fica na troca.";
        in.mine.put("rota_inicio", phase("rota_inicio", 10, 0.4, 2.0));
        in.mine.put("rota_fim", phase("rota_fim", 30, 0.8, 4.0));
        StyleRatingModel.Part duels = new StyleRatingModel.Part();
        duels.mean = 60;
        duels.low = 50;
        duels.high = 70;
        duels.n = 40;
        in.parts.put("duelos", duels);
        return in;
    }

    private static List<String> kinds(HowToPlayModel.CardPhase p) {
        return p.sentences.stream().map(s -> s.kind).collect(Collectors.toList());
    }

    @Test
    void theLaneIsBothLanePhasesWeightedByFights() throws Exception {
        HowToPlayModel.Card c = HowToPlayModel.card(seed(), input());
        HowToPlayModel.CardPhase lane = c.phases.get(0);
        assertEquals("rotas", lane.key);
        assertEquals(List.of("plano", "ritmo", "resultado", "efetividade"), kinds(lane));
        // (10 x 40% + 30 x 80%) / 40 = 70%; trades (10 x 2 + 30 x 4) / 40 = 3,5 s
        assertTrue(lane.sentences.get(2).text.startsWith("Vence 70% e sobrevive a 70% das lutas (40 lutas)"), lane.sentences.get(2).text);
        assertTrue(lane.sentences.get(1).text.contains("~3,5 s"), lane.sentences.get(1).text);
        assertTrue(lane.sentences.get(1).textEn.contains("~3.5 s"), lane.sentences.get(1).textEn);
        assertEquals(40, lane.sentences.get(2).measure.get("lutas"));
    }

    @Test
    void aPhaseWithoutFightsSaysSoAndATemplateWithoutItsMeasureIsLeftOut() throws Exception {
        HowToPlayModel.Card c = HowToPlayModel.card(seed(), input());
        HowToPlayModel.CardPhase mid = c.phases.get(1);
        assertEquals("meio", mid.key);
        assertEquals(List.of("sem_medida"), kinds(mid));   // the plan only once; no "equipe" part: no effectiveness
        assertNull(HowToPlayModel.fill("{a} e {b}", Map.of("a", "1")));
        assertEquals("1 e 2", HowToPlayModel.fill("{a} e {b}", Map.of("a", "1", "b", "2")));
    }

    @Test
    void theOpponentAndTheRecipeOnlyWhereMeasured() throws Exception {
        HowToPlayModel.Input in = input();
        in.opponent = "Rival";
        in.theirs.put("rota_fim", phase("rota_fim", 12, 0.5, 3.0));
        in.profileNames.put("contato_repetitivo", new String[]{"contato repetitivo", "repeated contact"});
        ResponseModel.Entry good = entry("feridas", "corta-cura", 5.5, "entra");
        ResponseModel.Entry bad = entry("bota_rm", "bota de RM", -4.0, "ruim");
        ResponseModel.Entry neutral = entry("feitico", "Curar", 0.2, "neutra");
        in.responses.addAll(List.of(neutral, bad, good));
        HowToPlayModel.Card c = HowToPlayModel.card(seed(), in);
        HowToPlayModel.CardPhase lane = c.phases.get(0);
        assertTrue(kinds(lane).contains("ameaca"));
        List<HowToPlayModel.Sentence> resp = lane.sentences.stream().filter(s -> s.kind.startsWith("resposta")).collect(Collectors.toList());
        assertEquals(2, resp.size());   // the neutral one stays out
        assertEquals("resposta_entra", resp.get(0).kind);   // the bigger |Δ| first
        assertTrue(resp.get(0).text.startsWith("Contra contato repetitivo: corta-cura mede 5,5 pontos"), resp.get(0).text);
        assertEquals("receita", resp.get(0).measure.get("fonte"));
        assertTrue(resp.get(1).text.startsWith("Evite bota de RM"), resp.get(1).text);
        // the recipe was measured in the lane only
        assertFalse(kinds(c.phases.get(2)).stream().anyMatch(k -> k.startsWith("resposta")));
    }

    @Test
    void theCardReadsTheRecipeAsWrittenWithoutMeasuringAgain() {
        ResponseModel.Entry good = entry("feridas", "corta-cura", 5.5, "entra");
        ResponseModel.Entry bad = entry("bota_rm", "bota de RM", -4.0, "ruim");
        String yaml = ResponseModel.write("7.3h", "2026-12-13", Map.of("limiar", 3), List.of(good, bad), null);
        List<ResponseModel.Entry> back = ResponseModel.read(yaml);
        assertEquals(2, back.size());
        assertEquals("entra", back.get(0).verdict);
        assertEquals("corta-cura", back.get(0).responseName);
        assertEquals(5.5, back.get(0).mean, 1e-9);
        assertEquals(4.5, back.get(0).low, 1e-9);
        assertEquals("ruim", back.get(1).verdict);
        assertTrue(ResponseModel.read("a_mao: []").isEmpty());
    }

    private static ResponseModel.Entry entry(String key, String name, double mean, String verdict) {
        ResponseModel.Entry e = new ResponseModel.Entry();
        e.profile = "contato_repetitivo";
        e.group = "g";
        e.response = key;
        e.responseName = name;
        e.pairs = 6;
        e.mean = mean;
        e.low = mean - 1;
        e.high = mean + 1;
        e.agree = 0.83;
        e.verdict = verdict;
        return e;
    }
}
