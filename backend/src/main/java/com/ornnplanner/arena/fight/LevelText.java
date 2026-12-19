package com.ornnplanner.arena.fight;

import com.ornnplanner.engine.LevelCurve;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An ability's game text at a champion level. The game writes the level-1 number beside "({nível})"; the seed's
 * {@code por_nivel} says where each one goes: {@code trecho} (the text from the number on, as the game writes it),
 * {@code nv15}, {@code degraus} and, when the number is a sum ("13 + 2"), {@code nv1}. A number at the level comes out with
 * a {@code ~} before it, so that the reader does not take it for a value of the rank table. "N x {nível}" needs no entry.
 * Mirrored by the frontend's {@code abilityMath.js} (fixture {@code frontend/test/texto-por-nivel.json}).
 */
public final class LevelText {

    /** Before a number already at the level. */
    public static final char MARK = '~';

    private static final String NUM = "\\d+(?:\\.\\d{3})*(?:,\\d+)?";
    /** The number a {@code trecho} starts with: "3%", "16%–30%", "(4–70)", "1 a 18". */
    private static final Pattern HEAD = Pattern.compile("^\\(?(" + NUM + ")(%?)(?:\\s*(?:–|-| a )\\s*" + NUM + "%?\\)?)?");
    private static final Pattern SUM = Pattern.compile("^(" + NUM + ")(%?) \\+ " + NUM);
    static final Pattern MARKER = Pattern.compile("\\s*(?:\\(\\{nível\\}\\)|\\[\\{nível\\}\\]|\\{nível\\})");
    private static final Pattern TIMES = Pattern.compile("(" + NUM + ") × \\{nível\\}");

    private LevelText() {
    }

    /** Where a {@code trecho} is in the text: not in the middle of another number. */
    public static List<Integer> find(String text, String piece) {
        List<Integer> out = new ArrayList<>();
        for (int i = text.indexOf(piece); i >= 0; i = text.indexOf(piece, i + 1)) {
            char before = i == 0 ? ' ' : text.charAt(i - 1);
            if (!Character.isDigit(piece.charAt(0)) || !Character.isDigit(before) && ",.–-".indexOf(before) < 0) {
                out.add(i);
            }
        }
        return out;
    }

    /** The text with every known number at the level; those without a known range stay as the game shows them. */
    public static String at(String text, List<Map<String, Object>> entries, int level) {
        TreeMap<Integer, Object[]> cuts = new TreeMap<>();   // start -> {end, replacement}
        if (entries != null) {
            for (Map<String, Object> e : entries) {
                if (e.get("nv15") == null) {
                    continue;
                }
                String piece = String.valueOf(e.get("trecho"));
                Matcher m = (e.get("nv1") != null ? SUM : HEAD).matcher(piece);
                if (!m.find()) {
                    continue;
                }
                double first = e.get("nv1") != null ? ((Number) e.get("nv1")).doubleValue() : AbilityParser.parseNum(m.group(1));
                String value = MARK + number(LevelCurve.at(first, e.get("nv15"), e.get("degraus"), level)) + m.group(2);
                for (int i : find(text, piece)) {
                    cuts.put(i, new Object[] {i + m.end(), value});
                    Matcher k = MARKER.matcher(text).region(i + m.end(), text.length());
                    while (k.find() && (k.start() < i + piece.length() || k.start() == i + m.end())) {
                        cuts.put(k.start(), new Object[] {k.end(), ""});   // its own marker: the number is at the level
                    }
                }
            }
        }
        Matcher t = TIMES.matcher(text);
        while (t.find()) {
            cuts.putIfAbsent(t.start(), new Object[] {t.end(), MARK + number(AbilityParser.parseNum(t.group(1)) * level)});
        }
        StringBuilder b = new StringBuilder();
        int last = 0;
        for (Map.Entry<Integer, Object[]> c : cuts.entrySet()) {
            if (c.getKey() < last) {
                continue;
            }
            b.append(text, last, c.getKey()).append(c.getValue()[1]);
            last = (Integer) c.getValue()[0];
        }
        return b.append(text.substring(last)).toString();
    }

    /** "43" / "0,3543": up to four decimals, as the game's text writes a number. */
    static String number(double v) {
        return java.math.BigDecimal.valueOf(v).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                .replace('.', ',');
    }
}
