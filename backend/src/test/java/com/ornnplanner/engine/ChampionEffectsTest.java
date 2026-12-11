package com.ornnplanner.engine;

import com.ornnplanner.engine.Model.EngineInput;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.MinutePoint;
import com.ornnplanner.engine.Model.ReferenceData;
import com.ornnplanner.engine.Model.StatLine;
import com.ornnplanner.seed.ChampionCatalog;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Map;

import static com.ornnplanner.engine.Stats.ABILITY_POWER;
import static com.ornnplanner.engine.Stats.ARMOR;
import static com.ornnplanner.engine.Stats.ATTACK_DAMAGE;
import static com.ornnplanner.engine.Stats.MAGIC_RESIST;
import static com.ornnplanner.engine.Stats.MAX_HEALTH;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Champion passives / abilities from campeoes_7_3h.yml, checked against values read in the game's training mode. */
class ChampionEffectsTest {

    private static final double EPS = 1e-6;
    private static ChampionCatalog champions;
    private static ReferenceData ref;

    @BeforeAll
    static void load() {
        champions = new ChampionCatalog(new ClassPathResource("seed/campeoes_7_3h.yml"),
                new ClassPathResource("seed/precos_status.yml"));
        ref = new ReferenceData();
        double[] xp = {0, 280, 660, 1140, 1720, 2400, 3180, 4060, 5040, 6120, 7300, 8580, 9960, 11440, 13020};
        for (int i = 0; i < xp.length; i++) {
            ref.xpTable.put(i + 1, xp[i]);
        }
        ref.items.put(1L, item(1, StatLine.flat(ARMOR, 40)));
        ref.items.put(2L, item(2, StatLine.flat(MAX_HEALTH, 150)));
    }

    private static ItemDef item(long id, StatLine line) {
        ItemDef i = new ItemDef();
        i.id = id;
        i.name = "Item " + id;
        i.cost = 100;
        i.stats.add(line);
        return i;
    }

    /** Stats at minute 0 (level 1, or 15 with a huge XP rate), the given items bought at once. */
    private static Map<String, Double> stats(String code, List<Integer> order, Map<String, Boolean> cond, int level,
                                             Map<String, List<double[]>> rates, double minute, Long... items) {
        EngineInput in = new EngineInput();
        in.unit = champions.units().get(code);
        in.goldPerMin = 1e6;
        in.xpPerMin = level >= 15 ? 1e7 : 0;
        in.itemIds = List.of(items);
        for (ChampionCatalog.EffectItem e : champions.toItems(code, order, null, Map.of(), cond, rates, -1)) {
            in.runes.add(e.item);
            in.runeConditional.add(e.conditional);
        }
        double at = level >= 15 ? Math.max(1, minute) : minute;   // level 15 from minute 1 on
        in.matchEnd = at + 1;
        Model.TimelineResult r = new TimelineEngine(ref).run(in);
        MinutePoint p = r.series.stream().filter(m -> Math.abs(m.minute - at) < 1e-9).findFirst().orElseThrow();
        assertEquals(level, p.level);
        return p.total;
    }

    @Test
    void skillRanksFollowTheOrder() {
        assertArrayEquals(new int[] {1, 0, 0, 0}, ChampionCatalog.ranks(List.of(1, 2, 3), 1));
        assertArrayEquals(new int[] {1, 1, 1, 0}, ChampionCatalog.ranks(List.of(1, 2, 3), 3));
        assertArrayEquals(new int[] {2, 1, 1, 1}, ChampionCatalog.ranks(List.of(1, 2, 3), 5)); // ultimate at 5
        assertArrayEquals(new int[] {1, 1, 0, 0}, ChampionCatalog.ranks(List.of(2, 1, 3), 2));
        assertArrayEquals(new int[] {1, 4, 1, 1}, ChampionCatalog.ranks(List.of(2, 1, 3), 7));
        assertArrayEquals(new int[] {4, 4, 4, 3}, ChampionCatalog.ranks(List.of(3, 2, 1), 15));
        assertArrayEquals(new int[] {1, 0, 0, 0}, ChampionCatalog.ranks(List.of(9, 9, 9), 1)); // invalid -> 1 > 2 > 3
    }

