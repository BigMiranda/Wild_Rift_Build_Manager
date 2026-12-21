package com.ornnplanner.arena;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.ornnplanner.arena.ArenaModel.Action;
import com.ornnplanner.arena.ArenaModel.Dummy;
import com.ornnplanner.arena.ArenaModel.ObjectiveBuffs;
import com.ornnplanner.arena.ArenaModel.RiftOptions;
import com.ornnplanner.arena.ArenaModel.SafeZone;
import com.ornnplanner.arena.ArenaModel.TeamPlan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 36: the scenario a user writes (its champions by saved build), apart from {@link ArenaModel} because a slot
 * names a saved build of the database; the fight core ({@code nucleo/}) receives {@link Arena.Input}s instead.
 */
public final class ArenaSetup {
    private ArenaSetup() {
    }

    /** A champion in the scenario: a saved build at a game minute, its side and where it starts. */
    public static class Slot {
        /** 0 = blue, 1 = red. */
        public int team;
        public Long buildId;
        /** Game minute of the build (null = its end of match, else its last purchase). */
        public Double minute;
        /** Permanent stacks of the sheet's `acumulos_permanentes` (Nasus, Sion); null = estimated by the minute. */
        public Double permanentStacks;
        /** Start position (null = next to its side's Nexus). */
        public Double x;
        public Double y;
        /** Enemy it focuses when nothing else is ordered: index in the scenario's fighters (null = the nearest). */
        public Integer target;
        /** Uses its abilities on its own when the timeline does not say otherwise (in priority order). */
        public boolean autoAbilities = true;
        public List<String> priority = new ArrayList<>(List.of("R", "3", "1", "2"));
        /**
         * What decides when the timeline gives no order: script (null too: chase, attack, abilities in priority) or
         * tactical (also dodges, retreats, kites, recasts and uses actives and spells).
         */
        public String brain;
        /**
         * Rodada 28: the game plan above the brain (planos_<patch>.yml: trocar_recuar, cutucar_janela, entrar_janela,
         * troca_longa, segurar); null = none. Only a brain with a policy follows it (the script does not).
         */
        public String plan;
        /** Rodada 28: the posture asked of a trained AI (one of {@code Observation.STYLES}); null = its default. */
        public String style;
        /** Rodada 28: measure how it delivers its damage ({@code FighterStats.delivery}). */
        public boolean delivery;
        /**
         * Rodada 28, part 6: a guide of the build's champion: read against the other side's champions (the lane opponent
         * is the one in the same place on its side, else the first), its order, page and spells replace the build's; with
         * no plan asked, the page's plan (the likeliest style with that keystone). Null = the build as it is.
         */
        public Long guideId;
        /** Rodada 34, part 7: the exit of the guide to use, by id (null = the guide picks by the match: its best exit). */
        public String guideExit;
        /** Rodada 35: the player's level (niveis_ia_<patch>.yml; null = no limitation, the fight of today). */
        public String skill;
        /** Rodada 35: the seed of the level's draws (each fighter gets its own from it and its place). */
        public long skillSeed = 1;
        /** Second at which a delayed status turns on (source -> s), instead of its own conditions. */
        public Map<String, Double> activations = new LinkedHashMap<>();
        /**
         * Takes the target its side's plan picks ({@link Scenario#teams}); false = its fixed {@link #target} or the
         * nearest enemy, as before team plans. Ignored when the scenario has no plans.
         */
        public boolean followTeam = true;
        /** A ragdoll instead of a build ({@link #buildId} is then ignored). */
        public Dummy dummy;
        /** Items of the build left out (the lab's value of each item); null = none. */
        public java.util.Set<Long> excludeItems;
        /** A moment of a whole match: only the first steps of the build, at this level, with this share of its health. */
        public Integer matchSteps;
        public Integer matchLevel;
        public Double startHealth;
        /**
         * A build that is not saved (the planner's draft, or Admin › Fichas' champion with no items), used instead of
         * {@link #buildId}: read from a request, never written back (so it is never stored with a scenario).
         */
        @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
        public BuildData.Build build;
        /**
         * Items of the build held as other items (original id -> a synthetic item: only its flat stats, or the same gold
         * in pure stats), for the effectiveness reports; never stored.
         */
        @JsonIgnore
        public Map<Long, com.ornnplanner.engine.Model.ItemDef> replaceItems;
        /** Items held differently (passives off, flat stats on top), for the measured value of a passive; never stored. */
        @JsonIgnore
        public Map<Long, com.ornnplanner.engine.Model.ItemEdit> edits;
        /** Rodada 16: hold exactly these items instead of the build's purchases (FighterBuilder.Combatant#holdItems). */
        @JsonIgnore
        public List<Long> holdItems;
        /** Rodada 16: synthetic items of pure stats held on top. */
        @JsonIgnore
        public List<com.ornnplanner.engine.Model.ItemDef> extraItems;
    }

    public static class Scenario {
        /**
         * Rodada 31, part 3: the precautionary, peel and speed uses of heals and shields for allies (null = on; false =
         * only by the damage already taken, as in Rodada 25).
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Boolean precaution;
        public Long id;
        public String name;
        public String note;
        public List<Slot> fighters = new ArrayList<>();
        public List<Action> actions = new ArrayList<>();
        /** Time limit of the run (s). */
        public double duration = 60;
        /**
         * Plan of each side (blue, red). Null = no plans, as in scenarios saved before them: each champion picks its
         * own target (its fixed one, else the nearest).
         */
        public TeamPlan[] teams;
        /** A side's safe zone at its end of the lane (tower or fountain), or null: nowhere to run. */
        public SafeZone safeZone;
        /** The full map ("Summoner's Rift"); null = the single lane, as every scenario saved before it. */
        public RiftOptions rift;
        /** What each side (blue, red) starts with from the objectives; null = nothing. */
        public ObjectiveBuffs[] objectives;
    }
}
