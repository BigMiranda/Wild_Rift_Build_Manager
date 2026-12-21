package com.ornnplanner.nucleo;

/**
 * Rodada 36: the core's own math, the same to the last bit in Java and in the browser. {@code Math.sin}, {@code cos},
 * {@code atan2}, {@code tanh} and {@code pow} may differ in the last bit between the JVM (its intrinsics) and a
 * JavaScript engine, and TeaVM writes {@code hypot}, {@code tanh} and {@code toRadians} with other formulas; one bit off
 * in a fight's first second makes another fight by its end. Everything here is made of the operations IEEE 754 gives
 * exactly everywhere ({@code + - * /}, {@code sqrt}, {@code floor}, the float rounding), after the algorithms of
 * fdlibm (Sun Microsystems, 1993: "Permission to use, copy, modify, and distribute this software is freely granted,
 * provided that this notice is preserved."), within an ulp or two of {@link StrictMath} ({@code DetMathTest}).
 */
public final class DetMath {
    private DetMath() {
    }

    public static final double PI = 3.14159265358979311600e+00;
    private static final double PI_LO = 1.22464679914735317720e-16;
    private static final double PI_O_2 = 1.57079632679489655800e+00;
    private static final double PI_O_4 = 7.85398163397448278999e-01;

    // ---------------------------------------------------------------- sin, cos

    private static final double S1 = -1.66666666666666324348e-01;
    private static final double S2 = 8.33333333332248946124e-03;
    private static final double S3 = -1.98412698298579493134e-04;
    private static final double S4 = 2.75573137070700676789e-06;
    private static final double S5 = -2.50507602534068634195e-08;
    private static final double S6 = 1.58969099521155010221e-10;
    private static final double C1 = 4.16666666666666019037e-02;
    private static final double C2 = -1.38888888888741095749e-03;
    private static final double C3 = 2.48015872894767294178e-05;
    private static final double C4 = -2.75573143513906633035e-07;
    private static final double C5 = 2.08757232129817482790e-09;
    private static final double C6 = -1.13596475577881948265e-11;
    private static final double INV_PIO2 = 6.36619772367581382433e-01;
    private static final double PIO2_1 = 1.57079632673412561417e+00;
    private static final double PIO2_1T = 6.07710050650619224932e-11;
    private static final double PIO2_2 = 6.07710050630396597660e-11;
    private static final double PIO2_2T = 2.02226624879595063154e-21;

    /** sin(x + y) on |x + y| <= pi/4, y the tail of x. */
    private static double kSin(double x, double y, boolean tail) {
        if (Math.abs(x) < 7.450580596923828e-9) {   // 2^-27
            return x;
        }
        double z = x * x;
        double v = z * x;
        double r = S2 + z * (S3 + z * (S4 + z * (S5 + z * S6)));
        return tail ? x - ((z * (0.5 * y - v * r) - y) - v * S1) : x + v * (S1 + z * r);
    }

    /** cos(x + y) on |x + y| <= pi/4. */
    private static double kCos(double x, double y) {
        double ax = Math.abs(x);
        if (ax < 7.450580596923828e-9) {
            return 1.0;
        }
        double z = x * x;
        double r = z * (C1 + z * (C2 + z * (C3 + z * (C4 + z * (C5 + z * C6)))));
        if (ax < 0.3) {
            return 1.0 - (0.5 * z - (z * r - x * y));
        }
        // a quarter of x with its low bits cut, so 1 - qx is exact
        double qx = ax > 0.78125 ? 0.28125 : (double) (float) (ax * 0.25);
        double hz = 0.5 * z - qx;
        double a = 1.0 - qx;
        return a - (hz - (z * r - x * y));
    }

    /** x reduced by n pi/2: {n, the head, the tail}. Exact enough for any angle a fight makes (|x| far below 2^20). */
    private static int reduce(double x, double[] out) {
        int n = (int) Math.floor(x * INV_PIO2 + 0.5);
        double fn = n;
        double r = x - fn * PIO2_1;
        double w = fn * PIO2_1T;
        double y0 = r - w;
        if (Math.abs(fn) > 32) {   // a second step past the first bits of pi/2
            double t = r;
            w = fn * PIO2_2;
            r = t - w;
            w = fn * PIO2_2T - ((t - r) - w);
            y0 = r - w;
        }
        out[0] = y0;
        out[1] = (r - y0) - w;
        return n;
    }