    @Test
    void skillPlanChosenPointByPoint() {
        List<String> plan = List.of("2", "1", "3", "2", "R", "2", "2", "1", "R", "1", "1", "3", "R", "3", "3");
        assertTrue(ChampionCatalog.validLevels(plan));
        assertArrayEquals(new int[] {1, 2, 1, 1}, ChampionCatalog.ranks(List.of(1, 2, 3), plan, 5));
        assertArrayEquals(new int[] {4, 4, 4, 3}, ChampionCatalog.ranks(List.of(1, 2, 3), plan, 15));
        // A basic ability's rank k needs level 2k - 1, the ultimate levels 5/9/13: invalid plans fall back to the order.
        assertTrue(!ChampionCatalog.validLevels(List.of("2", "2", "3", "1", "R", "2", "2", "1", "R", "1", "1", "3", "R", "3", "3")));
        assertTrue(!ChampionCatalog.validLevels(List.of("R", "1", "3", "2", "2", "2", "2", "1", "R", "1", "1", "3", "R", "3", "3")));
        assertArrayEquals(new int[] {1, 0, 0, 0}, ChampionCatalog.ranks(List.of(1, 2, 3), List.of("R"), 1));
        assertEquals(ChampionCatalog.planFromOrder(List.of(2, 1, 3)).subList(0, 5), List.of("2", "1", "3", "2", "R"));
    }

    @Test
    void malphiteThunderclapIsPercentOfTotalArmor() {
        // In game: Malphite level 1, W rank 1 learned: Armor 51 -> 64.
        assertEquals(51 * 1.25, stats("MALPHITE", List.of(2, 1, 3), Map.of(), 1, Map.of(), 0).get(ARMOR), EPS);
        assertEquals(51.0, stats("MALPHITE", List.of(1, 2, 3), Map.of(), 1, Map.of(), 0).get(ARMOR), EPS); // W not learned
        assertEquals((51 + 40) * 1.25, stats("MALPHITE", List.of(2, 1, 3), Map.of(), 1, Map.of(), 0, 1L).get(ARMOR), EPS);
        assertEquals(123 * 1.40, stats("MALPHITE", List.of(1, 2, 3), Map.of(), 15, Map.of(), 0).get(ARMOR), EPS);
    }

    @Test
    void poppyAndRammusMatchTheGame() {
        // Poppy level 1 with W: 46 -> 52 Armor, 36 -> 41 MR (12% of total).
        Map<String, Double> poppy = stats("POPPY", List.of(2, 1, 3), Map.of(), 1, Map.of(), 0);
        assertEquals(46 * 1.12, poppy.get(ARMOR), EPS);
        assertEquals(36 * 1.12, poppy.get(MAGIC_RESIST), EPS);
        Map<String, Double> low = stats("POPPY", List.of(2, 1, 3), Map.of("Presença Inabalável", true), 1, Map.of(), 0);
        assertEquals(46 * 1.24, low.get(ARMOR), EPS);             // doubled under 40% health
        // Rammus level 1, W active: Armor 42 -> 94, MR 40 -> 67 ((42 + 30) x 1.3, (40 + 10) x 1.35).
        Map<String, Double> off = stats("RAMMUS", List.of(2, 1, 3), Map.of(), 1, Map.of(), 0);
        assertEquals(42.0, off.get(ARMOR), EPS);                  // conditional: off by default
        Map<String, Double> on = stats("RAMMUS", List.of(2, 1, 3), Map.of("Bola Curva Defensiva", true), 1, Map.of(), 0);
        assertEquals(93.6, on.get(ARMOR), EPS);
        assertEquals(67.5, on.get(MAGIC_RESIST), EPS);
    }

