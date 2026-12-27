package com.ornnplanner.engine;

import com.ornnplanner.engine.BuildData.Build;
import com.ornnplanner.engine.BuildData.RagdollStat;
import com.ornnplanner.engine.Model.EngineInput;
import com.ornnplanner.engine.Model.ReferenceData;
import com.ornnplanner.engine.Model.StatGrowth;
import com.ornnplanner.engine.Model.TimelineResult;
import com.ornnplanner.engine.Model.UnitProfile;
import com.ornnplanner.seed.ChampionBook;
import com.ornnplanner.seed.ItemEffectBook;
import com.ornnplanner.seed.RuneBook;
import com.ornnplanner.seed.ShopRulesBook;
import com.ornnplanner.service.SlowBook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 38: a saved build's timeline, assembled from the build and the reference data: its purchases and moments, its
 * runes and champion effects as items held from the start, the items' modeled effects with the build's choices, then
 * {@link TimelineEngine} and the slow estimate. The app's {@code PlannerService} reads the reference data from the
 * database and calls this; the browser gives the same data from the exported files.
 */
public final class BuildTimeline {

    /** The planner's default unit and the ragdoll (its stats typed in the build). */
    public static final String ORNN = "ORNN";
    public static final String RAGDOLL = "RAGDOLL";

    private final RuneBook runes;
    private final ChampionBook champions;
    private final ItemEffectBook itemEffects;
    private final ShopRulesBook shopRules;
    private final SlowBook slows;
    private final Map<String, Object> objectiveRules;

    public BuildTimeline(RuneBook runes, ChampionBook champions, ItemEffectBook itemEffects, ShopRulesBook shopRules,
                         SlowBook slows, Map<String, Object> objectiveRules) {
        this.runes = runes;
        this.champions = champions;
        this.itemEffects = itemEffects;
        this.shopRules = shopRules;
        this.slows = slows;
        this.objectiveRules = objectiveRules;
    }

    /** The build's timeline; {@code ref} is the caller's own copy (its items get the build's effects). */
    public TimelineResult calculate(Build build, ReferenceData ref, UnitProfile unit) {
        applyItemEffects(build, ref);
        EngineInput in = input(build, unit);
        TimelineResult result = new TimelineEngine(ref).run(in);
        if (!RAGDOLL.equals(in.unit.code)) {
            slows.apply(build, in.unit.name, ranged(in.unit.code), result.series);
        } else {
            boolean anyFilled = false;
            if (build.ragdollStats != null) {
                for (RagdollStat s : build.ragdollStats.values()) {
                    anyFilled |= s != null && (s.base != null || s.growth != null);
                }
            }
            if (!anyFilled) {
                result.warnings.add(0, "Boneco de pano sem status definidos: todos os campos em branco contam como 0.");
            }
        }
        return result;
    }

    /**
     * The build's timeline at one minute: the series' point at or right before it, without the slow estimate (null when
     * the build has no series: no XP to calculate).
     */
    public Model.MinutePoint pointAt(Build build, ReferenceData ref, UnitProfile unit, double minute) {
        applyItemEffects(build, ref);
        return new TimelineEngine(ref).pointAt(input(build, unit), minute);
    }

