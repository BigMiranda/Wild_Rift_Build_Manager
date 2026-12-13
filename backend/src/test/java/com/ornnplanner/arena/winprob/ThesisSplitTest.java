package com.ornnplanner.arena.winprob;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The thesis case split by damage type x health scaling: the cells, the sheet's terms and the 2 x 2 reading. */
class ThesisSplitTest {

    @Test
    void cellsKeepTheirType() {
        assertEquals("fisico_com", ForkService.cell("fisico", true));
        assertEquals("magico_sem", ForkService.cell("magico", false));
        assertEquals("magico", ForkService.typeOfCell("magico_sem"));
        assertEquals("fisico", ForkService.typeOfCell("fisico"));
    }

    @Test
    void healthTermsAreCountedAtAnyDepth() {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("tipo", "fisico");
        q.put("vida_max_alvo", List.of(0.04, 0.06));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("cura_vida_max_alvo", 0.1); // a heal, not damage: another key
        r.put("vida_atual_alvo", 0.08);
        Map<String, Object> kit = Map.of("habilidades", Map.of("Q", q, "R", r));
        assertEquals(2, ForkService.countKeys(kit, List.of("vida_max_alvo", "vida_atual_alvo")));
        assertEquals(1, ForkService.countKeys(List.of(kit), List.of("vida_max_alvo")));
        assertEquals(0, ForkService.countKeys(null, List.of("vida_max_alvo")));
    }

    @Test
    void theTwoByTwoReadsEachFactorApart() {
        // an item 4 pp worse wherever the damage scales with health, with no effect of the type
        List<Map<String, Object>> table = new ArrayList<>();
        table.add(row("fisico_com", -0.02, 0.01));
        table.add(row("fisico_sem", 0.02, 0.01));
        table.add(row("magico_com", -0.02, 0.01));
        table.add(row("magico_sem", 0.02, 0.01));
        table.add(row("fisico_com", 0.0, 0.01)); // a second item missing cells: left out
        table.get(4).put("item", "B");
        List<Map<String, Object>> out = ForkService.separate(table);
        assertEquals(1, out.size());
        @SuppressWarnings("unchecked")
        Map<String, double[]> eff = (Map<String, double[]>) out.get(0).get("pareado");
        assertEquals(0.0, eff.get("tipo")[0], 1e-12);
        assertEquals(-0.04, eff.get("vida")[0], 1e-12);
        assertEquals(-0.04, eff.get("vida_no_fisico")[0], 1e-12);
        assertEquals(-0.04, eff.get("vida_no_magico")[0], 1e-12);
        // averaging two differences of four independent cells: se = sqrt(4 x 0.01^2) / 2
        assertEquals(0.01, eff.get("vida")[1], 1e-12);
        assertEquals(Math.sqrt(2) * 0.01, eff.get("vida_no_fisico")[1], 1e-12);
        assertTrue(out.get(0).containsKey("pareado_fim"));
    }

    private static Map<String, Object> row(String cell, double mean, double se) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("item", "A");
        m.put("celula", cell);
        m.put("pareado", new double[] {mean, se, se * 10});
        m.put("pareado_fim", List.of(mean * 2, se * 3));
        return m;
    }
}
