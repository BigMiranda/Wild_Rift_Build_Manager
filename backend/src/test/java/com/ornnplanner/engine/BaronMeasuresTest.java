package com.ornnplanner.engine;

import com.ornnplanner.arena.fight.DamageRules;
import com.ornnplanner.arena.rift.RiftRules;
import com.ornnplanner.engine.Model.EngineInput;
import com.ornnplanner.engine.Model.ForgeTier;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.MinutePoint;
import com.ornnplanner.engine.Model.ReferenceData;
import com.ornnplanner.engine.Model.StatGrowth;
import com.ornnplanner.engine.Model.StatLine;
import com.ornnplanner.engine.Model.UnitProfile;
import com.ornnplanner.seed.RuneCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Map;

import static com.ornnplanner.engine.Stats.ARMOR;
import static com.ornnplanner.engine.Stats.MAGIC_RESIST;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rodada 21.a, part 1: the measures of 24 and 27/11/2026 (USU) on Baron, his erosion and the Unshaken rune. The erosion
 * is a fixed cut of Armor and MR before the % of the total (Unshaken) and, on a Living Forge, through it as a negative
 * bonus; the game rounds the sheet up, the engine does not (±2).
 */
class BaronMeasuresTest {

    private ReferenceData ref;
    private Map<String, Object> rules;
    private RuneCatalog runes;

    @BeforeEach
    void setUp() {
        ref = new ReferenceData();
        ref.statPrices.put(ARMOR, 25.0);
        ref.statPrices.put(MAGIC_RESIST, 25.0);
        ref.forgeTiers = List.of(new ForgeTier(1, 0.07), new ForgeTier(7, 0.12), new ForgeTier(10, 0.17),
                new ForgeTier(13, 0.22));
        for (int i = 1; i <= 15; i++) {
            ref.xpTable.put(i, (double) (i - 1));
        }
        rules = new RiftRules(com.ornnplanner.seed.SeedYaml.load(new ClassPathResource("seed/objetivos_7_3d.yml"))).map("objetivos");
        runes = new RuneCatalog(new ClassPathResource("seed/runas_7_3h.yml"), new ClassPathResource("seed/feiticos_7_3h.yml"),
                new ClassPathResource("seed/precos_status.yml"));
    }

    private static UnitProfile unit(String name, double armor, double mr, boolean forge) {
        UnitProfile u = new UnitProfile();
        u.code = name.toUpperCase();
        u.name = name;
        u.livingForge = forge;
        u.stats.put(ARMOR, new StatGrowth(armor, 0));
        u.stats.put(MAGIC_RESIST, new StatGrowth(mr, 0));
        return u;
    }

    /** The last minute of the planner at level 15: the unit, an item of flat Armor / MR, Unshaken, erosion stacks. */
    private MinutePoint at15(UnitProfile u, double armor, double mr, boolean unshaken, int erosion) {
        EngineInput in = new EngineInput();
        in.unit = u;
        in.goldPerMin = 10000;
        in.xpPerMin = 1000;
        if (armor > 0 || mr > 0) {
            ItemDef it = new ItemDef();
            it.id = 1;
            it.name = "Itens medidos";
            it.cost = 0;
            it.stats.add(StatLine.flat(ARMOR, armor));
            it.stats.add(StatLine.flat(MAGIC_RESIST, mr));
            ref.items.put(it.id, it);
            in.itemIds = List.of(it.id);
        } else {
            in.itemIds = List.of();
        }
        if (unshaken) {
            in.runes.add(runes.toItem("Inabalável", 0, -1).orElseThrow());    // no enemy nearby: 3%
        }
        if (erosion > 0) {
            in.objectives = new ObjectiveRules.Objectives();
            in.objectives.erosion = erosion;
            in.objectiveRules = rules;
        }
        List<MinutePoint> series = new TimelineEngine(ref).run(in).series;
        MinutePoint p = series.get(series.size() - 1);
        assertEquals(15, p.level);
        return p;
    }

