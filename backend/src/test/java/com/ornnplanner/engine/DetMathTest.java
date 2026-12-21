package com.ornnplanner.engine;

import com.ornnplanner.nucleo.DetMath;
import com.ornnplanner.nucleo.Fmt;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 36: the core's own math ({@link DetMath}) stays within two ulps of {@link StrictMath} (tanh four) on the ranges a fight
 * uses, and keeps the special cases. Its point is to be the same bits in the browser (NucleoBrowserParityTest); this
 * test is about being right.
 */
class DetMathTest {

    private static double ulps(double a, double b) {
        if (a == b) {
            return 0;
        }
        return Math.abs(a - b) / Math.ulp(b);
    }

    private static void near(String name, DoubleUnaryOperator mine, DoubleUnaryOperator ref, double lo, double hi, double tol) {
        Random r = new Random(36);
        double worst = 0;
        double at = 0;
        for (int i = 0; i < 200_000; i++) {
            double x = lo + (hi - lo) * r.nextDouble();
            double u = ulps(mine.applyAsDouble(x), ref.applyAsDouble(x));
            if (u > worst) {
                worst = u;
                at = x;
            }
        }
        assertTrue(worst <= tol, name + ": " + worst + " ulps at " + at);
    }

    @Test
    void sinAndCosAreWithinTwoUlps() {
        near("sin", DetMath::sin, StrictMath::sin, -0.8, 0.8, 1);
        near("sin", DetMath::sin, StrictMath::sin, -40, 40, 2);
        near("cos", DetMath::cos, StrictMath::cos, -0.8, 0.8, 1);
        near("cos", DetMath::cos, StrictMath::cos, -40, 40, 2);
        near("sin longe", DetMath::sin, StrictMath::sin, -1e5, 1e5, 2);
        near("cos longe", DetMath::cos, StrictMath::cos, -1e5, 1e5, 2);
    }

    @Test
    void atanAndAtan2AreWithinTwoUlps() {
        near("atan", DetMath::atan, StrictMath::atan, -50, 50, 1);
        Random r = new Random(7);
        for (int i = 0; i < 200_000; i++) {
            double y = (r.nextDouble() - 0.5) * 2000;
            double x = (r.nextDouble() - 0.5) * 2000;
            double u = ulps(DetMath.atan2(y, x), StrictMath.atan2(y, x));
            assertTrue(u <= 2, "atan2(" + y + ", " + x + "): " + u);
        }
        assertEquals(StrictMath.atan2(0.0, -1.0), DetMath.atan2(0.0, -1.0));
        assertEquals(StrictMath.atan2(-0.0, -1.0), DetMath.atan2(-0.0, -1.0));
        assertEquals(StrictMath.atan2(-0.0, 1.0), DetMath.atan2(-0.0, 1.0));
        assertEquals(StrictMath.atan2(3.0, 0.0), DetMath.atan2(3.0, 0.0));
        assertEquals(StrictMath.atan2(-3.0, 0.0), DetMath.atan2(-3.0, 0.0));
        assertTrue(Double.isNaN(DetMath.atan2(Double.NaN, 1)));
    }

    @Test
    void expTanhPowHypotAndRadians() {
        near("exp", DetMath::exp, StrictMath::exp, -50, 50, 1);
        near("exp perto", DetMath::exp, StrictMath::exp, -1, 1, 1);
        near("tanh", DetMath::tanh, StrictMath::tanh, 0.5, 20, 4);
        // near zero tanh loses relative bits (1 - 2/(e+1)), never absolute ones
        Random r = new Random(3);
        for (int i = 0; i < 100_000; i++) {
            double x = (r.nextDouble() - 0.5) * 2;
            assertEquals(StrictMath.tanh(x), DetMath.tanh(x), 1e-15);
        }
        assertEquals(1.0, DetMath.tanh(30));
        assertEquals(-1.0, DetMath.tanh(-30));
        assertEquals(StrictMath.pow(0.93, 3), DetMath.pow(0.93, 3), 1e-15);
        assertEquals(1.0, DetMath.pow(0.5, 0));
        assertEquals(5.0, DetMath.hypot(3, 4));
        assertEquals(Math.toRadians(50), DetMath.toRadians(50));
        assertEquals(Double.POSITIVE_INFINITY, DetMath.exp(1000));
        assertEquals(0.0, DetMath.exp(-1000));
        near("exp alto", DetMath::exp, StrictMath::exp, 700, 709.7, 1);
        near("exp baixo", DetMath::exp, StrictMath::exp, -744, -700, 1);
    }

    /** The fight's texts: as String.format away from exact ties (1.625 is a tie: half up, as the JVM writes it). */
    @Test
    void numbersInTextsAreWrittenAsTheJvmWritesThem() {
        Random r = new Random(11);
        for (int i = 0; i < 100_000; i++) {
            double v = (r.nextDouble() - 0.3) * Math.pow(10, r.nextInt(6));
            for (int d = 0; d <= 2; d++) {
                assertEquals(String.format(java.util.Locale.ROOT, "%." + d + "f", v), Fmt.fixed(d, v), v + " com " + d);
            }
            assertEquals(String.format(java.util.Locale.ROOT, "%,.0f", v), Fmt.grouped(v), String.valueOf(v));
        }
        assertEquals("1.63", Fmt.fixed(2, 1.625));
        assertEquals("-0.0", Fmt.fixed(1, -0.04));
        assertEquals("1,234,568", Fmt.grouped(1234567.5));
        assertEquals("07", Fmt.twoDigits(7));
        assertEquals("12", Fmt.twoDigits(12));
    }
}
