package com.ornnplanner.nucleo;

import com.ornnplanner.arena.rift.RiftRules;
import com.ornnplanner.engine.BuildData.Build;
import com.ornnplanner.engine.BuildTimeline;
import com.ornnplanner.engine.Model.ForgeTier;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.ReferenceData;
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
 * Rodada 38: the planner in the browser. Built once from the data the app reads from its seeds and its database (the
 * box exports the same tree), it gives a saved build's timeline with the app's own code ({@link BuildTimeline}).
 *
 * <p>The tree: the seeds as their YAML trees ({@code runas}, {@code feiticos}, {@code precos}, {@code campeoes},
 * {@code efeitos_itens}, {@code regras_loja}, {@code kits}, {@code lentidao}, {@code objetivos}), the champions'
 * portraits ({@code retratos}: name -> file), and the reference data as the app's types ({@code itens}: the shop's
 * items, {@code forja}: the Living Forge's tiers, {@code xp}: level -> XP, {@code precos_status}: gold per point,
 * {@code itens_base}: the gold-price base items, {@code unidades}: unit code -> profile).
 */
public final class Planejador implements com.ornnplanner.engine.BuildPlanner {

    private final BuildTimeline timeline;
    private final RuneBook runes;
    private final ChampionBook champions;
    private final ItemEffectBook itemEffects;
    private final List<Object> items;
    private final List<Object> forge;
    private final Map<String, Object> xp;
    private final Map<String, Object> statPrices;
    private final List<Object> baseItems;
    private final Map<String, Object> units;
    private final Map<String, Object> tree;

    @SuppressWarnings("unchecked")
    private Planejador(Map<String, Object> m) {
        Map<String, Object> prices = (Map<String, Object>) m.get("precos");
        runes = new RuneBook((Map<String, Object>) m.get("runas"), (Map<String, Object>) m.get("feiticos"), prices);
        champions = new ChampionBook((Map<String, Object>) m.get("campeoes"), prices, (Map<String, String>) (Map<String, ?>) m.get("retratos"));
        itemEffects = new ItemEffectBook((Map<String, Object>) m.get("efeitos_itens"), prices);
        timeline = new BuildTimeline(runes, champions, itemEffects,
                new ShopRulesBook((Map<String, Object>) m.get("regras_loja")),
                new SlowBook((Map<String, Object>) m.get("kits"), (Map<String, Object>) m.get("lentidao")),
                new RiftRules((Map<String, Object>) m.get("objetivos")).map("objetivos"));
        items = (List<Object>) m.get("itens");
        forge = (List<Object>) m.getOrDefault("forja", List.of());
        xp = (Map<String, Object>) m.get("xp");
        statPrices = (Map<String, Object>) m.get("precos_status");
        baseItems = (List<Object>) m.getOrDefault("itens_base", List.of());
        units = (Map<String, Object>) m.get("unidades");
        tree = m;
    }

    /** A seed of the tree as read (kits, planos, mapa_rift, objetivos...), or null. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> seed(String key) {
        Object o = tree.get(key);
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    /** The XP a level starts at, or null. */
    public Double xpAt(int level) {
        Object v = xp.get(String.valueOf(level));
        return v == null ? null : ((Number) v).doubleValue();
    }

    /** The planner from its data tree (see the class). */
    @SuppressWarnings("unchecked")
    public static Planejador of(Object tree) {
        return new Planejador((Map<String, Object>) tree);
    }

    /** A saved build (as the app's JSON) -> its timeline (as the app's JSON). */
    public Map<String, Object> timeline(Object buildTree) {
        return PlannerCodec.encModelTimelineResult(calculate(PlannerCodec.decBuildDataBuild(buildTree)));
    }

    /** The build's timeline, as {@code PlannerService.calculate} gives it. */
    @Override
    public TimelineResult calculate(Build build) {
        // fresh copies every time: the build's effects go into the items, the ragdoll's stats into its unit
        return timeline.calculate(build, reference(), unit(build));
    }

    /** The build's champion holding some items at a level and minute, as {@code PlannerService.snapshot}. */
    @Override
    public com.ornnplanner.engine.Model.MinutePoint snapshot(Build build, List<Long> items, int level, double minute,
                                                             Map<Long, ItemDef> extra,
                                                             Map<Long, com.ornnplanner.engine.Model.ItemEdit> edits) {
        return timeline.snapshot(build, reference(), unit(build), items, level, minute, extra, edits,
                at -> timeline.pointAt(build, reference(), unit(build), at));
    }

    @Override
    public Map<Long, ItemDef> shopItems() {
        return reference().items;
    }

    @Override
    public Double evolveAfter(String name) {
        return itemEffects.evolutions().get(name);
    }

    /** The books the timeline reads (the fight's assembly reads them too). */
    public BuildTimeline timeline() {
        return timeline;
    }

    public RuneBook runes() {
        return runes;
    }

    public ChampionBook champions() {
        return champions;
    }

    public ItemEffectBook itemEffects() {
        return itemEffects;
    }

    private UnitProfile unit(Build build) {
        String code = build.unitCode == null ? BuildTimeline.ORNN : build.unitCode;
        Object unit = units.get(code);
        if (unit == null) {
            throw new IllegalArgumentException("Unidade desconhecida: " + code);
        }
        return BuildTimeline.unitOf(PlannerCodec.decModelUnitProfile(unit), build);
    }

    private ReferenceData reference() {
        ReferenceData r = new ReferenceData();
        for (Object o : items) {
            ItemDef it = PlannerCodec.decModelItemDef(o);
            r.items.put(it.id, it);
        }
        for (Object o : forge) {
            ForgeTier t = PlannerCodec.decModelForgeTier(o);
            r.forgeTiers.add(t);
        }
        xp.forEach((level, v) -> r.xpTable.put(Integer.parseInt(level), ((Number) v).doubleValue()));
        statPrices.forEach((stat, v) -> r.statPrices.put(stat, ((Number) v).doubleValue()));
        for (Object o : baseItems) {
            r.baseItemNames.add(String.valueOf(o));
        }
        return r;
    }

    /** The data tree of a planner, written from the app's own objects (the export and the parity test). */
    public static Map<String, Object> tree(Map<String, Object> seeds, ReferenceData ref, Map<String, UnitProfile> units) {
        Map<String, Object> m = new LinkedHashMap<>(seeds);
        List<Object> items = new ArrayList<>();
        ref.items.values().forEach(i -> items.add(PlannerCodec.encModelItemDef(i)));
        m.put("itens", items);
        List<Object> forge = new ArrayList<>();
        ref.forgeTiers.forEach(t -> forge.add(PlannerCodec.encModelForgeTier(t)));
        m.put("forja", forge);
        Map<String, Object> xp = new LinkedHashMap<>();
        ref.xpTable.forEach((level, v) -> xp.put(String.valueOf(level), v));
        m.put("xp", xp);
        m.put("precos_status", new LinkedHashMap<String, Object>(ref.statPrices));
        m.put("itens_base", new ArrayList<Object>(ref.baseItemNames));
        Map<String, Object> u = new LinkedHashMap<>();
        units.forEach((code, p) -> u.put(code, PlannerCodec.encModelUnitProfile(p)));
        m.put("unidades", u);
        return m;
    }
}
