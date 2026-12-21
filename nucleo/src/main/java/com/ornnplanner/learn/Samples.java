package com.ornnplanner.learn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Rodada 21.b, part 1: the single data set. Every fight of the Arena and every whole match that runs while a sink is
 * set (the app's {@link SampleStore}) offers its rows here; without a sink (tests, the public version) nothing is built
 * and nothing in the simulation changes. The sink keeps a share of them and writes them out of the caller's thread.
 */
public final class Samples {

    private Samples() {
    }

    private static volatile Consumer<Fight> fights;
    private static volatile Consumer<Match> matches;

    /** One champion in one fight: the context, what it did and how it ended. */
    public static class Fight {
        /** Who made the fight: arena | liga | efetividade | atlas | campanha | partida | primeiro_encontro ... */
        public String kind;
        public String champion;
        public int team;
        public String lane;
        public String style;
        public int level;
        public double minute;
        public List<String> items = new ArrayList<>();
        public List<String> runes = new ArrayList<>();
        public List<String> spells = new ArrayList<>();
        public double gold;
        public double xp;
        public List<String> allies = new ArrayList<>();
        public List<String> enemies = new ArrayList<>();
        /** Measures by name (see {@link SampleStore#MEASURES}). */
        public Map<String, Double> measures = new LinkedHashMap<>();
        /** Rodada 25, part 3: damage dealt to each enemy champion (by name); not stored, read by the calibration. */
        public Map<String, Double> dealtTo = new LinkedHashMap<>();
        /**
         * Rodada 31, part 2: the healing and shields it gave, by source (item, rune, ability: "cura", "escudo_concedido",
         * "escudo_absorvido"); not stored, read by the calibration.
         */
        public Map<String, Map<String, Double>> careBySource = new LinkedHashMap<>();
        /** Rodada 31, part 2: damage dealt by source (item, rune, ability); not stored, read by the calibration. */
        public Map<String, Double> damageBySource = new LinkedHashMap<>();
        /** Its side won with it alive and every enemy dead. */
        public boolean cleanWin;
        public boolean survived;
        /** Its side's health share minus the other's at the end (-1..1). */
        public double advantage;
    }

    /** One whole simulated match. */
    public static class Match {
        public List<String> blue = new ArrayList<>();
        public List<String> red = new ArrayList<>();
        public List<String> roles = new ArrayList<>();
        public List<String> builds = new ArrayList<>();
        public List<String> styles = new ArrayList<>();
        public int winner = -1;
        public double minutes;
        /** Gold of the blue side minus the red's at 10, 15 and 20 min (null when the match ended before). */
        public Double gold10;
        public Double gold15;
        public Double gold20;
        /** Rodada 27: the match every 5 minutes (the win probability's states). */
        public List<com.ornnplanner.arena.rift.MatchState> states = new ArrayList<>();
    }

    public static boolean active() {
        return fights != null;
    }

    public static void sink(Consumer<Fight> fightSink, Consumer<Match> matchSink) {
        fights = fightSink;
        matches = matchSink;
    }

    public static void offer(Fight f) {
        Consumer<Fight> s = fights;
        if (s != null && f != null) {
            s.accept(f);
        }
    }

    public static void offer(Match m) {
        Consumer<Match> s = matches;
        if (s != null && m != null) {
            s.accept(m);
        }
    }
}
