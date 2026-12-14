package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The match's purchase order: the slots' order, the boots (always in the last slot) where the estimate buys them. */
class MatchOrderTest {

    private static final Set<Long> BOOTS = Set.of(9L);

    @Test
    void theSlotsKeepTheirOrderAndTheBootsGoWhereTheEstimateBuysThem() {
        // read: 3, 1, 2, boots; the progression would buy 1, boots, 2, 3
        List<Long> out = RealCalibrationService.slotOrder(List.of(3L, 1L, 2L, 9L), List.of(1L, 9L, 2L, 3L), BOOTS::contains);
        assertEquals(List.of(3L, 9L, 1L, 2L), out, "one item before the boots in the estimate: the boots second");
    }

    @Test
    void bootsTheEstimateBuysLastStayLastAndNoBootsChangesNothing() {
        assertEquals(List.of(2L, 1L, 9L), RealCalibrationService.slotOrder(List.of(2L, 1L, 9L), List.of(1L, 2L, 9L), BOOTS::contains));
        assertEquals(List.of(9L, 2L, 1L), RealCalibrationService.slotOrder(List.of(2L, 1L, 9L), List.of(9L, 1L, 2L), BOOTS::contains));
        assertEquals(List.of(5L, 4L), RealCalibrationService.slotOrder(List.of(5L, 4L), List.of(4L, 5L), BOOTS::contains));
    }
}
