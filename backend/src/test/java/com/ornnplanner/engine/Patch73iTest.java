package com.ornnplanner.engine;

import com.ornnplanner.arena.fight.AbilityParser;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.seed.SeedYaml;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The 7.3i patch notes in the seeds (docs/patches/7.3i.md). */
class Patch73iTest {

    private static final double EPS = 1e-6;
    private static ChampionCatalog champions;

    @BeforeAll
    static void load() {
        champions = new ChampionCatalog(new ClassPathResource("seed/campeoes_7_3i.yml"),
                new ClassPathResource("seed/precos_status.yml"));
    }

    @Test
    void ezrealTradesAttackDamageForAbilityPower() {
        List<AbilityParser.Ability> ezreal = AbilityParser.abilities(champions.find("EZREAL").orElseThrow());
        Map<String, Double> total = Map.of(Stats.ATTACK_DAMAGE, 200.0, Stats.ABILITY_POWER, 100.0);
        Map<String, Double> bonus = Map.of(Stats.ATTACK_DAMAGE, 100.0);
        assertEquals(115 + 250 + 40, ezreal.get(0).damage.at(4, total, bonus), EPS);
        assertEquals(305 + 85 + 90, ezreal.get(1).damage.at(4, total, bonus), EPS);
    }

    @Test
    void seraphineHighNoteAtRankFour() {
        AbilityParser.Damage q = AbilityParser.abilities(champions.find("SERAPHINE").orElseThrow()).get(0).damage;
        assertEquals(135 + 45, q.at(4, Map.of(Stats.ABILITY_POWER, 100.0), Map.of()), EPS);
    }

    @Test
    void alistarMovesFaster() {
        assertEquals(345, champions.moveSpeed("ALISTAR", false, 1).orElseThrow(), EPS);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theThreeItems() {
        Map<String, Map<String, Object>> shop = (Map<String, Map<String, Object>>)
                SeedYaml.load(new ClassPathResource("seed/loja_7_3i.yml")).get("itens");
        assertEquals(2900, ((Number) shop.get("Ápice da Tempestade").get("custo")).intValue());
        assertEquals(3, shop.values().stream().filter(i -> "alterado".equals(i.get("marcador"))).count());
        Map<String, Map<String, Object>> effects = (Map<String, Map<String, Object>>)
                SeedYaml.load(new ClassPathResource("seed/efeitos_itens_7_3i.yml")).get("itens");
        List<Map<String, Object>> lines = (List<Map<String, Object>>)
                ((Map<String, Object>) effects.get("Virtude Radiante").get("Luz-guia")).get("linhas");
        assertEquals(0.12, ((Number) lines.get(1).get("ratio")).doubleValue(), EPS);
        assertEquals(0.12, ((Number) lines.get(2).get("ratio_por_opcao")).doubleValue(), EPS);
    }
}