    public static double sin(double x) {
        if (Math.abs(x) <= PI_O_4) {
            return kSin(x, 0, false);
        }
        if (Double.isNaN(x) || Double.isInfinite(x)) {
            return Double.NaN;
        }
        double[] y = new double[2];
        switch (reduce(x, y) & 3) {
            case 0:
                return kSin(y[0], y[1], true);
            case 1:
                return kCos(y[0], y[1]);
            case 2:
                return -kSin(y[0], y[1], true);
            default:
                return -kCos(y[0], y[1]);
        }
    }

    public static double cos(double x) {
        if (Math.abs(x) <= PI_O_4) {
            return kCos(x, 0);
        }
        if (Double.isNaN(x) || Double.isInfinite(x)) {
            return Double.NaN;
        }
        double[] y = new double[2];
        switch (reduce(x, y) & 3) {
            case 0:
                return kCos(y[0], y[1]);
            case 1:
                return -kSin(y[0], y[1], true);
            case 2:
                return -kCos(y[0], y[1]);
            default:
                return kSin(y[0], y[1], true);
        }
    }

    // ---------------------------------------------------------------- atan, atan2

    private static final double[] ATAN_HI = {4.63647609000806093515e-01, 7.85398163397448278999e-01,
            9.82793723247329054082e-01, 1.57079632679489655800e+00};
    private static final double[] ATAN_LO = {2.26987774529616870924e-17, 3.06161699786838301793e-17,
            1.39033110312309984516e-17, 6.12323399573676603587e-17};
    private static final double[] AT = {3.33333333333329318027e-01, -1.99999999998764832476e-01,
            1.42857142725034663711e-01, -1.11111104054623557880e-01, 9.09088713343650656196e-02,
            -7.69187620504482999495e-02, 6.66107313738753120669e-02, -5.83357013379057348645e-02,
            4.97687799461593236017e-02, -3.65315727442169155270e-02, 1.62858201153657823623e-02};

    public static double atan(double x) {
        if (Double.isNaN(x)) {
            return x;
        }
        double ax = Math.abs(x);
        if (ax >= 7.378697629483821e19) {   // 2^66
            return x > 0 ? ATAN_HI[3] + ATAN_LO[3] : -ATAN_HI[3] - ATAN_LO[3];
        }
        int id;
        double t;
        if (ax < 0.4375) {
            if (ax < 1.862645149230957e-9) {   // 2^-29
                return x;
            }
            id = -1;
            t = x;
        } else if (ax < 1.1875) {
            if (ax < 0.6875) {
                id = 0;
                t = (2.0 * ax - 1.0) / (2.0 + ax);
            } else {
                id = 1;
                t = (ax - 1.0) / (ax + 1.0);
            }
        } else if (ax < 2.4375) {
            id = 2;
            t = (ax - 1.5) / (1.0 + 1.5 * ax);
        } else {
            id = 3;
            t = -1.0 / ax;
        }
        double z = t * t;
        double w = z * z;
        double s1 = z * (AT[0] + w * (AT[2] + w * (AT[4] + w * (AT[6] + w * (AT[8] + w * AT[10])))));
        double s2 = w * (AT[1] + w * (AT[3] + w * (AT[5] + w * (AT[7] + w * AT[9]))));
        if (id < 0) {
            return t - t * (s1 + s2);
        }
        z = ATAN_HI[id] - ((t * (s1 + s2) - ATAN_LO[id]) - t);
        return x < 0 ? -z : z;
    }

    private static boolean negative(double v) {
        return v < 0 || (v == 0 && 1 / v < 0);
    }

