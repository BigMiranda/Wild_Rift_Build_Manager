package com.ornnplanner.arena.winprob;

import com.ornnplanner.arena.rift.MatchState;

import java.util.List;

/**
 * Rodada 27, part 1: a match state as the win probability's features, from the blue side (team 0): every feature but
 * the clock is blue minus red, so the red side's view is the same vector with those signs flipped ({@link #flip}).
 * Pure.
 */
public final class WinFeatures {

    private WinFeatures() {
    }

    /** The full set (the simulated matches). Index 0, the clock, is the only one that does not flip. */
    public static final List<String> FULL = List.of("minuto", "ouro", "ouro_relativo", "nivel", "abates", "mortes",
            "mortos_agora", "renascer", "vida_maxima", "dano_ataque", "poder_habilidade", "velocidade_ataque", "torres",
            "placas", "dragoes", "alma", "barao", "anciao");

    /** The reduced set: what a real match's gold curve gives (the gold difference and the minute). */
    public static final List<String> REDUCED = List.of("minuto", "ouro", "ouro_x_minuto");

    /** The full features of a state (blue minus red; gold in thousands, the clock in tens of minutes). */
    public static double[] full(MatchState s) {
        double[] f = new double[FULL.size()];
        double minute = s.minute();
        f[0] = minute / 10;
        double goldBlue = 0;
        double goldRed = 0;
        for (int i = 0; i < s.seats(); i++) {
            double sign = s.team[i] == 0 ? 1 : -1;
            if (s.team[i] == 0) {
                goldBlue += s.gold[i];
            } else {
                goldRed += s.gold[i];
            }
            f[3] += sign * s.level[i];
            f[4] += sign * s.kills[i];
            f[5] += sign * s.deaths[i];
            f[6] += sign * (s.dead[i] ? 1 : 0);
            f[7] += sign * s.respawnIn[i] / 10;
            double[] st = s.stats[i];
            f[8] += sign * st[0] / 1000;
            f[9] += sign * st[1] / 100;
            f[10] += sign * st[3] / 100;
            f[11] += sign * st[2];
        }
        f[1] = (goldBlue - goldRed) / 1000;
        f[2] = goldBlue + goldRed <= 0 ? 0 : 10 * (goldBlue - goldRed) / (goldBlue + goldRed);
        f[12] = s.towers[0] - s.towers[1];
        f[13] = s.plates[0] - s.plates[1];
        f[14] = s.drakes[0] - s.drakes[1];
        f[15] = (s.soul[0] ? 1 : 0) - (s.soul[1] ? 1 : 0);
        f[16] = (s.baron[0] ? 1 : 0) - (s.baron[1] ? 1 : 0);
        f[17] = (s.elder[0] ? 1 : 0) - (s.elder[1] ? 1 : 0);
        return f;
    }

    /** The reduced features from a gold difference (blue minus red, or the user's side minus the other) and a minute. */
    public static double[] reduced(double goldDiff, double minute) {
        double g = goldDiff / 1000;
        return new double[] {minute / 10, g, g * minute / 10};
    }

    /** The reduced features of a simulated state. */
    public static double[] reduced(MatchState s) {
        double diff = 0;
        for (int i = 0; i < s.seats(); i++) {
            diff += s.team[i] == 0 ? s.gold[i] : -s.gold[i];
        }
        return reduced(diff, s.minute());
    }

    /** The other side's view: every feature but the clock (index 0) changes sign. */
    public static double[] flip(double[] x) {
        double[] y = x.clone();
        for (int i = 1; i < y.length; i++) {
            y[i] = -y[i];
        }
        return y;
    }
}