    /**
     * Stats of the build's champion holding {@code items} at a level and game minute, whatever the purchases and the
     * gold (same runes, champion effects and choices): every item is bought at once and the XP gives the level.
     * {@code ref} is the caller's own copy; {@code extra} are synthetic items held by their own ids, {@code edits}
     * items held differently (passives off, flat stats on top); {@code own} gives the build's own timeline at a minute
     * (when a timed item was bought; {@link #pointAt}), asked only when one is held.
     */
    public Model.MinutePoint snapshot(Build build, ReferenceData ref, UnitProfile unit, List<Long> items, int level,
                                      double minute, Map<Long, Model.ItemDef> extra, Map<Long, Model.ItemEdit> edits,
                                      java.util.function.DoubleFunction<Model.MinutePoint> own) {
        if (extra != null) {
            ref.items.putAll(extra);
        }
        applyItemEffects(build, ref);
        if (edits != null) {
            edits.forEach((id, e) -> {
                Model.ItemDef it = ref.items.get(id);
                if (it != null) {
                    List<Model.StatLine> lines = new ArrayList<>();
                    for (Model.StatLine l : it.stats) {
                        if (l.passive == null || !e.off.contains(l.passive)) {
                            lines.add(l);
                        }
                    }
                    e.extra.forEach((stat, v) -> lines.add(Model.StatLine.flat(stat, v)));
                    ref.items.put(id, it.withStats(lines));
                }
            });
        }
        EngineInput in = input(build, unit);
        double t = Math.max(minute, 0.01);
        in.itemIds = new ArrayList<>(items);
        in.conditional = new ArrayList<>();
        for (Long id : items) {
            Boolean cond = null;
            for (BuildData.Step s : build.steps == null ? List.<BuildData.Step>of() : build.steps) {
                if (!s.moment() && id.equals(s.itemId)) {
                    cond = s.includeConditional;
                }
            }
            in.conditional.add(cond == null || cond);
        }
        in.positions = new ArrayList<>();
        in.sells = new ArrayList<>();
        in.sellWhen = new ArrayList<>();
        in.assume = new ArrayList<>();
        in.moments = new ArrayList<>();
        in.extraGold = new ArrayList<>();
        in.assumeHalfItems = false;
        in.assumeSmallItems = false;
        in.goldPerMin = 1e9;
        in.shopRules = ShopRuleCheck.NONE;   // a hypothetical inventory: held as given
        in.acquiredAt = acquiredAt(build, items, t, ref, own);
        double from = ref.xpTable.getOrDefault(level, 0.0);
        Double to = ref.xpTable.get(level + 1);
        in.xpPerMin = (to == null ? from + 1 : (from + to) / 2) / t;
        in.matchEnd = t;
        return new TimelineEngine(ref).pointAt(in, t);
    }

