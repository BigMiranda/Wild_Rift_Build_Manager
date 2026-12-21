package com.ornnplanner.nucleo;

import com.ornnplanner.arena.ArenaModel;

import java.util.List;
import java.util.Map;

/**
 * Rodada 36: a fight's result as two numbers that any change shows in, the same in Java and in the browser: a 64-bit
 * FNV-1a over the result's tree ({@link FightCodec#encArenaModelResult}) walked in order, with each decimal number
 * by its exact bits (no text formatting, which differs between the JVM and a browser). {@link #numbers} reads a text
 * only as "a text is here" (what the fight did, by its numbers); {@link #all} reads the texts too (the events' words,
 * where a number written in a sentence is formatted by the platform).
 */
public final class Impressao {
    private Impressao() {
    }

    private static final long OFFSET = 0xcbf29ce484222325L;
    private static final long PRIME = 0x100000001b3L;

    public static String numbers(ArenaModel.Result r) {
        return hex(walk(OFFSET, FightCodec.encArenaModelResult(r), false));
    }

    public static String all(ArenaModel.Result r) {
        return hex(walk(OFFSET, FightCodec.encArenaModelResult(r), true));
    }

    /** Of any tree (maps in order, lists, texts, numbers). */
    public static String of(Object tree, boolean texts) {
        return hex(walk(OFFSET, tree, texts));
    }

    private static long mix(long h, long v) {
        for (int i = 0; i < 8; i++) {
            h ^= (v >>> (8 * i)) & 0xff;
            h *= PRIME;
        }
        return h;
    }

    private static long text(long h, String s) {
        h = mix(h, s.length());
        for (int i = 0; i < s.length(); i++) {
            h = mix(h, s.charAt(i));
        }
        return h;
    }

    @SuppressWarnings("unchecked")
    private static long walk(long h, Object v, boolean texts) {
        if (v == null) {
            return mix(h, 1);
        }
        if (v instanceof Map) {
            h = mix(h, 2);
            for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
                h = text(h, e.getKey());
                h = walk(h, e.getValue(), texts);
            }
            return mix(h, 3);
        }
        if (v instanceof List) {
            h = mix(h, 4);
            for (Object x : (List<Object>) v) {
                h = walk(h, x, texts);
            }
            return mix(h, 5);
        }
        if (v instanceof String) {
            return texts ? text(mix(h, 6), (String) v) : mix(h, 6);
        }
        if (v instanceof Boolean) {
            return mix(h, (Boolean) v ? 7 : 8);
        }
        if (v instanceof Double || v instanceof Float) {
            return mix(mix(h, 9), Double.doubleToLongBits(((Number) v).doubleValue()));
        }
        if (v instanceof Number) {
            return mix(mix(h, 10), ((Number) v).longValue());
        }
        throw new IllegalArgumentException("not a tree value: " + v.getClass().getName());
    }

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static String hex(long h) {
        char[] c = new char[16];
        for (int i = 15; i >= 0; i--) {
            c[i] = HEX[(int) (h & 15)];
            h >>>= 4;
        }
        return new String(c);
    }
}
