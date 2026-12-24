package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Rodada 24, part 1: a match's patch by its date (seed calendario_patches.yml). */
class PatchCalendarTest {

    @Test
    void theLastPatchStartedOnOrBeforeTheDay() {
        PatchCalendar c = PatchCalendar.load();
        assertEquals("7.3g", c.patchAt("2026-12-03T23:39"));
        assertEquals("7.3g", c.patchAt("2026-12-09T23:59"));   // the 7.3h note's day stays in 7.3g
        assertEquals("7.3h", c.patchAt("2026-12-10T00:01"));
        assertEquals("7.3h", c.patchAt("2026-12-23T23:59"));   // so does the 7.3i note's
        assertEquals("7.3i", c.patchAt("2026-12-24T00:01"));
        assertEquals("7.3g", c.patchAt("2026-11-22T00:10"));   // the user's first 7.3g matches (before the note's date)
        assertEquals("7.3f", c.patchAt("2026-11-21T23:59"));
        assertEquals("7.3", c.patchAt("2026-09-21T10:00"));
        assertNull(c.patchAt("2026-09-20T10:00"));
        assertNull(c.patchAt(null));
    }
}
