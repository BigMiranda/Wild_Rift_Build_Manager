package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** A Coletora's executions leave the damage before mitigation; a match without the item stays as read. */
class PreMitigationTest {

    private static Map<String, Object> line(String who, double value, double physical, double pure) {
        return Map.of("jogador", who, "valor", value, "dano", Map.of("fisico", physical, "verdadeiro", pure));
    }

    private static Map<String, Object> victim() {
        return Map.of("dano_sofrido", Map.of(PreMitigation.COLUMN, Map.of("valor", 30000.0)),
                "dicas", Map.of(
                        "geral", Map.of("Total de dano sofrido", Map.of("linhas", List.of(line("a1", 5900, 5000, 900), line("a2", 4000, 3000, 1000)))),
                        "dano_sofrido", Map.of(PreMitigation.COLUMN, Map.of("linhas", List.of(line("a1", 18000, 10000, 8000), line("a2", 7100, 6000, 1100))))));
    }

    @Test
    void theHoldersTrueDamageIsWhatGotThrough() {
        Set<String> holders = PreMitigation.holders(Map.of("a1", List.of("Botas da Velocidade", "A Coletora"), "a2", List.of("Gume do Infinito")));
        assertEquals(Set.of("a1"), holders);
        assertEquals(Map.of("a1", 7100.0), PreMitigation.added(victim(), holders));
        Map<String, Object> out = PreMitigation.without(victim(), holders);
        assertEquals(22900.0, ((Map<?, ?>) ((Map<?, ?>) out.get("dano_sofrido")).get(PreMitigation.COLUMN)).get("valor"));
        List<?> lines = (List<?>) ((Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) out.get("dicas")).get("dano_sofrido")).get(PreMitigation.COLUMN)).get("linhas");
        assertEquals(Map.of("jogador", "a1", "valor", 10900.0, "dano", Map.of("fisico", 10000.0, "verdadeiro", 900.0)), lines.get(0));
        assertEquals(line("a2", 7100, 6000, 1100), lines.get(1), "who does not hold it stays as read");
    }

    @Test
    void withoutTheItemNothingChanges() {
        Map<String, Object> read = victim();
        assertSame(read, PreMitigation.without(read, Set.of()));
    }

    @Test
    void aChampionWhoExecutesCountsLikeTheItem() {
        assertEquals(Set.of("i1"), PreMitigation.holders(Map.of("i1", PreMitigation.with(List.of(), "Pyke"), "i2", PreMitigation.with(List.of(), "Ornn"))));
    }

    @Test
    void theNamesOfALoadoutInItsTwoShapes() {
        assertEquals(List.of("A Coletora"), PreMitigation.names(Map.of("itens", List.of(Map.of("nome", "A Coletora")))));
        assertEquals(List.of("A Coletora"), PreMitigation.names(Map.of("itens", List.of("A Coletora"))));
    }
}