    @Test
    void kSanteAllOutLosesHealthAndBonusResistances() {
        Map<String, Double> normal = stats("KSANTE", List.of(1, 2, 3), Map.of(), 15, Map.of(), 0, 1L, 2L);
        Map<String, Double> allOut = stats("KSANTE", List.of(1, 2, 3), Map.of("Forma Irrestrita", true), 15, Map.of(), 0, 1L, 2L);
        assertEquals(109 + 40, normal.get(ARMOR), EPS);   // Rodada 21.a: 109 medido sem Inabalável (era 113)
        assertEquals(109 + 40 * 0.25, allOut.get(ARMOR), EPS);
        assertEquals((2704 + 150) * 0.7, allOut.get(MAX_HEALTH), EPS);
    }

    @Test
    void pykeConvertsBonusHealthToAttackDamage() {
        Map<String, Double> s = stats("PYKE", List.of(1, 2, 3), Map.of(), 1, Map.of(), 0, 2L);
        Map<String, Double> bare = stats("PYKE", List.of(1, 2, 3), Map.of(), 1, Map.of(), 0);
        assertEquals(bare.get(MAX_HEALTH), s.get(MAX_HEALTH), EPS);
        assertEquals(bare.get(ATTACK_DAMAGE) + 150 / 14.0, s.get(ATTACK_DAMAGE), 1e-3); // 1/14 written as 0.0714286
    }

    @Test
    void alternateFormsAndStacks() {
        // Gnar: the base is Mini-Gnar's (in game: 600 health at level 1, 1832 at 15); Mega-Gnar adds 100-900.
        assertEquals(600.0, stats("GNAR", List.of(1, 2, 3), Map.of(), 1, Map.of(), 0).get(MAX_HEALTH), EPS);
        assertEquals(1832 + 900.0, stats("GNAR", List.of(1, 2, 3), Map.of("Mega-Gnar", true), 15, Map.of(), 0).get(MAX_HEALTH), EPS);
        // Jayce: Cannon base (48 armor at level 1), the Hammer form is on by default (+5).
        assertEquals(53.0, stats("JAYCE", List.of(1, 2, 3), Map.of(), 1, Map.of(), 0).get(ARMOR), EPS);
        assertEquals(48.0, stats("JAYCE", List.of(1, 2, 3), Map.of("Martelo de Mercúrio", false), 1, Map.of(), 0).get(ARMOR), EPS);
        // Veigar: 3 stacks per minute -> +30 AP at 10:00.
        Map<String, List<double[]>> rate = Map.of("Poder Maligno Fenomenal", List.<double[]>of(new double[] {0, 3}));
        Map<String, Double> veigar = stats("VEIGAR", List.of(1, 2, 3), Map.of(), 1, rate, 10);
        assertEquals(30.0, veigar.get(ABILITY_POWER), EPS);
        // Ornn (Rodada 17): his only modeled effect is the Investida that destroys a pillar, a conditional -25% on its cooldown.
        assertEquals(List.of("Investida no pilar"), champions.effects("ORNN").stream().map(e -> e.name).collect(java.util.stream.Collectors.toList()));
        assertEquals(25.0, stats("ORNN", List.of(1, 2, 3), Map.of("Investida no pilar", true), 15, Map.of(), 0)
                .getOrDefault("% Ability 3 Cooldown Reduction", 0.0), EPS);
        assertEquals(0.0, stats("ORNN", List.of(1, 2, 3), Map.of(), 15, Map.of(), 0)
                .getOrDefault("% Ability 3 Cooldown Reduction", 0.0), EPS);
    }

