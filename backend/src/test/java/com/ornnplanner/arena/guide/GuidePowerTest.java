package com.ornnplanner.arena.guide;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 39, part 5: the conditions of the power timing (shapes, marks, peak, who gains with time). */
class GuidePowerTest {

    private static Guide.Enemy champion(String name, Double late, String... keys) {
        Guide.Enemy e = new Guide.Enemy();
        e.champion = name;
        e.late = late;
        e.power = new ArrayList<>(List.of(keys));
        return e;
    }

    private static Guide.Condition cond(String type, String value, Integer count) {
        Guide.Condition c = new Guide.Condition();
        c.type = type;
        c.value = value;
        c.count = count;
        return c;
    }

    private static boolean yes(Guide.Condition c, Guide.Context ctx) {
        return Guide.holds(c, ctx);
    }

    @Test
    void eachSideIsReadByItsOwnChampions() {
        Guide.Context ctx = new Guide.Context();
        Guide.Enemy early = champion("A", -1.0, "cedo", "vantagem", "pico_1");
        ctx.laneOpponent = early;
        ctx.enemies = new ArrayList<>(List.of(early, champion("B", 1.0, "fim", "acumulos", "pico_4")));
        ctx.allies = new ArrayList<>(List.of(champion("C", 1.0, "fim")));
        assertTrue(yes(cond("adversario_poder", "cedo", null), ctx));
        assertTrue(yes(cond("adversario_poder", "fim,vantagem", null), ctx), "one of the marked is enough");
        assertFalse(yes(cond("adversario_poder", "fim", null), ctx));
        assertTrue(yes(cond("inimigos_poder", "cedo,fim", 2), ctx));
        assertFalse(yes(cond("inimigos_poder", "fim", 2), ctx));
        assertTrue(yes(cond("aliados_poder", "fim", 1), ctx));
        assertFalse(yes(cond("meu_poder", "fim", null), ctx), "my champion was not told");
        assertFalse(Guide.known(ctx).contains("meu_poder"));
        ctx.me = champion("D", 0.0, "meio", "pico_2");
        assertTrue(yes(cond("meu_poder", "pico_2", null), ctx));
        assertTrue(Guide.known(ctx).contains("meu_poder"));
    }

    @Test
    void whoGainsWithTimeNeedsThreeMeasuredPerSide() {
        Guide.Context ctx = new Guide.Context();
        ctx.me = champion("Eu", 0.9, "fim");
        ctx.allies = new ArrayList<>(List.of(champion("A", 0.6), champion("B", null)));
        ctx.enemies = new ArrayList<>(List.of(champion("X", -0.5), champion("Y", 0.0), champion("Z", 0.2)));
        assertNull(Guide.whoScales(ctx), "two measured on my side");
        assertFalse(Guide.known(ctx).contains("se_demorar"));
        ctx.allies.add(champion("C", 0.3));
        assertEquals("nos", Guide.whoScales(ctx));
        assertTrue(yes(cond("se_demorar", "nos", null), ctx));
        ctx.enemies.forEach(e -> e.late = 2.0);
        assertEquals("eles", Guide.whoScales(ctx));
        ctx.enemies.forEach(e -> e.late = 0.6);
        assertEquals("parelho", Guide.whoScales(ctx));
    }

    @Test
    void myPeakAsksForTheLevelAndTheItems() {
        Guide.Condition c = cond("meu_pico", null, 4);
        c.number = 13.0;
        Guide.Context ctx = new Guide.Context();
        assertFalse(yes(c, ctx));
        ctx.level = 13;
        ctx.done = 3;
        assertFalse(yes(c, ctx), "the fourth item is missing");
        ctx.done = 4;
        assertTrue(yes(c, ctx));
        ctx.level = 12;
        assertFalse(yes(c, ctx));
    }
}
