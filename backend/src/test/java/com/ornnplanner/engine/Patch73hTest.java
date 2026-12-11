package com.ornnplanner.engine;

import com.ornnplanner.arena.fight.AbilityParser;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.seed.RuneCatalog;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The 7.3h patch notes in the seeds (docs/patches/7.3h.md). */
class Patch73hTest {

    private static final double EPS = 1e-6;
    private static ChampionCatalog champions;

    @BeforeAll
    static void load() {
        champions = new ChampionCatalog(new ClassPathResource("seed/campeoes_7_3h.yml"),
                new ClassPathResource("seed/precos_status.yml"));
    }

    @Test
    void luluGlitterlanceAtRankFourWithOneHundredAbilityPower() {
        AbilityParser.Damage q = AbilityParser.abilities(champions.find("LULU").orElseThrow()).get(0).damage;
        assertEquals("magico", q.type);
        assertEquals(195 + 50, q.at(4, Map.of(Stats.ABILITY_POWER, 100.0), Map.of()), EPS);
    }

    @Test
    void reksaiVoidRushAtRankThreeAgainstThreeThousandHealth() {
        List<AbilityParser.Ability> reksai = AbilityParser.abilities(champions.find("REKSAI").orElseThrow());
        AbilityParser.Damage r = reksai.get(3).damage;
        assertEquals("fisico", r.type);
        // 375 + 110% of 50 bonus AD + 25% of 3000, before resistances
        double total = r.at(3, s -> Stats.ATTACK_DAMAGE.equals(s) ? 150.0 : 0.0,
                s -> Stats.ATTACK_DAMAGE.equals(s) ? 100.0 : 0.0, 3000);
        assertEquals(375 + 55 + 750, total, EPS);
    }

    @Test
    void reksaiMoveSpeedInBothForms() {
        assertEquals(350, champions.moveSpeed("REKSAI", false, 1).orElseThrow(), EPS);
        assertEquals(375, champions.moveSpeed("REKSAI", true, 1).orElseThrow(), EPS);
        assertEquals(390, champions.moveSpeed("REKSAI", true, 4).orElseThrow(), EPS);
    }

    @Test
    @SuppressWarnings("unchecked")
    void fatedAshesCostsLessAndGivesLessAbilityPower() throws Exception {
        Map<String, Object> root;
        try (InputStream in = getClass().getResourceAsStream("/seed/loja_7_3h.yml")) {
            root = new Yaml().load(in);
        }
        Map<String, Object> ashes = ((Map<String, Map<String, Object>>) root.get("itens")).get("Cinzas do Destino");
        assertEquals(800, ((Number) ashes.get("custo")).intValue());
        List<Map<String, Object>> stats = (List<Map<String, Object>>) ashes.get("status");
        assertEquals(30, ((Number) stats.get(0).get("valor")).intValue());
        assertEquals("Poder de Habilidade", stats.get(0).get("tipo"));
    }

    @Test
    void teleportCooldownIsOneHundredEighty() {
        RuneCatalog runes = new RuneCatalog(new ClassPathResource("seed/runas_7_3h.yml"),
                new ClassPathResource("seed/feiticos_7_3h.yml"), new ClassPathResource("seed/precos_status.yml"));
        RuneCatalog.Spell teleport = runes.catalog().spells.stream().filter(s -> "Teleporte".equals(s.name)).findFirst().orElseThrow();
        assertEquals(180, teleport.cooldown.intValue());
    }
}
