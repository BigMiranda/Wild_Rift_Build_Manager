package com.ornnplanner.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 38: a saved build as data (its purchases, runes, champion and item choices), in the core so the planner's
 * timeline can be assembled in the browser too. The app stores it through {@code repo/BuildRepository}; nothing here
 * knows a database or a JSON library.
 */
public final class BuildData {

    private BuildData() {
    }

    /** Ragdoll stat as typed by the user; null = left blank. */
    public static class RagdollStat {
        public Double base;
        public Double growth;
    }

    /** One entry of a build's purchase sequence: an item purchase, or a purchase moment (kind "moment"). */
    public static class Step {
        public static final String MOMENT = "moment";
        public static final String SELL = "sell";

        /** "item" (default), "moment" or "sell" (sells one held copy of the item). */
        public String kind;
        public Long itemId;
        /** Count this item's conditional effects (stacks, in combat, low health...). */
        public boolean includeConditional = true;
        /** Moment: exact game minute, or minutes after the previous purchase (one of the two). */
        public Double atMinute;
        public Double afterMinutes;
        /** Sale: "after" (right after the previous purchase; null too, as saved before v21) or "afford" (v21). */
        public String sellWhen;
        /** Purchase assumption over this item (a range of the sequence): null = the build's, "whole", "half", "small". */
        public String assume;

        public Step() {
        }

        public Step(long itemId, boolean includeConditional) {
            this.itemId = itemId;
            this.includeConditional = includeConditional;
        }

        public boolean moment() {
            return MOMENT.equals(kind);
        }

        public boolean sell() {
            return SELL.equals(kind);
        }
    }

    /** From a game minute on (until the next period), so many activations / stacks per minute. */
    public static class RatePeriod {
        public double start;
        public double perMinute;
    }

    /** From a game minute on (until the next step), a rune option's value. */
    public static class OptionStep {
        public double start;
        public int value;
        /** Seconds between one count and the next (Arcanista do Axioma's takedowns); null = the rune's default. */
        public Double gap;
    }

    /** Gold earned at a game minute. */
    public static class GoldEvent {
        public double minute;
        public double gold;
    }

    /** Rune page: 1 keystone, one rune per row of the primary tree, one rune of the secondary tree. */
    public static class RunePage {
        public String primary;
        public String secondary;
        public String keystone;
        /** Rows 1..3 of the primary tree (null = not chosen). */
        public List<String> primaryRunes = new ArrayList<>();
        public String secondaryRune;
        /** Rune name -> option value (enemies nearby, stacks...). */
        public Map<String, Integer> options = new LinkedHashMap<>();
        /**
         * Rune name -> its option by the match's minute (Inabalável: enemies nearby in the lane, the ganks and the team
         * fights), each step from its start minute until the next; none = the rune's default steps.
         */
        public Map<String, List<OptionStep>> optionSteps = new LinkedHashMap<>();
        /** Rune name -> count its conditional effects (default true). */
        public Map<String, Boolean> conditional = new LinkedHashMap<>();
        /**
         * Rune name -> activations / stacks per minute, in periods (runes that scale without limit): each period
         * from its start minute until the next one.
         */
        public Map<String, List<RatePeriod>> rates = new LinkedHashMap<>();

        /**
         * Reads the periods; a plain number (builds saved before periods existed) is one period from 0:00. A setter, so
         * any JSON reader of the app takes it without an annotation (the core knows no JSON library).
         */
        public void setRates(Map<String, Object> raw) {
            rates = new LinkedHashMap<>();
            if (raw == null) {
                return;
            }
            raw.forEach((rune, v) -> {
                List<RatePeriod> list = new ArrayList<>();
                if (v instanceof Number) {
                    RatePeriod p = new RatePeriod();
                    p.perMinute = ((Number) v).doubleValue();
                    list.add(p);
                } else if (v instanceof List) {
                    for (Object o : (List<?>) v) {
                        if (o instanceof Map) {
                            Map<?, ?> m = (Map<?, ?>) o;
                            RatePeriod p = new RatePeriod();
                            p.start = m.get("start") instanceof Number ? ((Number) m.get("start")).doubleValue() : 0;
                            p.perMinute = m.get("perMinute") instanceof Number ? ((Number) m.get("perMinute")).doubleValue() : 0;
                            list.add(p);
                        }
                    }
                }
                rates.put(rune, list);
            });
        }
        /** Rune name -> gold it earned, at given minutes (runes that earn gold). */
        public Map<String, List<GoldEvent>> gold = new LinkedHashMap<>();

        /** Chosen runes, keystone first. */
        public List<String> chosen() {
            List<String> out = new ArrayList<>();
            if (keystone != null) {
                out.add(keystone);
            }
            for (String r : primaryRunes) {
                if (r != null) {
                    out.add(r);
                }
            }
            if (secondaryRune != null) {
                out.add(secondaryRune);
            }
            return out;
        }
    }

    /** Champion choices of a build: skill order and, per modeled effect (by name), option, conditional and stack rate. */
    public static class ChampionSetup {
        /** Priority of the basic abilities (e.g. [1, 3, 2]): the one maxed first comes first. */
        public List<Integer> skillOrder = new ArrayList<>(List.of(1, 2, 3));
        /**
         * Ability upgraded at each level 1..15 ("1", "2", "3" or "R"), chosen point by point; null = generated from
         * skillOrder.
         */
        public List<String> skillLevels;
        public Map<String, Integer> options = new LinkedHashMap<>();
        /** Effect name -> count its conditional lines (missing = the effect's default). */
        public Map<String, Boolean> conditional = new LinkedHashMap<>();
        /** Effect name -> stacks per minute, in periods (souls, stacks, kills...). */
        public Map<String, List<RatePeriod>> rates = new LinkedHashMap<>();
    }

    /**
     * Choices for the modeled item effects of a build (efeitos_itens), by "item|effect": on / off, option and stack rate.
     * They apply to every purchase of the item.
     */
    public static class ItemSetup {
        public Map<String, Integer> options = new LinkedHashMap<>();
        /** "item|effect" -> count its conditional lines (missing = the effect's default). */
        public Map<String, Boolean> conditional = new LinkedHashMap<>();
        /** "item|effect" -> stacks / activations per minute, in periods. */
        public Map<String, List<RatePeriod>> rates = new LinkedHashMap<>();
    }

    public static class Build {
        /** Objectives on top of the build in a reading of it (the planner's selector); never stored. */
        @com.ornnplanner.nucleo.Omit(com.ornnplanner.nucleo.Omit.When.NULL)
        public com.ornnplanner.arena.ArenaModel.ObjectiveBuffs objectives;
        public Long id;
        public long folderId;
        public String name;
        public String note;
        public String unitCode;
        public double goldPerMin;
        public double xpPerMin;
        /** Assume the missing half items of each purchase are bought before it, as gold allows. */
        public boolean assumeHalfItems;
        /** Assume the missing smaller (basic) items of each purchase are bought before it. */
        public boolean assumeSmallItems;
        public List<Step> steps = new ArrayList<>();
        public RunePage runePage;
        public ChampionSetup championSetup;
        public ItemSetup itemSetup;
        /** Game minute the match ended (optional): the timeline goes up to it. */
        public Double matchEnd;
        /** Two summoner spells (names). */
        public List<String> spells = new ArrayList<>();
        public Map<String, RagdollStat> ragdollStats = new LinkedHashMap<>();
        public String createdAt;
        public String updatedAt;
    }
}
