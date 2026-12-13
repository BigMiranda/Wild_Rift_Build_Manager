package com.ornnplanner.arena.rift;

/**
 * Rodada 27, part 1: what a whole match is at a moment, as far as the win probability w(x) reads it. Only what the
 * end-of-match screen reader can also read from a real match: per player gold, level, kills and deaths, the items
 * summed up as stats (never by name), dead or alive and the time to respawn; per side the towers, plates, drakes and the
 * soul, Baron and the Elder active; the clock. Plain DTO, exposed as JSON (the data set keeps it).
 */
public final class MatchState {
    /** Seconds of the match. */
    public double t;
    public int[] team;
    /** Gold earned so far (the starting gold included). */
    public double[] gold;
    /** Gold spent on the build's purchases so far. */
    public double[] spent;
    public int[] level;
    public int[] kills;
    public int[] deaths;
    public boolean[] dead;
    /** Seconds until it respawns (0 alive). */
    public double[] respawnIn;
    /** Max health, attack damage, attacks per second, ability power, move speed (the items summed up as stats). */
    public double[][] stats;
    /** Per side: enemy towers it destroyed, enemy plates it took, drakes, soul, Baron active, Elder active. */
    public int[] towers = new int[2];
    public int[] plates = new int[2];
    public int[] drakes = new int[2];
    public boolean[] soul = new boolean[2];
    public boolean[] baron = new boolean[2];
    public boolean[] elder = new boolean[2];

    public double minute() {
        return t / 60;
    }

    public int seats() {
        return team == null ? 0 : team.length;
    }
}
