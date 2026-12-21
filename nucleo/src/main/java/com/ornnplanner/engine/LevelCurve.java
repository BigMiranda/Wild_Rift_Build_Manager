package com.ornnplanner.engine;

import java.util.List;
import java.util.Map;

/**
 * A value that grows with the champion's level, as the seeds write it: {@code key} (level 1), {@code key_nv15} (level 15)
 * and, when it grows in steps, {@code key_degraus} (the levels it goes up at, the first is 1). Without steps it is linear;
 * with steps it goes up by equal parts, unless {@code key_nv15} is a list: one value per step. Mirrored by the
 * frontend's {@code abilityMath.js}.
 */
public final class LevelCurve {

    public static final int MAX_LEVEL = 15;

    private LevelCurve() {
    }

    /** The value at a level of a seed line with a level-1 value already read (the rank's, when it is a list). */
    public static double of(Map<String, Object> line, String key, double first, int level) {
        Object top = line.get(key + "_nv15");
        return top == null ? first : at(first, top, line.get(key + "_degraus"), level);
    }

    /** {@code top}: the level-15 value, or the value of each step; {@code steps}: the levels it goes up at, or null. */
    public static double at(double first, Object top, Object steps, int level) {
        int lv = Math.max(1, Math.min(MAX_LEVEL, level));
        if (!(steps instanceof List) || ((List<?>) steps).size() < 2) {
            return top instanceof List ? num(((List<?>) top).get(0)) : first + (num(top) - first) * (lv - 1) / (MAX_LEVEL - 1.0);
        }
        List<?> levels = (List<?>) steps;
        int step = 0;
        for (int i = 0; i < levels.size(); i++) {
            if (lv >= num(levels.get(i))) {
                step = i;
            }
        }
        if (top instanceof List) {
            List<?> values = (List<?>) top;
            return num(values.get(Math.min(step, values.size() - 1)));
        }
        return first + (num(top) - first) * step / (levels.size() - 1.0);
    }

    static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : Double.parseDouble(String.valueOf(o));
    }
}
