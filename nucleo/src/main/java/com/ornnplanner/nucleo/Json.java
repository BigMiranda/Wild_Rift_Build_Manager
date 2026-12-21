package com.ornnplanner.nucleo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 36: the fight core's own JSON, with no library (it also runs in the browser). A value is a tree of
 * {@code Map<String, Object>} (in order), {@code List<Object>}, {@code String}, {@code Boolean}, {@code null} and numbers
 * kept as the seeds give them: a number written with a point or an exponent is a {@code Double}, any other an
 * {@code Integer} (a {@code Long} past it), so a tree read from YAML comes back with the same types. {@code NaN} and the
 * infinities are written and read as words (not JSON proper: {@link #write(Object, boolean)} with strict writes them as
 * null, for a reader that is not this one).
 */
public final class Json {
    private Json() {
    }

    /** How a decimal number is read: the JVM's by default; the browser build gives the engine's own (exact) one. */
    public interface Decimals {
        double parse(String text);
    }

    private static Decimals decimals = Double::parseDouble;

    public static void useDecimals(Decimals d) {
        decimals = d;
    }

    public static Object parse(String text) {
        Parser p = new Parser(text);
        p.space();
        Object v = p.value();
        p.space();
        if (p.i != text.length()) {
            throw p.error("text after the value");
        }
        return v;
    }

    public static String write(Object value) {
        return write(value, false);
    }

    public static String write(Object value, boolean strict) {
        StringBuilder sb = new StringBuilder();
        write(sb, value, strict);
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder sb, Object v, boolean strict) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String) {
            quote(sb, (String) v);
        } else if (v instanceof Boolean) {
            sb.append(((Boolean) v).booleanValue() ? "true" : "false");
        } else if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                sb.append(strict ? "null" : Double.isNaN(d) ? "NaN" : d > 0 ? "Infinity" : "-Infinity");
            } else {
                sb.append(Double.toString(d));
            }
        } else if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
            sb.append(((Number) v).longValue());
        } else if (v instanceof Map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<Object, Object> e : ((Map<Object, Object>) v).entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                quote(sb, String.valueOf(e.getKey()));
                sb.append(':');
                write(sb, e.getValue(), strict);
            }
            sb.append('}');
        } else if (v instanceof List) {
            sb.append('[');
            boolean first = true;
            for (Object x : (List<Object>) v) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                write(sb, x, strict);
            }
            sb.append(']');
        } else {
            throw new IllegalArgumentException("not a JSON value: " + v.getClass().getName());
        }
    }

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append("\\u00").append(HEX[c >> 4]).append(HEX[c & 15]);
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }

    private static final class Parser {
        final String s;
        int i;

        Parser(String s) {
            this.s = s;
        }

        IllegalArgumentException error(String what) {
            return new IllegalArgumentException("JSON: " + what + " at " + i);
        }

        void space() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c != ' ' && c != '\n' && c != '\r' && c != '\t') {
                    return;
                }
                i++;
            }
        }

        Object value() {
            if (i >= s.length()) {
                throw error("end of text");
            }
            char c = s.charAt(i);
            switch (c) {
                case '{':
                    return object();
                case '[':
                    return array();
                case '"':
                    return string();
                case 't':
                    word("true");
                    return Boolean.TRUE;
                case 'f':
                    word("false");
                    return Boolean.FALSE;
                case 'n':
                    word("null");
                    return null;
                case 'N':
                    word("NaN");
                    return Double.NaN;
                case 'I':
                    word("Infinity");
                    return Double.POSITIVE_INFINITY;
                default:
                    return number();
            }
        }

        void word(String w) {
            if (!s.startsWith(w, i)) {
                throw error("expected " + w);
            }
            i += w.length();
        }

        Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            space();
            if (s.charAt(i) == '}') {
                i++;
                return m;
            }
            while (true) {
                space();
                String k = string();
                space();
                if (s.charAt(i) != ':') {
                    throw error("expected :");
                }
                i++;
                space();
                m.put(k, value());
                space();
                char c = s.charAt(i++);
                if (c == '}') {
                    return m;
                }
                if (c != ',') {
                    throw error("expected , or }");
                }
            }
        }

        List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++;
            space();
            if (s.charAt(i) == ']') {
                i++;
                return l;
            }
            while (true) {
                space();
                l.add(value());
                space();
                char c = s.charAt(i++);
                if (c == ']') {
                    return l;
                }
                if (c != ',') {
                    throw error("expected , or ]");
                }
            }
        }

        String string() {
            if (s.charAt(i) != '"') {
                throw error("expected a text");
            }
            i++;
            StringBuilder sb = null;
            int from = i;
            while (true) {
                char c = s.charAt(i);
                if (c == '"') {
                    String out = sb == null ? s.substring(from, i) : sb.append(s, from, i).toString();
                    i++;
                    return out;
                }
                if (c == '\\') {
                    if (sb == null) {
                        sb = new StringBuilder();
                    }
                    sb.append(s, from, i);
                    char e = s.charAt(i + 1);
                    i += 2;
                    switch (e) {
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'u':
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                            break;
                        default:
                            sb.append(e);
                    }
                    from = i;
                } else {
                    i++;
                }
            }
        }

        Object number() {
            int from = i;
            boolean decimal = false;
            if (s.charAt(i) == '-') {
                i++;
                if (s.startsWith("Infinity", i)) {
                    i += 8;
                    return Double.NEGATIVE_INFINITY;
                }
            }
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9' || c == '+' || c == '-') {
                    i++;
                } else if (c == '.' || c == 'e' || c == 'E') {
                    decimal = true;
                    i++;
                } else {
                    break;
                }
            }
            if (i == from) {
                throw error("unexpected character");
            }
            String t = s.substring(from, i);
            if (decimal) {
                return decimals.parse(t);
            }
            long v = Long.parseLong(t);
            return v >= Integer.MIN_VALUE && v <= Integer.MAX_VALUE ? (Object) (int) v : (Object) v;
        }
    }
}
