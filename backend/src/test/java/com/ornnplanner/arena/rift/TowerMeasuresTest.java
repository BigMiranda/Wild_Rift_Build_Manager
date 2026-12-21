package com.ornnplanner.arena.rift;

import com.ornnplanner.arena.fight.DamageRules;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rodada 21.a, part 4: the towers and the Nexus against the user's measures (24/11/2026), damage after armor, ±2%.
 * The tower's damage grows with its plates fallen (not with the time); its armor penetration (50%, RPN 7.1) is on.
 */
class TowerMeasuresTest {

    private static final RiftRules RULES = new RiftRules(com.ornnplanner.seed.SeedYaml.load(new ClassPathResource("seed/objetivos_7_3d.yml")));

    private static double after(double raw, double armor) {
        return raw * DamageRules.mitigation(armor, 0, RULES.num(0, "torres", "penetracao_armadura"), 0);
    }

    @SuppressWarnings("unchecked")
    private static double ramp(int shot) {
        List<Number> r = (List<Number>) RULES.map("torres", "ataques_seguidos").get("valores");
        return r.get(Math.min(shot, r.size() - 1)).doubleValue();
    }

    private static void close(double want, double got, String what) {
        assertEquals(want, got, Math.max(2, 0.02 * want), what);
    }

    @Test
    void towerShotsMatchTheSettAndOrnnSequences() {
        Map<String, Object> t1 = RULES.map("torres", "tipos", "externa");
        Map<String, Object> t2 = RULES.map("torres", "tipos", "interna");
        Map<String, Object> t3 = RULES.map("torres", "tipos", "base");
        double[] sett1 = {212, 318, 445, 572};
        double[] sett23 = {262, 393, 550, 707};
        double[] ornn = {141, 211, 296, 380};
        for (int k = 0; k < 4; k++) {
            // Sett, Armor 112, 44 min: the towers had lost their plates (the limit)
            close(sett1[k], after(RULES.towerDamage(t1, 2640, 0) * ramp(k), 112), "T1 Sett " + k);
            close(sett23[k], after(RULES.towerDamage(t2, 2640, 0) * ramp(k), 112), "T2 Sett " + k);
            close(sett23[k], after(RULES.towerDamage(t3, 2640, 0) * ramp(k), 112), "T3 Sett " + k);
            // Ornn level 14, Armor 113, 1 min: every tower whole
            for (Map<String, Object> t : List.of(t1, t2, t3)) {
                close(ornn[k], after(RULES.towerDamage(t, 60, 1) * ramp(k), 113), "Ornn " + k);
            }
        }
        // the time does not count, only the plates
        assertEquals(RULES.towerDamage(t1, 60, 1), RULES.towerDamage(t1, 2400, 1), 1e-9);
        assertEquals(1, RULES.platesFallen(t1, 0.85));
        assertEquals(5, RULES.platesFallen(t1, 0));
    }

    @Test
    void nexusRampsAndGrowsWithTheTime() {
        Map<String, Object> n = RULES.map("torres", "nexo");
        Map<String, Object> r = RULES.map("torres", "nexo", "rampa");
        double step = RiftRules.value(r.get("passo"), 0);
        double[] sett = {308, 432, 555, 678, 801, 924};
        double[] ornn = {215, 301, 387, 473, 559, 645};
        for (int k = 0; k < 6; k++) {
            close(sett[k], after(RULES.towerDamage(n, 2640) * (1 + step * k), 112), "Sett " + k);
            close(ornn[k], after(RULES.towerDamage(n, 210) * (1 + step * k), 61), "Ornn " + k);   // Ornn's Armor at 3:30: EST
        }
        assertEquals(3.0, 1 + step * (RiftRules.value(r.get("tiros"), 0) - 1), 1e-9);
        assertEquals(1.25, RiftRules.value(n.get("velocidade_max"), 0), 1e-9);
        assertEquals(1.0, RULES.num(0, "torres", "velocidade_ataque"), 1e-9);
    }

    @Test
    @SuppressWarnings("unchecked")
    void dragonPanelAndSharedBuffs() {
        // Rodada 21.a, part 5 (print 05): spawns at 6:00, comes back in 4:15, elemental drakes stop at 18:30, the
        // Infernal's Dragon Slayer gives 4% AD and AP; the jungle buffs are shared with one ally in the area (print 11)
        assertEquals(360, RULES.num(0, "objetivos", "dragao", "aparece"), 1e-9);
        assertEquals(255, RULES.num(0, "objetivos", "dragao", "renasce"), 1e-9);
        assertEquals(1110, RULES.num(0, "objetivos", "dragao", "some"), 1e-9);
        List<Map<String, Object>> infernal = (List<Map<String, Object>>) RULES.map("objetivos", "dragao", "elementos", "infernal").get("status");
        assertEquals(0.04, RiftRules.value(infernal.get(0).get("ratio"), 0), 1e-9);
        assertEquals(1, RiftRules.value(RULES.map("selva", "buffs", "compartilha").get("aliados"), 0), 1e-9);
    }

    @Test
    void fountainAndPlatesRules() {
        Map<String, Object> laser = RULES.map("fonte_base", "laser");
        assertEquals(500, RiftRules.value(laser.get("dano"), 0), 1e-9);
        assertEquals(0.1, RiftRules.value(laser.get("a_cada"), 0), 1e-9);
        assertEquals(0.25, RiftRules.value(laser.get("apos"), 0), 1e-9);
        assertEquals(Boolean.FALSE, laser.get("ativa_dano_sofrido"));
        assertEquals(Boolean.FALSE, RULES.map("torres", "placas").get("caem_com_a_primeira_torre"));
    }
}
