package com.ornnplanner.arena.rift;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaSetup;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A whole match: what is asked, and what comes back (plain DTOs, exposed as JSON). */
public final class MatchModel {
    private MatchModel() {
    }

    /** A champion of the match. */
    public static class Slot {
        public long buildId;
        /** 0 = blue, 1 = red. */
        public int team;
        /** barao | selva | meio | dupla | suporte; null = by the champion's lanes and the free roles. */
        public String role;
        /** script (null too) | tactical | auto | ai:&lt;id&gt;: its brain in the fights. */
        public String brain = "tactical";
        /** A guide (Rodada 9, part 7): the purchases follow it, read at the draft against this match, instead of the build's order. */
        public Long guideId;
        /** Rodada 34: the guide's exit by id (null = the best exit of this match's reading). */
        public String guideExit;
        /** Rodada 35: the player's level in the fights (niveis_ia_<patch>.yml; null = no limitation). */
        public String skill;
        /**
         * Rodada 14: how it plays the lane phase, a key of {@code estilos_rota} in macro_&lt;patch&gt;.yml (null = padrao):
         * trocas_curtas, trocas_longas, recuado, pressao, roaming, ganks, visao.
         */
        public String style;
        /**
         * Rodada 29, part 3: a build that is not saved (a real match's player), used instead of {@link #buildId}; it
         * plays as the campaign's builds do (Rodada 14).
         */
        public BuildData.Build build;
    }

    public static class Request {
        public List<Slot> slots = new ArrayList<>();
        /** Minutes to stop at, when nobody destroyed a Nexus. */
        public double limit = 20;
        public long seed = 1;
        /** The macro of each side: "script" (null too) or "macro:&lt;id&gt;", a trained one (proposta-macro-treinada.md). */
        public String macroBlue;
        public String macroRed;
    }

    /** One second of the replay: everyone's place, health, gold and level, and the towers standing. */
    public static class Second {
        public double t;
        public double[][] xy;
        public double[] hp;
        public double[] gold;
        public int[] level;
        public int[] items;
        public boolean[] dead;
        public double[] towers;
        public List<double[]> waves = new ArrayList<>();
    }

    public static class Event {
        public double t;
        public String text;
        public Integer team;

        public Event() {
        }

        public Event(double t, Integer team, String text) {
            this.t = t;
            this.team = team;
            this.text = text;
        }
    }

    /** A fight of the match, with the scenario that rebuilds it at the fine step. */
    public static class Fight {
        public double t;
        public double x;
        public double y;
        public double seconds;
        public String text;
        public ArenaSetup.Scenario scenario;
    }

    /** How a champion ended, against what its build assumes. */
    public static class Player {
        public int seat;
        public long buildId;
        public String champion;
        public String build;
        public int team;
        public String role;
        public int level;
        public int kills;
        public int deaths;
        public double goldEarned;
        public double goldPerMin;
        public double plannedGoldPerMin;
        public double xp;
        public double xpPerMin;
        public double plannedXpPerMin;
        public int minions;
        public int monsters;
        public List<double[]> purchases = new ArrayList<>();
        /** Rodada 22: the build's order at the end (a seat with a guide may have changed it while playing). */
        public List<Long> order = new ArrayList<>();
    }

    public static class Result {
        public int winner = -1;
        public double seconds;
        public List<Player> players = new ArrayList<>();
        public List<Second> timeline = new ArrayList<>();
        public List<Event> events = new ArrayList<>();
        /** Rodada 27: the match every 5 minutes (the win probability's data set). */
        public List<MatchState> states = new ArrayList<>();
        public List<Fight> fights = new ArrayList<>();
        public List<double[]> towers = new ArrayList<>();
        public Map<String, Object> world = new LinkedHashMap<>();
        public List<String> left = new ArrayList<>();
        /** The seats that played with a sheet of quality C or D (estimated geometry), for the screen's warning. */
        public List<String> estimated = new ArrayList<>();
        /** The macro of each side, for the screen: "Roteiro" or "Macro treinada v3". */
        public List<String> macros = new ArrayList<>();
        /** What the run cost, for the report: seconds of the machine, and how many of them in fights. */
        public double runSeconds;
        public double fightSeconds;
    }
}
