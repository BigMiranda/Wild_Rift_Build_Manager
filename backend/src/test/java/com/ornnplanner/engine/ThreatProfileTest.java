package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ai.TacticalPolicy;
import com.ornnplanner.arena.style.GamePlan;
import com.ornnplanner.arena.style.ThreatProfileModel;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 28, parts 2 and 8: a threat profile read from the Arena's delivery measures. A melee test champion that heals
 * on hit reads "contato repetitivo · sustento"; the same test champion in two styles (the long trade and the poke in the
 * window) reads two different profiles; the labels are deterministic.
 */
class ThreatProfileTest {

    static final Map<String, Object> THREATS;

    static {
        try (InputStream in = new ClassPathResource("seed/perfis_ameaca_7_3h.yml").getInputStream()) {
            THREATS = new Yaml().load(in);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Object> kit(boolean poke) {
        Map<String, Object> hit = new LinkedHashMap<>();
        hit.put("nome", "Golpe que cura");
        hit.put("forma", "alvo");
        hit.put("recarga", 3);
        hit.put("alcance", 400);
        hit.put("dano", Map.of("tipo", "fisico", "base", 40));
        hit.put("efeitos", Map.of("cura_por_campeao", Map.of("base", 60)));
        Map<String, Object> abilities = new LinkedHashMap<>();
        abilities.put("1", hit);
        if (poke) {
            Map<String, Object> bolt = new LinkedHashMap<>();
            bolt.put("nome", "Raio");
            bolt.put("forma", "alvo");
            bolt.put("recarga", 2.5);
            bolt.put("alcance", 750);
            bolt.put("dano", Map.of("tipo", "magico", "base", 70));
            abilities.put("2", bolt);
        }
        Map<String, Object> kit = new LinkedHashMap<>();
        kit.put("raio", 80);
        kit.put("alcance", 175);
        kit.put("espera_ataque", 0.25);
        kit.put("habilidades", abilities);
        return kit;
    }

    private static Map<String, Double> fight(Map<String, Object> kit, String plan, double seconds) {
        Arena.Input a = ArenaScenarios.champion("Darius", 0, 3000, 0, 2500, 70, 60);
        a.kit = kit;
        a.forms = new LinkedHashMap<>();
        a.f.ranks = new int[] {1, 1, 1, 1};
        a.policy = new TacticalPolicy(a.priority);
        a.delivery = true;
        if (plan != null) {
            a.plan = GamePlan.resolve(GamePlanTest.PLANS, plan, kit, null, null);
        }
        Arena.Input b = ArenaScenarios.champion("Ornn", 1, 3500, 0, 6000, 60, 60);
        b.f.ranks = new int[4];
        b.autoAbilities = false;
        b.policy = GamePlanTest.GUARD;
        Result r = new Arena(ArenaScenarios.CATALOG, ArenaScenarios.MAP).run(new ArrayList<>(List.of(a, b)), List.of(), seconds);
        Map<String, Double> m = new LinkedHashMap<>(r.fighters.get(0).delivery);
        m.put("recebido", r.fighters.get(0).taken);
        m.put("cura_propria", r.fighters.get(0).care.healSelf);
        m.put("escudo_proprio", r.fighters.get(0).care.shieldSelf);
        return m;
    }

    private static ThreatProfileModel.Phase read(Map<String, Double> fight) {
        return ThreatProfileModel.read(THREATS, "rota_inicio", ThreatProfileModel.derive(List.of(fight)), 1, List.of(), "C");
    }

    private static List<String> keys(ThreatProfileModel.Phase p) {
        List<String> out = new ArrayList<>();
        p.labels.forEach(l -> out.add(l.key));
        return out;
    }

    @Test
    void aMeleeChampionThatHealsReadsRepeatedContactAndSustain() {
        Map<String, Double> m = fight(kit(false), null, 20);
        assertNotNull(m.get("dano"));
        assertTrue(m.get("dano") > 0 && m.get("cura_propria") > 0, m.toString());
        ThreatProfileModel.Phase p = read(m);
        List<String> got = keys(p);
        assertTrue(got.contains("contato_repetitivo"), p.text + " " + p.measures);
        assertTrue(got.contains("sustento"), p.text + " " + p.measures);
        assertTrue(p.text.contains("contato repetitivo") && p.text.contains("sustento (cura)"), p.text);
        assertTrue(p.text.endsWith("físico"), p.text);
        assertFalse(got.contains("cutucada"), p.text);
    }

    @Test
    void twoStylesOfTheSameChampionReadTwoProfiles() {
        ThreatProfileModel.Phase trade = read(fight(kit(true), "troca_longa", 25));
        ThreatProfileModel.Phase poke = read(fight(kit(true), "cutucar_janela", 25));
        assertNotEquals(trade.text, poke.text);
        assertTrue(keys(poke).contains("cutucada"), poke.text + " " + poke.measures);
        assertFalse(keys(trade).contains("cutucada"), trade.text + " " + trade.measures);
        assertTrue(poke.measures.get("cutucada") > trade.measures.get("cutucada"));
    }

    @Test
    void theLabelsAreDeterministic() {
        ThreatProfileModel.Phase a = read(fight(kit(true), "cutucar_janela", 20));
        ThreatProfileModel.Phase b = read(fight(kit(true), "cutucar_janela", 20));
        assertEquals(a.text, b.text);
        assertEquals(a.measures, b.measures);
    }

    @Test
    void aGapOfTheSheetMarksTheLabelItTouches() {
        Map<String, Double> m = fight(kit(false), null, 20);
        ThreatProfileModel.Phase p = ThreatProfileModel.read(THREATS, "rota_inicio", ThreatProfileModel.derive(List.of(m)), 1,
                List.of("cura_da_passiva"), "C");
        ThreatProfileModel.Label sustain = p.labels.stream().filter(l -> l.key.equals("sustento")).findFirst().orElseThrow();
        assertTrue(sustain.incomplete);
        assertEquals(List.of("cura_da_passiva"), sustain.gaps);
        assertTrue(p.text.contains("sustento (cura) ⚠"), p.text);
        ThreatProfileModel.Label contact = p.labels.stream().filter(l -> l.key.equals("contato_repetitivo")).findFirst().orElseThrow();
        assertFalse(contact.incomplete);
    }

    @Test
    void theDamageTypeFollowsTheSeedsRule() {
        assertEquals("físico", ThreatProfileModel.damageType(THREATS, Map.of("fisico", 0.8, "magico", 0.2, "verdadeiro", 0.0))[0]);
        assertEquals("físico + mágico", ThreatProfileModel.damageType(THREATS, Map.of("fisico", 0.55, "magico", 0.45, "verdadeiro", 0.0))[0]);
        assertEquals("misto", ThreatProfileModel.damageType(THREATS, Map.of("fisico", 0.4, "magico", 0.35, "verdadeiro", 0.25))[0]);
        assertEquals("physical + true", ThreatProfileModel.damageType(THREATS, Map.of("fisico", 0.6, "magico", 0.1, "verdadeiro", 0.3))[1]);
    }
}
