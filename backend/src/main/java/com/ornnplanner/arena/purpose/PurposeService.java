package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.BuildDeltaService;
import com.ornnplanner.arena.fight.BuildArchetypes;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.engine.Model;
import com.ornnplanner.learn.LearnService;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 22, part 1: the purposes of a champion and the coherence of a build with them, over the live catalog. The
 * champion comes from its profile (ChampionProfiles), the archetypes of its saved and meta builds add purposes, and so
 * do the purposes the data found it in (Rodada 21.b, when learned). The synergy between items is the "swap and
 * recalculate the whole build" of Rodada 8: what the other items and runes lose without the item.
 */
@Service
public class PurposeService {

    private final PurposeModel model;
    private final PlannerService planner;
    private final ChampionProfiles profiles;
    private final CombatCatalog combat;
    private final BuildArchetypes archetypes;
    private final BuildRepository builds;
    private final DiscoveryRepository discovery;
    private final BuildDeltaService delta;
    private final ObjectProvider<LearnService> learn;
    private volatile List<PurposeModel.Item> shop;

    public PurposeService(@Value("${planner.seed.purposes:classpath:seed/propositos_7_3f.yml}") Resource file, PlannerService planner,
                          ChampionProfiles profiles, CombatCatalog combat, BuildArchetypes archetypes, BuildRepository builds,
                          DiscoveryRepository discovery, BuildDeltaService delta, ObjectProvider<LearnService> learn) {
        try (InputStream in = file.getInputStream()) {
            this.model = new PurposeModel(new Yaml().load(in));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.planner = planner;
        this.profiles = profiles;
        this.combat = combat;
        this.archetypes = archetypes;
        this.builds = builds;
        this.discovery = discovery;
        this.delta = delta;
        this.learn = learn;
    }

    public PurposeModel model() {
        return model;
    }

    /** A champion as the purposes read it (null = unknown, such as a ragdoll). */
    public PurposeModel.Champion champion(String name) {
        ChampionProfiles.Profile p = profiles.of(name);
        if (p == null) {
            return null;
        }
        PurposeModel.Champion c = new PurposeModel.Champion();
        c.name = p.name;
        c.classes.addAll(p.mainClasses);
        c.subclasses.addAll(p.subclasses);
        c.lanes.addAll(p.lanes);
        c.roles.addAll(p.roles);
        double dps = p.attackDps + p.abilityDps;
        c.numbers.put("ataques", dps <= 0 ? 0.5 : p.attackDps / dps);
        c.numbers.put("fisico", p.physical);
        c.numbers.put("magico", p.magic);
        c.numbers.put("explosao", p.burstShare);
        c.numbers.put("alcance", p.attackRange);
        c.numbers.put("mobilidade", (double) p.mobility);
        c.numbers.put("controle", p.control.values().stream().mapToDouble(Integer::doubleValue).sum());
        c.numbers.put("sustento", (double) (p.shields + p.heals));
        c.numbers.put("vida15", p.healthLv15);
        c.numbers.put("armadura15", p.armorLv15);
        c.numbers.put("rm15", p.magicResistLv15);
        return c;
    }

    /** The champion of a build's unit code (null = unknown). */
    public String championOf(String unitCode) {
        if (unitCode == null) {
            return null;
        }
        for (ChampionProfiles.Profile p : profiles.all()) {
            if (unitCode.equalsIgnoreCase(p.code)) {
                return p.name;
            }
        }
        return null;
    }

    /** The shop as the purposes read it (finished items and boots, the champion-free view). */
    public List<PurposeModel.Item> shop() {
        List<PurposeModel.Item> s = shop;
        if (s == null) {
            s = new ArrayList<>();
            for (Model.ItemDef d : planner.referenceData().items.values()) {
                s.add(item(d));
            }
            shop = s;
        }
        return s;
    }

    public PurposeModel.Item item(Model.ItemDef d) {
        PurposeModel.Item it = new PurposeModel.Item();
        it.id = d.id;
        it.name = d.name;
        it.cost = d.cost;
        it.boots = d.boots();
        it.finished = "aprimorado".equals(d.section) && !d.boots();
        for (Model.StatLine l : d.stats) {
            if (l.type != null && l.value != null) {
                it.stats.merge(l.type, l.value, Double::sum);
            }
        }
        for (Map<String, Object> e : combat.effects(d.name)) {
            Object t = e.get("tipo");
            if (t != null) {
                it.effects.add(String.valueOf(t));
            }
        }
        return it;
    }

    /** The purposes of a champion: rules on its profile, its builds' archetypes, the data's purposes (21.b). */
    public List<PurposeModel.Fit> purposesOf(String champion) {
        PurposeModel.Champion c = champion(champion);
        if (c == null) {
            return List.of();
        }
        return model.purposesOf(c, buildArchetypes(champion), discovered(c));
    }

    /** The archetypes of the champion's saved and meta builds. */
    Set<String> buildArchetypes(String champion) {
        Set<String> out = new LinkedHashSet<>();
        ChampionProfiles.Profile p = profiles.of(champion);
        if (p == null) {
            return out;
        }
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        for (BuildData.Build s : builds.findBuildSummaries()) {
            if (p.code.equalsIgnoreCase(s.unitCode)) {
                builds.findBuild(s.id).ifPresent(b -> {
                    List<Model.ItemDef> defs = new ArrayList<>();
                    b.steps.forEach(st -> {
                        Model.ItemDef d = st.itemId == null ? null : items.get(st.itemId);
                        if (d != null && "aprimorado".equals(d.section)) {
                            defs.add(d);
                        }
                    });
                    add(out, defs);
                });
            }
        }
        for (DiscoveryRepository.MetaBuild m : discovery.metaBuilds(p.code)) {
            List<Model.ItemDef> defs = new ArrayList<>();
            m.items.forEach(id -> {
                Model.ItemDef d = items.get(id);
                if (d != null) {
                    defs.add(d);
                }
            });
            add(out, defs);
        }
        return out;
    }

    private void add(Set<String> out, List<Model.ItemDef> defs) {
        if (defs.size() < 2) {
            return;
        }
        BuildArchetypes.Archetype a = archetypes.ofItems(defs);
        if (a != null && a.key != null) {
            out.add(a.key);
        }
    }

    /**
     * The purposes the data found the champion in (Rodada 21.b: the winning builds grouped by their items): each group
     * that lists the champion maps to the seed's purpose its items serve best for it.
     */
    @SuppressWarnings("unchecked")
    List<String> discovered(PurposeModel.Champion c) {
        LearnService l = learn.getIfAvailable();
        if (l == null) {
            return List.of();
        }
        Object sur;
        try {
            sur = l.state().get("substituto");
        } catch (RuntimeException e) {
            return List.of();
        }
        if (!(sur instanceof Map) || !(((Map<String, Object>) sur).get("propositos") instanceof List)) {
            return List.of();
        }
        Map<String, Long> byName = new LinkedHashMap<>();
        planner.referenceData().items.values().forEach(d -> byName.put(d.name, d.id));
        List<String> out = new ArrayList<>();
        for (Object o : (List<Object>) ((Map<String, Object>) sur).get("propositos")) {
            Map<String, Object> g = (Map<String, Object>) o;
            Object champs = g.get("campeoes");
            if (!(champs instanceof Map) || !((Map<String, Object>) champs).containsKey(c.name)) {
                continue;
            }
            List<PurposeModel.Item> its = new ArrayList<>();
            for (Object n : (List<Object>) g.getOrDefault("itens", List.of())) {
                Long id = byName.get(String.valueOf(n));
                Model.ItemDef d = id == null ? null : planner.referenceData().items.get(id);
                if (d != null) {
                    its.add(item(d));
                }
            }
            String best = null;
            double top = -1;
            for (String key : model.keys()) {
                double s = model.coherence(c, key, its, shop(), prices(), Set.of(), null).score;
                if (s > top) {
                    top = s;
                    best = key;
                }
            }
            if (best != null && !out.contains(best)) {
                out.add(best);
            }
        }
        return out;
    }

    public Map<String, Double> prices() {
        return planner.referenceData().statPrices;
    }

    /** The finished items and boots of an order, as the purposes read them (components left out). */
    public List<PurposeModel.Item> order(Collection<Long> ids) {
        List<PurposeModel.Item> out = new ArrayList<>();
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        for (Long id : ids) {
            Model.ItemDef d = id == null ? null : items.get(id);
            if (d != null && ("aprimorado".equals(d.section) || d.boots())) {
                out.add(item(d));
            }
        }
        return out;
    }

    /**
     * The coherence of a build with a purpose (null = the champion's purpose it serves best). With {@code synergy}, each
     * item's gold in the other items and runes is measured (one timeline per item, no fight).
     */
    public PurposeModel.Coherence coherence(BuildData.Build b, String purpose, Set<String> context, boolean synergy) {
        String champion = championOf(b.unitCode);
        PurposeModel.Champion c = champion(champion);
        if (c == null) {
            return null;
        }
        List<Long> ids = new ArrayList<>();
        b.steps.forEach(s -> {
            if (s.itemId != null && !s.sell()) {
                ids.add(s.itemId);
            }
        });
        List<PurposeModel.Item> order = order(ids);
        Map<Long, Double> syn = synergy ? synergy(b, order) : null;
        if (purpose != null && model.keys().contains(purpose)) {
            return model.coherence(c, purpose, order, shop(), prices(), context, syn);
        }
        List<PurposeModel.Fit> fits = purposesOf(champion);
        return fits.isEmpty() ? null : model.best(c, fits, order, shop(), prices(), context, syn);
    }

    /** The coherence of an order of item ids for a champion (the searches' kits). */
    public PurposeModel.Coherence coherence(String champion, List<Long> ids, Set<String> context) {
        PurposeModel.Champion c = champion(champion);
        if (c == null) {
            return null;
        }
        List<PurposeModel.Fit> fits = purposesOf(champion);
        return fits.isEmpty() ? null : model.best(c, fits, order(ids), shop(), prices(), context, null);
    }

    /** What each item adds to the others (gold of the other sources it changes), at the build's last purchase. */
    Map<Long, Double> synergy(BuildData.Build b, List<PurposeModel.Item> order) {
        Map<Long, Double> out = new LinkedHashMap<>();
        List<Long> all = new ArrayList<>();
        b.steps.forEach(s -> {
            if (s.itemId != null && !s.sell()) {
                all.add(s.itemId);
            }
        });
        for (PurposeModel.Item it : order) {
            List<Long> without = new ArrayList<>(all);
            without.remove(it.id);
            try {
                BuildDeltaService.Delta d = delta.delta(b, BuildDeltaService.Change.order(without), null);
                out.put(it.id, -d.othersDelta);
            } catch (RuntimeException e) {
                // an order the planner refuses: no synergy for this item
            }
        }
        return out;
    }
}
