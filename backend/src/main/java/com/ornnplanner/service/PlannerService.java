package com.ornnplanner.service;

import com.ornnplanner.engine.GoldPricing;
import com.ornnplanner.engine.GoldPricing.PriceTable;
import com.ornnplanner.engine.GoldPricing.StatDef;
import com.ornnplanner.engine.Model.EngineInput;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.ReferenceData;
import com.ornnplanner.engine.Model.StatGrowth;
import com.ornnplanner.engine.Model.TimelineResult;
import com.ornnplanner.engine.Model.UnitProfile;
import com.ornnplanner.engine.Stats;
import com.ornnplanner.engine.TimelineEngine;
import com.ornnplanner.repo.BuildRepository.Build;
import com.ornnplanner.repo.BuildRepository.RagdollStat;
import com.ornnplanner.repo.CatalogRepository;
import com.ornnplanner.repo.ReferenceRepository;
import com.ornnplanner.seed.ReferenceSeeder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class PlannerService {

    public static class ItemView extends ItemDef {
        public double staticPct;
        public String staticFormula;
        /** Passives / actives modeled as stats (efeitos_itens), switched on or off per build. */
        public List<com.ornnplanner.seed.EffectSpec.Effect> effects = new ArrayList<>();
    }

    private final CatalogRepository catalog;
    private final ReferenceRepository reference;
    private final com.ornnplanner.seed.RuneCatalog runes;
    private final com.ornnplanner.seed.ChampionCatalog champions;
    private final com.ornnplanner.seed.ItemEffectCatalog itemEffects;
    private final com.ornnplanner.seed.ShopRules shopRules;

    private final SlowEstimator slows;
    /** Rodada 21: the "objetivos" section of objetivos_<patch>.yml (the drakes, souls, Elder, Hand of Baron). */
    private final Map<String, Object> objectiveRules;

    public PlannerService(CatalogRepository catalog, ReferenceRepository reference,
                          com.ornnplanner.seed.RuneCatalog runes, com.ornnplanner.seed.ChampionCatalog champions,
                          com.ornnplanner.seed.ItemEffectCatalog itemEffects, com.ornnplanner.seed.ShopRules shopRules,
                          SlowEstimator slows,
                          @org.springframework.beans.factory.annotation.Value("${planner.seed.objectives:classpath:seed/objetivos_7_3d.yml}")
                          org.springframework.core.io.Resource objectivesFile) {
        this.slows = slows;
        this.objectiveRules = new com.ornnplanner.arena.rift.RiftRules(com.ornnplanner.seed.SeedYaml.load(objectivesFile)).map("objetivos");
        this.shopRules = shopRules;
        this.catalog = catalog;
        this.reference = reference;
        this.runes = runes;
        this.champions = champions;
        this.itemEffects = itemEffects;
    }

    /** The shop's rules on when items can be bought (one check for every build assembly). */
    public com.ornnplanner.engine.ShopRuleCheck shopRuleCheck() {
        return shopRules.check;
    }

    /** The last reference data read and the writes it saw: reads are many, writes come from the Admin screen. */
    private volatile ReferenceData cachedRef;
    private volatile long cachedRefAt = -1;

    /**
     * The reference data, read once per change of the catalog. Items are shared (nothing writes to an ItemDef: item
     * effects make a copy); the maps are each caller's own, since a run may add to them.
     */
    /**
     * The items whose purchase minute changes what they give (Rodada 13: stacks by time held or per minute, an evolution
     * by time), with the build's item choices.
     */
    public java.util.Set<Long> timedItems(Build build) {
        ReferenceData ref = referenceData();
        applyItemEffects(build, ref);
        java.util.Set<Long> out = new java.util.TreeSet<>();
        ref.items.values().forEach(i -> {
            if (timed(i)) {
                out.add(i.id);
            }
        });
        return out;
    }

    /**
     * The support items (Rodada 13): the starting items of the shop (preparacao: Escudo Relicário, Foice Espectral) and
     * their evolved forms. One per build, bought first, and only in a support build.
     */
    public java.util.Set<Long> supportItems() {
        Map<Long, ItemDef> items = referenceData().items;
        java.util.Set<String> starters = new java.util.HashSet<>();
        items.values().forEach(i -> {
            if ("preparacao".equals(i.section)) {
                starters.add(i.name);
            }
        });
        java.util.Set<Long> out = new java.util.TreeSet<>();
        items.values().forEach(i -> {
            if ("preparacao".equals(i.section) || "evolucao".equals(i.section) && i.group != null && starters.contains(i.group)) {
                out.add(i.id);
            }
        });
        return out;
    }

    /** Minutes after the purchase an evolved form is reached (Rodada 13), null when it is itself from the purchase. */
    public Double evolveAfter(String name) {
        return itemEffects.evolutions().get(name);
    }

    public ReferenceData referenceData() {
        long at = catalog.generation() + reference.generation();
        ReferenceData c = cachedRef;
        if (c == null || cachedRefAt != at) {
            c = readReferenceData();
            cachedRef = c;
            cachedRefAt = at;
        }
        ReferenceData r = new ReferenceData();
        r.items = new java.util.LinkedHashMap<>(c.items);
        r.forgeTiers = new ArrayList<>(c.forgeTiers);
        r.xpTable = new java.util.TreeMap<>(c.xpTable);
        r.statPrices = new java.util.LinkedHashMap<>(c.statPrices);
        r.baseItemNames = new java.util.HashSet<>(c.baseItemNames);
        return r;
    }

    /**
     * The build with {@code itemId} in the purchase at {@code slot}, or as a new purchase: right after {@code atMinute},
     * or after the last one. The one swap of the item comparisons: the timeline and the shop's rules are the caller's
     * next step (the quick comparison and the effectiveness candidates only differ in what they measure then).
     */
    public Build withItem(Build build, Integer slot, Long itemId, Double atMinute) {
        Build b = SWAP_JSON.convertValue(build, Build.class);
        b.name = build.name;
        if (b.steps == null) {
            b.steps = new ArrayList<>();
        }
        if (itemId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha um item.");
        }
        if (slot == null) {
            b.steps.add(insertPosition(build, atMinute), new com.ornnplanner.repo.BuildRepository.Step(itemId, true));
            return b;
        }
        if (slot < 0 || slot >= b.steps.size() || b.steps.get(slot).moment() || b.steps.get(slot).sell()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha uma compra da build.");
        }
        b.steps.get(slot).itemId = itemId;
        return b;
    }

    /** Where a new purchase goes: before the first purchase after {@code atMinute}, or at the end. */
    public int insertPosition(Build build, Double atMinute) {
        int end = build.steps == null ? 0 : build.steps.size();
        if (atMinute == null) {
            return end;
        }
        for (com.ornnplanner.engine.Model.TimelineStep s : calculate(build).steps) {
            if (!s.implied && s.minute > atMinute + 1e-9) {
                return s.buildIndex;
            }
        }
        return end;
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper SWAP_JSON = new com.fasterxml.jackson.databind.ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private ReferenceData readReferenceData() {
        ReferenceData r = new ReferenceData();
        r.items = catalog.findAllItems();
        r.forgeTiers = reference.findForgeTiers();
        r.xpTable = reference.findXpTable();
        List<StatDef> defs = catalog.findStatDefs();
        r.statPrices = GoldPricing.computePrices(defs, r.items.values()).asMap();
        r.baseItemNames = GoldPricing.baseItemNames(defs);
        return r;
    }

    public PriceTable priceTable() {
        return GoldPricing.computePrices(catalog.findStatDefs(), catalog.findAllItems().values());
    }

    public TimelineResult calculate(Build build) {
        ReferenceData ref = referenceData();
        applyItemEffects(build, ref);
        EngineInput in = input(build);
        TimelineResult result = new TimelineEngine(ref).run(in);
        if (!ReferenceSeeder.RAGDOLL.equals(in.unit.code)) {
            slows.apply(build, in.unit.name, ranged(in.unit.code), result.series);
        }
        if (ReferenceSeeder.RAGDOLL.equals(in.unit.code)) {
            boolean anyFilled = build.ragdollStats != null && build.ragdollStats.values().stream()
                    .anyMatch(s -> s != null && (s.base != null || s.growth != null));
            if (!anyFilled) {
                result.warnings.add(0, "Boneco de pano sem status definidos: todos os campos em branco contam como 0.");
            }
        }
        return result;
    }

    /**
     * Relevance report of a build at a game minute (the series point at or right before it), with the sources in
     * {@code sources} passed on to the items they scale with (see {@link TimelineEngine#relevance}).
     */
    public com.ornnplanner.engine.Model.Relevance relevance(Build build, double minute, List<String> sources) {
        TimelineResult r = calculate(build);
        if (r.series.isEmpty()) {
            return new com.ornnplanner.engine.Model.Relevance();
        }
        com.ornnplanner.engine.Model.MinutePoint best = r.series.get(0);
        for (com.ornnplanner.engine.Model.MinutePoint p : r.series) {
            if (p.minute <= minute + 1e-9) {
                best = p;
            }
        }
        return TimelineEngine.relevance(best, sources == null ? List.of() : sources, r.statPrices);
    }

    /**
     * Stats of the build's champion holding {@code items} at a level and game minute, whatever the purchases and the
     * gold (same runes, champion effects and choices): every item is bought at once and the XP gives the level.
     */
    public com.ornnplanner.engine.Model.MinutePoint snapshot(Build build, List<Long> items, int level, double minute) {
        return snapshot(build, items, level, minute, Map.of());
    }

    /**
     * The same, with synthetic items that are not in the shop ({@code extra}, by their own ids: an item with only its
     * flat stats, or the same gold in pure stats), held like any item (the Living Forge and the % passives read them).
     */
    public com.ornnplanner.engine.Model.MinutePoint snapshot(Build build, List<Long> items, int level, double minute,
                                                             Map<Long, ItemDef> extra) {
        return snapshot(build, items, level, minute, extra, Map.of());
    }

    /** The same, with items held differently ({@code edits}: passives off, flat stats on top). */
    public com.ornnplanner.engine.Model.MinutePoint snapshot(Build build, List<Long> items, int level, double minute,
                                                             Map<Long, ItemDef> extra,
                                                             Map<Long, com.ornnplanner.engine.Model.ItemEdit> edits) {
        ReferenceData ref = referenceData();
        if (extra != null) {
            ref.items.putAll(extra);
        }
        applyItemEffects(build, ref);
        if (edits != null) {
            edits.forEach((id, e) -> {
                ItemDef it = ref.items.get(id);
                if (it != null) {
                    List<com.ornnplanner.engine.Model.StatLine> lines = new ArrayList<>();
                    for (com.ornnplanner.engine.Model.StatLine l : it.stats) {
                        if (l.passive == null || !e.off.contains(l.passive)) {
                            lines.add(l);
                        }
                    }
                    e.extra.forEach((stat, v) -> lines.add(com.ornnplanner.engine.Model.StatLine.flat(stat, v)));
                    ref.items.put(id, it.withStats(lines));
                }
            });
        }
        EngineInput in = input(build);
        double t = Math.max(minute, 0.01);
        in.itemIds = new ArrayList<>(items);
        in.conditional = new ArrayList<>();
        for (Long id : items) {
            Boolean cond = null;
            for (com.ornnplanner.repo.BuildRepository.Step s : build.steps == null ? List.<com.ornnplanner.repo.BuildRepository.Step>of() : build.steps) {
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
        in.shopRules = com.ornnplanner.engine.ShopRuleCheck.NONE;   // a hypothetical inventory: held as given
        in.acquiredAt = acquiredAt(build, items, t, ref);
        double from = ref.xpTable.getOrDefault(level, 0.0);
        Double to = ref.xpTable.get(level + 1);
        in.xpPerMin = (to == null ? from + 1 : (from + to) / 2) / t;
        in.matchEnd = t;
        TimelineResult r = new TimelineEngine(ref).run(in);
        com.ornnplanner.engine.Model.MinutePoint best = r.series.get(0);
        for (com.ornnplanner.engine.Model.MinutePoint p : r.series) {
            if (p.minute <= t + 1e-9) {
                best = p;
            }
        }
        return best;
    }

    /** Whether when an item was bought changes what it gives (Rodada 13): stacks by time held or per minute, an evolution by time, kept stacks. */
    public static boolean timed(ItemDef it) {
        return it != null && (it.evolveAfter != null || it.goldEach != null || it.stacksFrom != null && !it.stacksFrom.isEmpty()
                || it.stats.stream().anyMatch(l -> l.heldEvery != null || l.perMinute != null));
    }

    /**
     * When each held item whose purchase minute matters (Rodada 13) was bought, as the build's own timeline holds it at
     * {@code minute} (a kept component's purchase included), else {@code minute} (an item put in now has no stacks yet).
     * Null when none matters.
     */
    private Map<Long, Double> acquiredAt(Build build, List<Long> items, double minute, ReferenceData ref) {
        Map<Long, Double> out = null;
        for (Long id : items) {
            if (timed(ref.items.get(id))) {
                if (out == null) {
                    out = new java.util.HashMap<>();
                }
                out.put(id, minute);
            }
        }
        if (out == null || build.steps == null || build.steps.isEmpty() || build.goldPerMin <= 0) {
            return out;
        }
        com.ornnplanner.engine.Model.MinutePoint at = null;
        for (com.ornnplanner.engine.Model.MinutePoint p : calculate(build).series) {
            if (p.minute <= minute + 1e-9) {
                at = p;
            }
        }
        if (at != null) {
            for (com.ornnplanner.engine.Model.ItemContribution c : at.contributions) {
                if (!c.rune && out.containsKey(c.itemId)) {
                    out.put(c.itemId, c.acquired);
                }
            }
        }
        return out;
    }

    /** Engine input of a build: unit, gold / XP, purchases and moments, runes and champion effects. */
    /** Rodada 21: the planner's objectives (the selector's, sent with the build) in the engine's terms; null = none. */
    static com.ornnplanner.engine.ObjectiveRules.Objectives objectives(com.ornnplanner.arena.ArenaModel.ObjectiveBuffs b) {
        if (b == null) {
            return null;
        }
        com.ornnplanner.engine.ObjectiveRules.Objectives o = new com.ornnplanner.engine.ObjectiveRules.Objectives();
        if (b.dragons != null) {
            o.dragons.putAll(b.dragons);
        }
        o.soul = b.soul;
        o.elder = b.elder;
        o.baron = b.baron;
        o.erosion = Math.max(0, b.erosion);
        return o.any() ? o : null;
    }

    /** The objectives' rules (the "objetivos" section of the seed), for who mirrors them. */
    public Map<String, Object> objectiveRules() {
        return objectiveRules;
    }

    private EngineInput input(Build build) {
        EngineInput in = new EngineInput();
        in.sellRate = shopRules.sellRate;
        in.bootSwapCredit = shopRules.bootSwapCredit;
        in.bootSwapGivesBack = shopRules.bootSwapGivesBack;
        in.shopRules = shopRules.check;
        in.unit = resolveUnit(build);
        in.goldPerMin = build.goldPerMin;
        in.xpPerMin = build.xpPerMin;
        in.objectives = objectives(build.objectives);
        in.objectiveRules = objectiveRules;
        in.assumeHalfItems = build.assumeHalfItems;
        in.assumeSmallItems = build.assumeSmallItems;
        in.matchEnd = build.matchEnd;
        if (build.steps != null) {
            for (int p = 0; p < build.steps.size(); p++) {
                com.ornnplanner.repo.BuildRepository.Step s = build.steps.get(p);
                if (s.moment()) {
                    in.moments.add(new com.ornnplanner.engine.Model.Moment(p, s.atMinute, s.afterMinutes));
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
                List<double[]> periods = new java.util.ArrayList<>();
                if (build.runePage.rates != null && build.runePage.rates.get(name) != null) {
                    for (com.ornnplanner.repo.BuildRepository.RatePeriod p : build.runePage.rates.get(name)) {
                        periods.add(new double[] {p.start, p.perMinute});
                    }
                }
                if (build.runePage.gold != null && build.runePage.gold.get(name) != null) {
                    for (com.ornnplanner.repo.BuildRepository.GoldEvent g : build.runePage.gold.get(name)) {
                        in.extraGold.add(new double[] {g.minute, g.gold});
                    }
                }
                List<double[]> steps = null;
                if (build.runePage.optionSteps != null && build.runePage.optionSteps.get(name) != null) {
                    steps = new java.util.ArrayList<>();
                    for (com.ornnplanner.repo.BuildRepository.OptionStep s : build.runePage.optionSteps.get(name)) {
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
    private void applyItemEffects(Build build, ReferenceData ref) {
        com.ornnplanner.repo.BuildRepository.ItemSetup setup = build.itemSetup != null ? build.itemSetup
                : new com.ornnplanner.repo.BuildRepository.ItemSetup();
        Map<String, List<double[]>> rates = periods(setup.rates);
        ref.items.replaceAll((id, item) -> itemEffects.apply(item, setup.options, setup.conditional, rates));
        itemEffects.timing(ref.items);
    }

    private static Map<String, List<double[]>> periods(Map<String, List<com.ornnplanner.repo.BuildRepository.RatePeriod>> raw) {
        Map<String, List<double[]>> rates = new java.util.LinkedHashMap<>();
        if (raw != null) {
            raw.forEach((name, list) -> {
                List<double[]> periods = new ArrayList<>();
                if (list != null) {
                    for (com.ornnplanner.repo.BuildRepository.RatePeriod p : list) {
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
        com.ornnplanner.repo.BuildRepository.ChampionSetup setup = build.championSetup != null ? build.championSetup
                : new com.ornnplanner.repo.BuildRepository.ChampionSetup();
        Map<String, List<double[]>> rates = periods(setup.rates);
        long firstId = -1 - in.runes.size();
        for (com.ornnplanner.seed.ChampionCatalog.EffectItem e : champions.toItems(in.unit.code, setup.skillOrder,
                setup.skillLevels, setup.options, setup.conditional, rates, firstId)) {
            in.runes.add(e.item);
            in.runeConditional.add(e.conditional);
        }
    }

    /** Whether the champion attacks from range (its sheet's {@code alcance_ataque} above 300; unknown = melee). */
    private boolean ranged(String code) {
        Object range = champions.find(code).map(c -> c.get("alcance_ataque")).orElse(null);
        return range instanceof Number && ((Number) range).doubleValue() > 300;
    }

    /**
     * The ultimate's base cooldown at each level 1..15 by the build's skill order (0 before it is learned), from the
     * champion's sheet (its fourth ability, "Tempo de Recarga" by rank, else its "recarga"); null when not known.
     */
    @SuppressWarnings("unchecked")
    private List<Double> ultCooldowns(Build build, String code) {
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
        com.ornnplanner.repo.BuildRepository.ChampionSetup setup = build.championSetup != null ? build.championSetup
                : new com.ornnplanner.repo.BuildRepository.ChampionSetup();
        List<Double> out = new ArrayList<>();
        for (int level = 1; level <= 15; level++) {
            int rank = com.ornnplanner.seed.ChampionCatalog.ranks(setup.skillOrder, setup.skillLevels, level)[3];
            out.add(rank <= 0 ? 0.0 : byRank.get(Math.min(byRank.size(), rank) - 1));
        }
        return out;
    }

    private UnitProfile resolveUnit(Build build) {
        String code = build.unitCode == null ? ReferenceSeeder.ORNN : build.unitCode;
        UnitProfile unit = reference.findUnit(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unidade desconhecida: " + code));
        if (ReferenceSeeder.RAGDOLL.equals(code)) {
            unit.stats.clear();
            for (String stat : Stats.UNIT_STATS) {
                RagdollStat s = build.ragdollStats == null ? null : build.ragdollStats.get(stat);
                double base = s == null || s.base == null ? 0 : s.base;
                double growth = s == null || s.growth == null ? 0 : s.growth;
                unit.stats.put(stat, new StatGrowth(base, growth));
            }
        }
        return unit;
    }

    /** Whole catalog with the static (reference site) efficiency of each item. */
    public List<ItemView> itemViews() {
        ReferenceData ref = referenceData();
        List<ItemView> views = new ArrayList<>();
        for (ItemDef i : ref.items.values()) {
            ItemView v = new ItemView();
            v.id = i.id;
            v.name = i.name;
            v.cost = i.cost;
            v.category = i.category;
            v.image = i.image;
            v.sourcePatch = i.sourcePatch;
            v.edited = i.edited;
            v.section = i.section;
            v.tabs = i.tabs;
            v.active = i.active;
            v.marker = i.marker;
            v.summary = i.summary;
            v.group = i.group;
            v.capture = i.capture;
            v.passives = i.passives;
            v.stats = i.stats;
            v.components = i.components;
            v.exclusiveGroups = i.exclusiveGroups;
            GoldPricing.StaticResult st = GoldPricing.staticEfficiency(i, ref.statPrices, ref.baseItemNames);
            v.staticPct = st.pct;
            v.staticFormula = st.formula;
            v.effects = itemEffects.effects(i.name);
            views.add(v);
        }
        return views;
    }
}
