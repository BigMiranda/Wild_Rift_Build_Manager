package com.ornnplanner.nucleo;

/**
 * Rodada 36: numbers written into the fight's texts, the same in Java and in the browser. {@code String.format("%.2f")}
 * rounds ties one way on the JVM and another in TeaVM (1.625 gave "1.63" and "1.62"); here the value is scaled and
 * rounded half away from zero with plain double arithmetic, so both sides write the same digits.
 */
public final class Fmt {
    private Fmt() {
    }

    private static final double[] TEN = {1, 10, 100, 1000, 10000, 100000, 1000000};

    /** As {@code String.format(Locale.ROOT, "%.<decimals>f", v)}: '.' as the decimal point, no grouping. */
    public static String fixed(int decimals, double v) {
        return write(v, decimals, false);
    }

    /** As {@code String.format(Locale.ROOT, "%,.0f", v)}: no decimals, ',' between thousands. */
    public static String grouped(double v) {
        return write(v, 0, true);
    }

    /** As {@code String.format("%02d", n)} for n from 0. */
    public static String twoDigits(long n) {
        return n >= 0 && n < 10 ? "0" + n : String.valueOf(n);
    }

    private static String write(double v, int decimals, boolean group) {
        if (Double.isNaN(v)) {
            return "NaN";
        }
        boolean negative = v < 0 || (v == 0 && 1 / v < 0);
        if (Double.isInfinite(v)) {
            return negative ? "-Infinity" : "Infinity";
        }
        double scale = TEN[decimals];
        long r = (long) Math.floor(Math.abs(v) * scale + 0.5);
        long whole = r / (long) scale;
        long frac = r % (long) scale;
        StringBuilder sb = new StringBuilder();
        if (negative) {
            sb.append('-');
        }
        String w = String.valueOf(whole);
        if (group) {
            int first = w.length() % 3 == 0 ? 3 : w.length() % 3;
            sb.append(w, 0, first);
            for (int i = first; i < w.length(); i += 3) {
                sb.append(',').append(w, i, i + 3);
            }
        } else {
            sb.append(w);
        }
        if (decimals > 0) {
            String f = String.valueOf(frac);
            sb.append('.');
            for (int i = f.length(); i < decimals; i++) {
                sb.append('0');
            }
            sb.append(f);
        }
        return sb.toString();
    }
}
