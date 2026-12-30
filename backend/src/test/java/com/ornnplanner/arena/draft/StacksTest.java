package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Coração de Aço's number with its thousand out of sight. */
class StacksTest {

    /** A recorded match of the user's: the second and the number on the screen. */
    private static final int[][] MATCH = {{317, 32}, {334, 65}, {419, 99}, {487, 134}, {504, 170}, {538, 206}, {555, 242}, {589, 278}, {606, 353}, {623, 391},
            {640, 429}, {708, 467}, {725, 506}, {776, 547}, {793, 588}, {844, 630}, {861, 674}};

    @Test
    void aWholeMatchIsReadAsItWas() {
        Stacks.Reading k = null;
        int before = 0;
        for (int[] x : MATCH) {
            k = Stacks.live("" + x[1], x[0], k, before);
            before = x[0];
            assertEquals(x[1], k.value);
            assertTrue(k.sure);
        }
    }

    @Test
    void theThousandGoesOnWhenTheNumberStartsAgain() {
        Stacks.Reading k = Stacks.live("980", 1500, new Stacks.Reading(940, true), 1480);
        k = Stacks.live("019", 1520, k, 1500);
        assertEquals(1019, k.value);
        assertTrue(k.sure);
        assertEquals(1764, Stacks.live("764", 2000, new Stacks.Reading(1700, true), 1970).value);
        assertEquals(1033, Stacks.live("1033", 1600, k, 1520).value, "inteiro na tela");
    }

    @Test
    void seenLateItIsAtLeastThat() {
        assertFalse(Stacks.live("109", 1500, null, 0).sure, "109 ou 1.109");
        assertTrue(Stacks.live("32", 1500, null, 0).sure, "1.032 seria 032");
        assertTrue(Stacks.live("152", 330, null, 0).sure, "cedo demais para mil");
        Stacks.Reading cut = Stacks.live("010", 1500, null, 0);
        assertEquals(1010, cut.value);
        assertTrue(Stacks.live("1033", 1560, new Stacks.Reading(109, false), 1500) != null, "o número inteiro tira a dúvida");
    }

    @Test
    void aMisreadNumberIsNoThousand() {
        assertNull(Stacks.live("509", 800, new Stacks.Reading(539, true), 790), "não desce, e não ganhou 970 em 10 s");
        assertNull(Stacks.live("4", 870, new Stacks.Reading(630, true), 844));
        assertNull(Stacks.live("939", 800, new Stacks.Reading(539, true), 790));
    }

    @Test
    void theDamageSaysTheThousand() {
        assertEquals(1109, Stacks.byDamage(109, 3500.0), "muito dano e poucos acúmulos");
        assertEquals(109, Stacks.byDamage(109, 340.0));
        assertEquals(764, Stacks.byDamage(764, 2400.0));
        assertEquals(1764, Stacks.byDamage(764, 5500.0));
        assertEquals(109, Stacks.byDamage(109, null));
        assertEquals(1033, Stacks.byDamage(1033, 3300.0));
    }
}