    @Test
    void damageReductionsAreConditionalAndMultiply() {
        // Rodada 17, part 2: Alistar's ultimate, on, at level 15 (rank 3): 75% less damage; off, nothing.
        assertEquals(75.0, stats("ALISTAR", List.of(1, 2, 3), Map.of("Vontade Indestrutível", true), 15, Map.of(), 0)
                .getOrDefault(Stats.DAMAGE_REDUCTION, 0.0), EPS);
        assertEquals(0.0, stats("ALISTAR", List.of(1, 2, 3), Map.of(), 15, Map.of(), 0)
                .getOrDefault(Stats.DAMAGE_REDUCTION, 0.0), EPS);
        // Galio's Defender: a cut per damage type; all damage and the type's own cut what is left.
        Map<String, Double> galio = stats("GALIO", List.of(2, 1, 3), Map.of("Escudo de Durand (Defender)", true), 15, Map.of(), 0);
        assertEquals(40.0, galio.get(Stats.MAGIC_DR), EPS);
        assertEquals(20.0, galio.get(Stats.PHYSICAL_DR), EPS);
        Map<String, Double> m = Map.of(Stats.DAMAGE_REDUCTION, 30.0, Stats.MAGIC_DR, 50.0);
        assertEquals(0.65, Stats.damageCut(s -> m.getOrDefault(s, 0.0), "magico"), EPS);
        assertEquals(0.30, Stats.damageCut(s -> m.getOrDefault(s, 0.0), "fisico"), EPS);
        assertEquals(0.30, Stats.damageCut(s -> m.getOrDefault(s, 0.0), "verdadeiro"), EPS);
        assertEquals(51.0, Stats.combine(Stats.DAMAGE_REDUCTION, 30, 30), EPS);
    }

    @Test
    void cooldownReductionsMultiply() {
        // Rodada 17: % cooldown reductions cut what is left, like Tenacity; the cooldown applies haste, then the cuts.
        assertEquals(36.0, Stats.combine(Stats.BASIC_CDR, 20, 20), EPS);
        assertEquals(20.0, Stats.remove(Stats.BASIC_CDR, 36, 20), EPS);
        Map<String, Double> m = Map.of(Stats.ABILITY_HASTE, 25.0, "Basic Ability Haste", 25.0, Stats.BASIC_CDR, 20.0,
                Stats.abilityCdr("3"), 25.0, "Ultimate Haste", 0.0);
        // basics: 1 / 1.5 x 0.8 x 0.75 for the 3rd, x 0.8 for the 1st; ultimate: 1 / 1.25
        assertEquals(0.4, Stats.cooldownFactor(s -> m.getOrDefault(s, 0.0), "3"), EPS);
        assertEquals(0.8 / 1.5, Stats.cooldownFactor(s -> m.getOrDefault(s, 0.0), "1"), EPS);
        assertEquals(0.8, Stats.cooldownFactor(s -> m.getOrDefault(s, 0.0), "R"), EPS);
    }

    /**
     * Rek'Sai's burrowed form adds Escavar's movement speed by its rank (measured in the training mode on 08/12/2026,
     * 7.3g: 345 surfaced, 370 burrowed with Escavar at rank 1, 385 at 4); 7.3h raises the base to 350.
     */
    @Test
    void burrowedFormAddsEscavarMoveSpeed() {
        ChampionCatalog g = new ChampionCatalog(new ClassPathResource("seed/campeoes_7_3g.yml"),
                new ClassPathResource("seed/precos_status.yml"));
        assertEquals(345, g.moveSpeed("REKSAI", false, 4).orElseThrow(), EPS);
        assertEquals(345, g.moveSpeed("REKSAI", true, 0).orElseThrow(), EPS);
        assertEquals(370, g.moveSpeed("REKSAI", true, 1).orElseThrow(), EPS);
        assertEquals(385, g.moveSpeed("REKSAI", true, 4).orElseThrow(), EPS);
        assertEquals(350, champions.moveSpeed("REKSAI", false, 4).orElseThrow(), EPS);
        assertEquals(390, champions.moveSpeed("REKSAI", true, 4).orElseThrow(), EPS);
    }
}
