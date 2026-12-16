package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The reports of misreadings: applied over the read numbers, the read value kept, taken back when removed. */
class ReadingReportsTest {

    private static Map<String, Object> cell(Object valor, Object pct) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("valor", valor);
        c.put("pct", pct);
        return c;
    }

    private static Map<String, Object> measures() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("dano_causado", new LinkedHashMap<>(Map.of("Dano causado", cell(null, 13))));
        m.put("estatisticas", Map.of("itens", List.of(Map.of("nome", "Coração de Aço", "numeros", List.of(1)))));
        return m;
    }

    @Test
    @SuppressWarnings("unchecked")
    void aReportWithTheRightValueIsAppliedAndTheReadValueKept() {
        List<Map<String, Object>> reports = List.of(
                Map.of("jogador", "a4", "tipo", "celula", "visao", "dano_causado", "coluna", "Dano causado", "certo", cell(26923, 13)),
                Map.of("jogador", "a4", "tipo", "kda", "certo", Map.of("abates", 16, "mortes", 5, "assistencias", 12)),
                Map.of("jogador", "a4", "tipo", "numeros", "aba", "itens", "linha", 0, "certo", List.of(2719)),
                Map.of("jogador", "a2", "tipo", "kda", "certo", Map.of("abates", 0, "mortes", 0, "assistencias", 0)),
                Map.of("jogador", "a4", "tipo", "celula", "visao", "ouro", "coluna", "Total de ouro"));   // no value: only a report
        Map<String, Object> out = ReadingReports.apply(measures(), "a4", reports);
        Map<String, Object> c = (Map<String, Object>) ((Map<String, Object>) out.get("dano_causado")).get("Dano causado");
        assertEquals(26923, c.get("valor"));
        assertEquals(true, c.get("corrigido"));
        assertNull(((Map<String, Object>) c.get("lido")).get("valor"));
        assertEquals(5, ((Map<String, Object>) out.get("kda")).get("mortes"));
        Map<String, Object> row = ((List<Map<String, Object>>) ((Map<String, Object>) out.get("estatisticas")).get("itens")).get(0);
        assertEquals(List.of(2719), row.get("numeros"));
        assertEquals(List.of(1), row.get("lido"));
        assertFalse(out.containsKey("ouro"));

        // applied again (a second save) it stays the same; with no reports the read numbers come back
        assertEquals(out, ReadingReports.apply(out, "a4", reports));
        Map<String, Object> back = ReadingReports.apply(out, "a4", List.of());
        assertEquals(measures().get("dano_causado"), back.get("dano_causado"));
        assertNull(back.get("kda"));
        Map<String, Object> row2 = ((List<Map<String, Object>>) ((Map<String, Object>) back.get("estatisticas")).get("itens")).get(0);
        assertEquals(List.of(1), row2.get("numeros"));
        assertFalse(row2.containsKey("corrigido"));
    }

    @Test
    void theScreensOfAReportAreTheOnesThatShowItsPlace() {
        List<String> files = List.of("01-placar.webp", "10-dados-0-geral.webp", "10-dados-2-dano_causado.webp", "10-dados-3-dano_sofrido.webp",
                "10-dados-4-ouro.webp", "11-dica-dano_causado-a4.webp", "20-runa-a4.webp", "30-item-a4.webp", "30-item-a5.webp");
        assertEquals(List.of("01-placar.webp", "10-dados-0-geral.webp", "10-dados-2-dano_causado.webp", "10-dados-3-dano_sofrido.webp"),
                ReadingReports.screensFor(Map.of("jogador", "a4", "tipo", "kda"), files));
        assertEquals(List.of("10-dados-2-dano_causado.webp", "11-dica-dano_causado-a4.webp"),
                ReadingReports.screensFor(Map.of("jogador", "a4", "tipo", "celula", "visao", "dano_causado", "coluna", "Dano causado"), files));
        assertEquals(List.of("30-item-a4.webp"), ReadingReports.screensFor(Map.of("jogador", "a4", "tipo", "numeros", "aba", "itens", "linha", 1), files));
        assertNotNull(ReadingReports.invalid(Map.of("jogador", "x9", "tipo", "kda")));
        assertNotNull(ReadingReports.invalid(Map.of("jogador", "a1", "tipo", "celula")));
        assertTrue(ReadingReports.invalid(Map.of("jogador", "a1", "tipo", "numeros", "aba", "runas", "linha", 0)) == null);
    }
}
