package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.RuneCatalog;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Rodada 24, part 3: the calibration's pure math (shares, Spearman, the bias by class, the rune page from the names). */
class RealCalibrationModelTest {

    @Test
    void sharesOfTheTeamAndSpearmanWithTies() {
        assertArrayEquals(new double[]{0.25, 0.75, 0}, RealCalibrationModel.shares(new double[]{1, 3, -2}), 1e-12);
        assertArrayEquals(new double[]{0, 0}, RealCalibrationModel.shares(new double[]{0, 0}), 1e-12);
        assertEquals(1.0, RealCalibrationModel.spearman(new double[]{1, 2, 3, 4}, new double[]{10, 20, 30, 400}), 1e-12);
        assertEquals(-1.0, RealCalibrationModel.spearman(new double[]{1, 2, 3}, new double[]{3, 2, 1}), 1e-12);
        assertArrayEquals(new double[]{1, 2.5, 2.5, 4}, RealCalibrationModel.ranks(new double[]{1, 5, 5, 9}), 1e-12);
        assertNull(RealCalibrationModel.spearman(new double[]{1, 2}, new double[]{1, 2}));
        assertNull(RealCalibrationModel.spearman(new double[]{1, 1, 1}, new double[]{1, 2, 3}));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theAgreementPerMeasureAndTheBiasOfAClass() {
        List<RealCalibrationModel.Pair> ps = new ArrayList<>();
        // tanks: the simulation gives them 10 points more of the damage than the game did
        for (int i = 0; i < 3; i++) {
            ps.add(new RealCalibrationModel.Pair("dano", "Tanque", 0.20 + 0.01 * i, 0.10 + 0.01 * i));
            ps.add(new RealCalibrationModel.Pair("dano", "Atirador", 0.30 + 0.01 * i, 0.30 + 0.01 * i));
        }
        Map<String, Object> a = RealCalibrationModel.agreement(ps);
        Map<String, Object> dano = (Map<String, Object>) a.get("dano");
        assertEquals(6, dano.get("pares"));
        assertEquals(5.0, dano.get("erro_medio"));
        assertEquals(5.0, dano.get("vies"));
        Map<String, Object> byClass = (Map<String, Object>) dano.get("vies_por_classe");
        assertEquals(10.0, ((Map<String, Object>) byClass.get("Tanque")).get("vies"));
        assertEquals(0.0, ((Map<String, Object>) byClass.get("Atirador")).get("vies"));
        assertEquals(0, ((Map<String, Object>) a.get("cura")).get("pares"));
    }

    @Test
    void theRunePageFromTheNamesRead() {
        List<RuneCatalog.Rune> keystones = List.of(rune("Aperto dos Mortos-Vivos", null, 0));
        List<RuneCatalog.Rune> runes = List.of(rune("Demolir", "Determinação", 1), rune("Ventos Revigorantes", "Determinação", 2),
                rune("Crescimento Excessivo", "Determinação", 3), rune("Brutal", "Precisão", 1));
        BuildData.RunePage p = RealCalibrationModel.runePage(
                Arrays.asList("Aperto dos Mortos-Vivos", "Crescimento Excessivo", "Demolir", "Brutal", "Ventos Revigorantes"), keystones, runes);
        assertEquals("Aperto dos Mortos-Vivos", p.keystone);
        assertEquals("Determinação", p.primary);
        assertEquals(List.of("Demolir", "Ventos Revigorantes", "Crescimento Excessivo"), p.primaryRunes);
        assertEquals("Precisão", p.secondary);
        assertEquals("Brutal", p.secondaryRune);
        // an unsure rune (null) and an unknown name are left out
        BuildData.RunePage q = RealCalibrationModel.runePage(Arrays.asList(null, "Demolir", "Xyz", null, "Brutal"), keystones, runes);
        assertNull(q.keystone);
        assertEquals(Arrays.asList("Demolir", null, null), q.primaryRunes);
    }

    private static RuneCatalog.Rune rune(String name, String tree, int row) {
        RuneCatalog.Rune r = new RuneCatalog.Rune();
        r.name = name;
        r.tree = tree;
        r.row = row;
        return r;
    }
}
