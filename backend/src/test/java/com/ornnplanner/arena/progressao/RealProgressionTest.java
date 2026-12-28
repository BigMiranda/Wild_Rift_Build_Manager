package com.ornnplanner.arena.progressao;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The live match's chain: the boots read in the last slot of the end screen go where players buy them. */
class RealProgressionTest {

    private static List<Long> placed(Long... ids) {
        Map<Long, ProgressionModel.Item> items = new HashMap<>();
        for (long id = 1; id <= 9; id++) {
            ProgressionModel.Item i = new ProgressionModel.Item();
            i.id = id;
            i.boots = id == 9;
            items.put(id, i);
        }
        List<Long> seq = new ArrayList<>(List.of(ids));
        RealProgression.bootsInPlace(seq, items);
        return seq;
    }

    @Test
    void theBootsOfTheLastSlotGoAfterTheSecondItem() {
        assertEquals(List.of(1L, 2L, 9L, 3L, 4L, 5L), placed(1L, 2L, 3L, 4L, 5L, 9L));
        assertEquals(List.of(1L, 9L, 2L, 3L), placed(1L, 9L, 2L, 3L), "an order the user wrote stays");
        assertEquals(List.of(1L, 2L, 3L, 4L), placed(1L, 2L, 3L, 4L));
        assertEquals(List.of(1L, 9L), placed(1L, 9L));
    }
}
