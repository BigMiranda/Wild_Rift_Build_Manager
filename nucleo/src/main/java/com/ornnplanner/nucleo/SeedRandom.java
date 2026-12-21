package com.ornnplanner.nucleo;

/**
 * Rodada 36: the draws of {@code java.util.SplittableRandom} (JDK 8 to 16, the same seed gives the same numbers), written
 * here because the browser's class library has none. {@code SeedRandomTest} checks it against the JDK's.
 */
public final class SeedRandom {
    private static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;

    private long seed;

    public SeedRandom(long seed) {
        this.seed = seed;
    }

    private long nextSeed() {
        return seed += GOLDEN_GAMMA;
    }

    private static int mix32(long z) {
        z = (z ^ (z >>> 33)) * 0x62a9d9ed799705f5L;
        return (int) (((z ^ (z >>> 28)) * 0xcb24d0a5c88c35b3L) >>> 32);
    }

    /** A whole number in [0, bound). */
    public int nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be positive");
        }
        int r = mix32(nextSeed());
        int m = bound - 1;
        if ((bound & m) == 0) {
            r &= m;
        } else {
            for (int u = r >>> 1; u + m - (r = u % bound) < 0; u = mix32(nextSeed()) >>> 1) {
                // rejected: draw again
            }
        }
        return r;
    }
}
