package com.ornnplanner.engine;

import com.ornnplanner.nucleo.SeedRandom;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Rodada 36: the core's copy of SplittableRandom draws what the JDK's draws (the drakes' order stays the same). */
class SeedRandomTest {

    @Test
    void drawsAsTheJdk() {
        for (long s = -50; s < 50; s++) {
            long seed = s * 0x9E3779B97F4A7C15L + 77;
            SplittableRandom jdk = new SplittableRandom(seed);
            SeedRandom own = new SeedRandom(seed);
            for (int i = 0; i < 200; i++) {
                int bound = 1 + (i * 37 + (int) (s & 0xff)) % 1000;
                assertEquals(jdk.nextInt(bound), own.nextInt(bound), "seed " + s + " draw " + i);
            }
        }
    }
}
