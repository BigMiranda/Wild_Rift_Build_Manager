package com.ornnplanner.arena.draft;

/**
 * The number the game draws over Coração de Aço, which may be short of its thousand: over a small icon only the last three
 * digits fit (1.109 shows as "109"). Pure. During a match the thousand comes from what is known to be true of it (it only
 * goes up, and not so fast); with the item's own damage known (the end screens), from that.
 */
public final class Stacks {

    /** The item's damage for each point it gathered: the median of 141 real readings (1.68 to 4.16); see docs/ao-vivo-celular.md. */
    static final double DAMAGE_EACH = 3.15;
    /** The most it gathers: a team fight at once, and by the minute (98% of the real ones stay under 91 a minute). */
    static final int AT_ONCE = 250;
    static final int A_MINUTE = 130;

    private Stacks() {
    }

    /** What it is worth; {@code sure} = false: at least this, it may be a whole number of thousands more. */
    public static final class Reading {
        public final int value;
        public final boolean sure;

        Reading(int value, boolean sure) {
            this.value = value;
            this.sure = sure;
        }
    }

    /**
     * The number as read (its digits, a zero in front included) at the match's second {@code t}, after what was known at
     * {@code before} (null = nothing yet); null = it can not be, so it was misread.
     */
    public static Reading live(String read, int t, Reading known, int before) {
        int n = Integer.parseInt(read);
        int room = AT_ONCE + (int) (A_MINUTE * (long) Math.max(0, t - (known == null ? 0 : before)) / 60);
        int most = (known == null ? 0 : known.value) + room;
        if (read.length() > 3) {
            return known != null && known.sure && (n < known.value || n > most) || n > AT_ONCE + (long) A_MINUTE * t / 60 ? null : new Reading(n, true);
        }
        // three digits with a zero in front are the end of a longer number; under three, the whole of a small one
        int least = Math.max(known == null ? 0 : known.value, read.length() == 3 && read.charAt(0) == '0' ? 1000 : 0);
        int v = n;
        while (v < least) {
            v += 1000;
        }
        if (v > most) {
            return null;
        }
        return new Reading(v, known != null ? known.sure : read.length() < 3 || v + 1000 > most);
    }

    /** The whole number for the damage the item made: the thousand that leaves the usual damage for each point. */
    public static int byDamage(int read, Double damage) {
        if (damage == null || damage <= 0 || read >= 1000) {
            return read;
        }
        int best = read;
        for (int v = read; v <= read + 5000; v += 1000) {
            if (off(v, damage) < off(best, damage)) {
                best = v;
            }
        }
        return best;
    }

    private static double off(int v, double damage) {
        return Math.abs(Math.log(damage / Math.max(1, v) / DAMAGE_EACH));
    }
}
