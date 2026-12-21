package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.engine.Model;
import com.ornnplanner.engine.Stats;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.ItemEffectCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The numbers over the Item tab's icons (tools/leitor/acumulos.py): what each one is (seed estatisticas_partida.yml ›
 * icones), the stat the real-match fights give on top of the item, and the build's rate that reaches it.
 */
class StackedIconsTest {

    @Test
    void theCatalogSaysWhatTheNumberOverAnIconIs() throws Exception {
        CountedStats c = CountedStats.load();
        CountedStats.Label hs = c.icon("Coração de Aço");
        assertNotNull(hs);
        assertEquals("Vida ganha", hs.rotulo);
        assertEquals(Stats.MAX_HEALTH, CountedStats.statCode(hs.status));
        assertNull(c.icon("Lágrima da Deusa").status);   // shown only
        assertNull(c.icon("Item que não existe"));
        // every catalogued item is an icon the reader names, and every `efeito` is an effect of the item with a rate
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        Map<?, ?> items = json.readValue(CountedStats.class.getResourceAsStream("/seed/icones/manifest.json"), Map.class);
        ItemEffectCatalog effects = new ItemEffectCatalog(new ClassPathResource("seed/efeitos_itens_7_3h.yml"),
                new ClassPathResource("seed/precos_status.yml"));
        for (String n : c.all().get("icones").keySet()) {
            assertTrue(items.containsKey(n), "item fora dos ícones: " + n);
            CountedStats.Label l = c.icon(n);
            if (l.efeito != null) {
                assertTrue(effects.effects(n).stream().anyMatch(e -> l.efeito.equals(e.name) && e.rate != null), n + "|" + l.efeito);
            }
        }
    }

    private static Map<String, Object> item(String name, Object stacks) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", name);
        if (stacks != null) {
            m.put("acumulos", stacks);
        }
        return m;
    }

    @Test
    void onlyAReadNumberOfAStatItemIsGivenToTheFights() {
        Map<String, Object> gear = Map.of("itens", List.of(item("Coração de Aço", 973), item("Lágrima da Deusa", 700),
                item("Desespero Eterno", null)));
        Map<String, Long> ids = Map.of("Coração de Aço", 17L, "Lágrima da Deusa", 30L, "Desespero Eterno", 40L);
        List<RealCalibrationService.Stacked> st = RealCalibrationService.stacked(gear, ids);
        assertEquals(1, st.size());
        assertEquals(17L, st.get(0).itemId);
        assertEquals(Stats.MAX_HEALTH, st.get(0).stat);
        assertEquals(973, st.get(0).amount, 1e-9);
        assertEquals("Coração de Aço|Consumo Colossal", st.get(0).effectKey);
        // an unread number (null) counts nothing
        Map<String, Object> unread = new LinkedHashMap<>();
        unread.put("nome", "Coração de Aço");
        unread.put("acumulos", null);
        assertTrue(RealCalibrationService.stacked(Map.of("itens", List.of(unread)), ids).isEmpty());
    }

    @Test
    void theFightHoldsTheShareOfTheMatchAndTheModeledStacksGoOff() {
        RealCalibrationService.Player p = new RealCalibrationService.Player();
        RealCalibrationService.Stacked s = new RealCalibrationService.Stacked();
        s.itemId = 17;
        s.item = "Coração de Aço";
        s.stat = Stats.MAX_HEALTH;
        s.amount = 900;
        s.effectKey = "Coração de Aço|Consumo Colossal";
        p.stacked.add(s);
        BuildData.Build b = new BuildData.Build();
        b.itemSetup = new BuildData.ItemSetup();
        b.itemSetup.rates.put(s.effectKey, new ArrayList<>(List.of(new BuildData.RatePeriod())));
        List<Model.ItemDef> end = RealCalibrationService.stackedItems(p, List.of(17L, 3L), 1, b);
        assertEquals(1, end.size());
        assertEquals(900, end.get(0).stats.get(0).value, 1e-9);
        assertTrue(end.get(0).id < 0);
        assertFalse(b.itemSetup.rates.containsKey(s.effectKey));
        assertEquals(300, RealCalibrationService.stackedItems(p, List.of(17L), 1.0 / 3, b).get(0).stats.get(0).value, 1e-9);
        // not held (left out by the impact report, or not bought yet): nothing on top
        assertTrue(RealCalibrationService.stackedItems(p, List.of(3L), 1, b).isEmpty());
    }

    @Test
    void aStackOfCoracaoDeAcoIsItsFlatHealthPlusItsShareOfTheTotal() {
        List<Map<String, Object>> lines = List.of(
                Map.of("tipo", "Vida Máxima", "valor", 21),
                Map.of("tipo", "Vida Máxima", "ratio", 0.00525, "ref", "Vida Máxima", "escopo", "total"));
        assertEquals(21 + 0.00525 * 4000, RealMatchOpenService.stackWorth(lines, Stats.MAX_HEALTH, 4000), 1e-9);
        assertEquals(0, RealMatchOpenService.stackWorth(lines, Stats.ARMOR, 4000), 1e-9);
    }
}