    public static double atan2(double y, double x) {
        if (Double.isNaN(x) || Double.isNaN(y)) {
            return x + y;
        }
        if (x == 1.0) {
            return atan(y);
        }
        int m = (negative(y) ? 1 : 0) | (negative(x) ? 2 : 0);
        if (y == 0) {
            switch (m) {
                case 0:
                case 1:
                    return y;
                case 2:
                    return PI;
                default:
                    return -PI;
            }
        }
        if (x == 0) {
            return y < 0 ? -PI_O_2 : PI_O_2;
        }
        if (Double.isInfinite(x)) {
            if (Double.isInfinite(y)) {
                switch (m) {
                    case 0:
                        return PI_O_4;
                    case 1:
                        return -PI_O_4;
                    case 2:
                        return 3.0 * PI_O_4;
                    default:
                        return -3.0 * PI_O_4;
                }
            }
            switch (m) {
                case 0:
                    return 0.0;
                case 1:
                    return -0.0;
                case 2:
                    return PI;
                default:
                    return -PI;
            }
        }
        if (Double.isInfinite(y)) {
            return y < 0 ? -PI_O_2 : PI_O_2;
        }
        double r = Math.abs(y / x);
        double z;
        if (r > 1.152921504606847e18) {   // 2^60
            z = PI_O_2 + 0.5 * PI_LO;
        } else if (x < 0 && r < 8.673617379884035e-19) {   // 2^-60
            z = 0.0;
        } else {
            z = atan(r);
        }
        switch (m) {
            case 0:
                return z;
            case 1:
                return -z;
            case 2:
                return PI - (z - PI_LO);
            default:
                return (z - PI_LO) - PI;
        }
    }

    // ---------------------------------------------------------------- exp, tanh, pow, hypot, toRadians

    private static final double LN2_HI = 6.93147180369123816490e-01;
    private static final double LN2_LO = 1.90821492927058770002e-10;
    private static final double INV_LN2 = 1.44269504088896338700e+00;
    private static final double P1 = 1.66666666666666019037e-01;
    private static final double P2 = -2.77777777770155933842e-03;
    private static final double P3 = 6.61375632143793436117e-05;
    private static final double P4 = -1.65339022054652515390e-06;
    private static final double P5 = 4.13813679705723846039e-08;

    /** 2^k, exact, for k in [-1022, 1023]. */
    private static double twoTo(int k) {
        return Double.longBitsToDouble(((long) (k + 1023)) << 52);
    }

    public static double exp(double x) {
        if (Double.isNaN(x)) {
            return x;
        }
        if (x > 7.09782712893383973096e+02) {
            return Double.POSITIVE_INFINITY;
        }
        if (x < -7.45133219101941108420e+02) {
            return 0.0;
        }
        double ax = Math.abs(x);
        double hi = 0;
        double lo = 0;
        int k = 0;
        if (ax > 0.5 * 0.6931471805599453) {
            if (ax < 1.5 * 0.6931471805599453) {
                k = x < 0 ? -1 : 1;
                hi = x - k * LN2_HI;
                lo = k * LN2_LO;
            } else {
                k = (int) (INV_LN2 * x + (x < 0 ? -0.5 : 0.5));
                double t = k;
                hi = x - t * LN2_HI;
                lo = t * LN2_LO;
            }
            x = hi - lo;
        } else if (ax < 3.725290298461914e-9) {   // 2^-28
            return 1.0 + x;
        }
        double t = x * x;
        double c = x - t * (P1 + t * (P2 + t * (P3 + t * (P4 + t * P5))));
        if (k == 0) {
            return 1.0 - ((x * c) / (c - 2.0) - x);
        }
        double y = 1.0 - ((lo - (x * c) / (2.0 - c)) - hi);
        if (k >= -1021) {
            return k == 1024 ? y * 2.0 * twoTo(1023) : y * twoTo(k);
        }
        return y * twoTo(k + 1000) * twoTo(-1000);
    }

    public static double tanh(double x) {
        if (Double.isNaN(x)) {
            return x;
        }
        double ax = Math.abs(x);
        if (ax >= 22) {
            return x < 0 ? -1.0 : 1.0;
        }
        if (ax < 2.7755575615628914e-17) {   // 2^-55
            return x;
        }
        double e = exp(2 * ax);
        double z = 1.0 - 2.0 / (e + 1.0);
        return x < 0 ? -z : z;
    }

    /** b to an integer power, by multiplication in order (Math.pow may differ in the last bit). */
    public static double pow(double b, int n) {
        if (n < 0) {
            return 1.0 / pow(b, -n);
        }
        double r = 1.0;
        for (int i = 0; i < n; i++) {
            r *= b;
        }
        return r;
    }

    public static double hypot(double x, double y) {
        return Math.sqrt(x * x + y * y);
    }

    /** As Java 11 writes it (TeaVM multiplies first). */
    public static double toRadians(double degrees) {
        return degrees / 180.0 * PI;
    }
}