    @Test
    void unshakenIsAPercentOfTheTotal() {
        // K'Sante level 15 without items: 109 / 68 without the rune, 113 / 71 with it (⌈x 1.03⌉)
        MinutePoint off = at15(unit("K'Sante", 109, 68, false), 0, 0, false, 0);
        assertEquals(109, off.total.get(ARMOR), 0.5);
        assertEquals(68, off.total.get(MAGIC_RESIST), 0.5);
        MinutePoint on = at15(unit("K'Sante", 109, 68, false), 0, 0, true, 0);
        assertEquals(113, on.total.get(ARMOR), 1);
        assertEquals(71, on.total.get(MAGIC_RESIST), 1);
    }

    @Test
    void erosionComesBeforeThePercentOfTheTotalAndThroughTheForge() {
        // K'Sante with Unshaken, 100 stacks: 113 / 71 -> 61 / 19
        MinutePoint ksante = at15(unit("K'Sante", 109, 68, false), 0, 0, true, 100);
        assertEquals(61, ksante.total.get(ARMOR), 2);
        assertEquals(19, ksante.total.get(MAGIC_RESIST), 2);
        // with six items (their flat Armor / MR stand for Placa Gargolítica, Resplendor Vazio, Desespero Eterno,
        // Duplaguarda off, Virtude Radiante and the armor boots): 314 / 282 -> 262 / 230
        MinutePoint items = at15(unit("K'Sante", 109, 68, false), 196, 206, true, 0);
        assertEquals(314, items.total.get(ARMOR), 2);
        assertEquals(282, items.total.get(MAGIC_RESIST), 2);
        MinutePoint itemsEroded = at15(unit("K'Sante", 109, 68, false), 196, 206, true, 100);
        assertEquals(262, itemsEroded.total.get(ARMOR), 2);
        assertEquals(230, itemsEroded.total.get(MAGIC_RESIST), 2);
        // Ornn without items nor the rune: 116 / 68 -> 56 / 8 (−50 x 1.22 of the Forge at level 15 = −61)
        MinutePoint ornn = at15(unit("Ornn", 116, 68, true), 0, 0, false, 100);
        assertEquals(56, ornn.total.get(ARMOR), 2);
        assertEquals(8, ornn.total.get(MAGIC_RESIST), 2);
        assertEquals(1.22, ornn.flatScale.get(ARMOR), 1e-9);
    }

    @Test
    void baronDamageOnLilliaMatchesTheMeasures() {
        // Lillia level 15, Armor 99, MR 54, no erosion (prints 01 and 02): basic 249, laser 276, pulse 83, the three
        // projectiles 137, 98 and 97 (their mean)
        Map<String, Object> b = map(rules.get("barao"));
        double minute = num(map(b.get("minuto_medida")).get("valor"));
        Map<String, Object> ad = map(b.get("dda"));
        double attack = num(ad.get("valor")) + num(ad.get("por_nivel")) * minute / 2;   // as Arena.baron() grows it
        double physical = DamageRules.mitigation(99, 0, 0, 0);
        double magic = DamageRules.mitigation(54, 0, 0, 0);
        assertEquals(249, attack * physical, 2);
        assertEquals(276, special(b, "lasers") * magic, 2);
        assertEquals(83, special(b, "pulso") * magic, 2);
        assertEquals((137 + 98 + 97) / 3.0, special(b, "projeteis") * magic, 2);
    }

    @Test
    void handOfBaronMatchesTheLilliaPrints() {
        // 97 -> 139 AD, 630 -> 737 AP on the sheet (~82 raw before Rabadon's 30%), 99 -> 118 Armor, 54 -> 72 MR
        Map<String, Double> hand = ObjectiveRules.baronHand(rules, 20);
        assertEquals(42, hand.get("Attack Damage"), 1e-9);
        assertEquals(82, hand.get("Ability Power"), 1e-9);
        assertEquals(19, hand.get("Armor"), 1e-9);
        assertEquals(18, hand.get("Magic Resistance"), 1e-9);
        assertEquals(107, hand.get("Ability Power") * 1.3, 1);
    }

    @SuppressWarnings("unchecked")
    private static double special(Map<String, Object> baron, String id) {
        for (Map<String, Object> a : (List<Map<String, Object>>) baron.get("habilidades")) {
            if (id.equals(a.get("id"))) {
                return num(map(a.get("dano")).get("base"));
            }
        }
        throw new AssertionError("sem " + id);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }

    private static double num(Object o) {
        return ((Number) o).doubleValue();
    }
}
