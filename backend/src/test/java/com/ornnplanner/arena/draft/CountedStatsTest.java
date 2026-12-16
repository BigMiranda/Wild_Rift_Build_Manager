package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The catalog of the Item / Rune tabs' numbers and the item sheet's means of them. */
class CountedStatsTest {

    @Test
    void theCatalogNamesEveryNumberOfARune() {
        CountedStats c = CountedStats.load();
        List<CountedStats.Label> l = c.of("runas", "Coleção de Olhos");
        assertEquals(4, l.size());   // "8/8" is two numbers
        assertEquals("segundos", l.get(3).unidade);
        assertTrue(c.of("itens", "Item que não existe").isEmpty());
        assertFalse(c.all().get("itens").isEmpty());
    }

    @Test
    void everyCataloguedNameIsAnIconTheReaderCanName() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        Map<?, ?> items = json.readValue(CountedStats.class.getResourceAsStream("/seed/icones/manifest.json"), Map.class);
        Map<?, ?> runes = json.readValue(CountedStats.class.getResourceAsStream("/seed/runas/manifest.json"), Map.class);
        for (String n : CountedStats.load().all().get("itens").keySet()) {
            assertTrue(items.containsKey(n), "item fora dos ícones: " + n);
        }
        for (String n : CountedStats.load().all().get("runas").keySet()) {
            assertTrue(runes.containsKey(n), "runa fora dos ícones: " + n);
        }
    }

    @Test
    void theMeansArePerMatchPerMinuteAndPerThousandGoldOnlyForAmounts() {
        CountedStats.Label dmg = new CountedStats.Label();
        dmg.rotulo = "Dano Mágico adicional";
        dmg.tipo = "dano";
        CountedStats.Label pct = new CountedStats.Label();
        pct.rotulo = "Progresso";
        pct.unidade = "%";
        List<Object[]> games = new ArrayList<>();
        games.add(new Object[] {Arrays.asList(1000, 100), 20.0});
        games.add(new Object[] {Arrays.asList(3000, 50), 30.0});
        games.add(new Object[] {Arrays.asList(2000), 20.0});              // the second number run over: the first still counts
        games.add(new Object[] {Arrays.asList(9, 9, 9), 20.0});           // more numbers than the catalog: another row's
        games.add(new Object[] {Arrays.asList(null, 80), 25.0});          // unread first number
        List<Map<String, Object>> m = CountedStats.means(List.of(dmg, pct), games, 2500);
        assertEquals(2, m.size());
        assertEquals(3, m.get(0).get("n"));
        assertEquals(2000.0, ((double[]) m.get(0).get("media"))[0], 1e-9);
        assertEquals(800.0, ((double[]) m.get(0).get("por_mil_ouro"))[0], 1e-9);   // 2000 of a 2500-gold item
        assertArrayEquals(new double[] {(50 + 100 + 100) / 3.0}, new double[] {((double[]) m.get(0).get("por_minuto"))[0]}, 0.06);
        assertEquals(3, m.get(1).get("n"));
        assertFalse(m.get(1).containsKey("por_minuto"));
        assertFalse(m.get(1).containsKey("por_mil_ouro"));
    }
}