    /** Whether when an item was bought changes what it gives (Rodada 13): stacks by time held or per minute, an evolution by time, kept stacks. */
    public static boolean timed(Model.ItemDef it) {
        if (it == null) {
            return false;
        }
        if (it.evolveAfter != null || it.goldEach != null || it.stacksFrom != null && !it.stacksFrom.isEmpty()) {
            return true;
        }
        for (Model.StatLine l : it.stats) {
            if (l.heldEvery != null || l.perMinute != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * When each held item whose purchase minute matters was bought, as the build's own timeline holds it at
     * {@code minute} (a kept component's purchase included), else {@code minute}. Null when none matters.
     */
    private static Map<Long, Double> acquiredAt(Build build, List<Long> items, double minute, ReferenceData ref,
                                                java.util.function.DoubleFunction<Model.MinutePoint> own) {
        Map<Long, Double> out = null;
        for (Long id : items) {
            if (timed(ref.items.get(id))) {
                if (out == null) {
                    out = new LinkedHashMap<>();
                }
                out.put(id, minute);
            }
        }
        if (out == null || build.steps == null || build.steps.isEmpty() || build.goldPerMin <= 0) {
            return out;
        }
        Model.MinutePoint at = own.apply(minute);
        if (at != null) {
            for (Model.ItemContribution c : at.contributions) {
                if (!c.rune && out.containsKey(c.itemId)) {
                    out.put(c.itemId, c.acquired);
                }
            }
        }
        return out;
    }

    /** The unit as the build plays it: the ragdoll takes the build's typed stats (blank = 0), any other is as found. */
    public static UnitProfile unitOf(UnitProfile found, Build build) {
        if (found != null && RAGDOLL.equals(found.code)) {
            found.stats.clear();
            for (String stat : Stats.UNIT_STATS) {
                RagdollStat s = build.ragdollStats == null ? null : build.ragdollStats.get(stat);
                double base = s == null || s.base == null ? 0 : s.base;
                double growth = s == null || s.growth == null ? 0 : s.growth;
                found.stats.put(stat, new StatGrowth(base, growth));
            }
        }
        return found;
    }

    /** Engine input of a build: unit, gold / XP, purchases and moments, runes and champion effects. */
    public EngineInput input(Build build, UnitProfile unit) {
        EngineInput in = new EngineInput();
        in.sellRate = shopRules.sellRate;
        in.bootSwapCredit = shopRules.bootSwapCredit;
        in.bootSwapGivesBack = shopRules.bootSwapGivesBack;
        in.shopRules = shopRules.check;
        in.unit = unit;
        in.goldPerMin = build.goldPerMin;
        in.xpPerMin = build.xpPerMin;
        in.objectives = objectives(build.objectives);
        in.objectiveRules = objectiveRules;
        in.assumeHalfItems = build.assumeHalfItems;
        in.assumeSmallItems = build.assumeSmallItems;
        in.matchEnd = build.matchEnd;
        if (build.steps != null) {
            for (int p = 0; p < build.steps.size(); p++) {
                BuildData.Step s = build.steps.get(p);
                if (s.moment()) {
                    in.moments.add(new Model.Moment(p, s.atMinute, s.afterMinutes));
                } else if (s.itemId != null) {
                    in.itemIds.add(s.itemId);
                    in.conditional.add(s.includeConditional);
                    in.positions.add(p);
                    in.sells.add(s.sell());
                    in.sellWhen.add(s.sell() ? s.sellWhen : null);
                    in.assume.add(s.assume);
                }
            }
        }
        if (build.runePage != null) {
            long id = -1;
            boolean ranged = ranged(in.unit.code);
            for (String name : build.runePage.chosen()) {
                Integer opt = build.runePage.options == null ? null : build.runePage.options.get(name);
                if (runes.find(name).map(r -> r.option != null && r.option.periods != null).orElse(false)) {
                    opt = null;   // an option by the minute (Inabalável): the build's steps or the rune's defaults
                }
                List<double[]> periods = new ArrayList<>();
                if (build.runePage.rates != null && build.runePage.rates.get(name) != null) {
                    for (BuildData.RatePeriod p : build.runePage.rates.get(name)) {
                        periods.add(new double[] {p.start, p.perMinute});
                    }
                }
                if (build.runePage.gold != null && build.runePage.gold.get(name) != null) {
                    for (BuildData.GoldEvent g : build.runePage.gold.get(name)) {
                        in.extraGold.add(new double[] {g.minute, g.gold});
                    }
                }
                List<double[]> steps = null;
                if (build.runePage.optionSteps != null && build.runePage.optionSteps.get(name) != null) {
                    steps = new ArrayList<>();
                    for (BuildData.OptionStep s : build.runePage.optionSteps.get(name)) {
                        steps.add(new double[] {s.start, s.value, s.gap == null ? Double.NaN : s.gap});
                    }
                }
                runes.toItem(name, opt, id--, periods, steps, ranged).ifPresent(item -> {
                    in.runes.add(item);
                    in.runeConditional.add(build.runePage.conditional == null
                            || !Boolean.FALSE.equals(build.runePage.conditional.get(name)));
                });
            }
        }
        addChampionEffects(build, in);
        in.ultCooldowns = ultCooldowns(build, in.unit.code);
        return in;
    }

    /** Items with modeled effects get the lines the build switched on (with its options and stack rates). */
    public void applyItemEffects(Build build, ReferenceData ref) {
        BuildData.ItemSetup setup = build.itemSetup != null ? build.itemSetup : new BuildData.ItemSetup();
        Map<String, List<double[]>> rates = periods(setup.rates);
        List<Object> choices = choices(setup, rates);
        Model.ItemDef[] shop = ref.items.values().toArray(new Model.ItemDef[0]);
        Applied known = applied.get(choices);
        if (known == null || !known.of(shop)) {
            ref.items.replaceAll((id, item) -> itemEffects.apply(item, setup.options, setup.conditional, rates));
            itemEffects.timing(ref.items);
            if (applied.size() >= APPLIED_MAX) {
                applied.clear();
            }
            applied.put(choices, new Applied(shop, ref.items));
            return;
        }
        ref.items.putAll(known.items);
    }

    /**
     * The shop with a build's choices applied, kept: the same few choices come back at every minute, trigger and fight.
     * What is kept is only read (the same instances the timelines already share), and it only serves the very items it
     * was made from.
     */
    private static final class Applied {
        private final Model.ItemDef[] shop;
        private final Map<Long, Model.ItemDef> items;

        Applied(Model.ItemDef[] shop, Map<Long, Model.ItemDef> items) {
            this.shop = shop;
            this.items = new LinkedHashMap<>(items);
        }

        boolean of(Model.ItemDef[] now) {
            if (now.length != shop.length) {
                return false;
            }
            for (int i = 0; i < now.length; i++) {
                if (now[i] != shop[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final int APPLIED_MAX = 256;
    private final Map<List<Object>, Applied> applied = new java.util.concurrent.ConcurrentHashMap<>();

    /** A copy of the choices that decide the items' lines, comparable by value. */
    private static List<Object> choices(BuildData.ItemSetup setup, Map<String, List<double[]>> rates) {
        Map<String, List<List<Double>>> by = new LinkedHashMap<>();
        rates.forEach((name, list) -> {
            List<List<Double>> periods = new ArrayList<>();
            for (double[] p : list) {
                periods.add(List.of(p[0], p[1]));
            }
            by.put(name, periods);
        });
        return java.util.Arrays.asList(setup.options == null ? null : new LinkedHashMap<>(setup.options),
                setup.conditional == null ? null : new LinkedHashMap<>(setup.conditional), by);
    }

    private static Map<String, List<double[]>> periods(Map<String, List<BuildData.RatePeriod>> raw) {
        Map<String, List<double[]>> rates = new LinkedHashMap<>();
        if (raw != null) {
            raw.forEach((name, list) -> {
                List<double[]> periods = new ArrayList<>();
                if (list != null) {
                    for (BuildData.RatePeriod p : list) {
                        periods.add(new double[] {p.start, p.perMinute});
                    }
                }
                rates.put(name, periods);
            });
        }
        return rates;
    }

    /**
     * The champion's modeled passive / abilities, held from the start like the runes (ids after the runes'), with the
     * build's skill order, options, conditional choices and stack rates.
     */
    private void addChampionEffects(Build build, EngineInput in) {
        BuildData.ChampionSetup setup = build.championSetup != null ? build.championSetup : new BuildData.ChampionSetup();
        Map<String, List<double[]>> rates = periods(setup.rates);
        long firstId = -1 - in.runes.size();
        for (ChampionBook.EffectItem e : champions.toItems(in.unit.code, setup.skillOrder, setup.skillLevels,
                setup.options, setup.conditional, rates, firstId)) {
            in.runes.add(e.item);
            in.runeConditional.add(e.conditional);
        }
    }

    /** Whether the champion attacks from range (its sheet's {@code alcance_ataque} above 300; unknown = melee). */
    public boolean ranged(String code) {
        Object range = champions.find(code).map(c -> c.get("alcance_ataque")).orElse(null);
        return range instanceof Number && ((Number) range).doubleValue() > 300;
    }

    /**
     * The ultimate's base cooldown at each level 1..15 by the build's skill order (0 before it is learned), from the
     * champion's sheet (its fourth ability, "Tempo de Recarga" by rank, else its "recarga"); null when not known.
     */
    @SuppressWarnings("unchecked")
    public List<Double> ultCooldowns(Build build, String code) {
        Map<String, Object> champion = champions.find(code).orElse(null);
        List<Map<String, Object>> abilities = champion == null ? null
                : (List<Map<String, Object>>) champion.get("habilidades");
        if (abilities == null || abilities.size() < 4) {
            return null;
        }
        Map<String, Object> r = abilities.get(3);
        Map<String, Object> ranks = (Map<String, Object>) r.get("niveis");
        List<Double> byRank = new ArrayList<>();
        if (ranks != null && ranks.get("Tempo de Recarga") instanceof List) {
            for (Object x : (List<Object>) ranks.get("Tempo de Recarga")) {
                if (x instanceof Number) {
                    byRank.add(((Number) x).doubleValue());
                }
            }
        }
        if (byRank.isEmpty() && r.get("recarga") instanceof Number) {
            byRank.add(((Number) r.get("recarga")).doubleValue());
        }
        if (byRank.isEmpty()) {
            return null;
        }
        BuildData.ChampionSetup setup = build.championSetup != null ? build.championSetup : new BuildData.ChampionSetup();
        List<Double> out = new ArrayList<>();
        for (int level = 1; level <= 15; level++) {
            int rank = ChampionBook.ranks(setup.skillOrder, setup.skillLevels, level)[3];
            out.add(rank <= 0 ? 0.0 : byRank.get(Math.min(byRank.size(), rank) - 1));
        }
        return out;
    }

    /** Rodada 21: the planner's objectives (the selector's, sent with the build) in the engine's terms; null = none. */
    public static ObjectiveRules.Objectives objectives(com.ornnplanner.arena.ArenaModel.ObjectiveBuffs b) {
        if (b == null) {
            return null;
        }
        ObjectiveRules.Objectives o = new ObjectiveRules.Objectives();
        if (b.dragons != null) {
            o.dragons.putAll(b.dragons);
        }
        o.soul = b.soul;
        o.elder = b.elder;
        o.baron = b.baron;
        o.erosion = Math.max(0, b.erosion);
        return o.any() ? o : null;
    }
}
