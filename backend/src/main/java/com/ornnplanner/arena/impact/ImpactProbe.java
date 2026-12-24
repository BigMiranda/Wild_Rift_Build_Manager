package com.ornnplanner.arena.impact;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.EffectModel;
import com.ornnplanner.arena.EffectTestService;
import com.ornnplanner.arena.OffenseModel;
import com.ornnplanner.arena.OffenseTestService;
import com.ornnplanner.arena.PassiveValueService;
import com.ornnplanner.arena.calc.BuildScore;
import com.ornnplanner.arena.discovery.CampaignService;
import com.ornnplanner.arena.draft.DraftTablesService;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.engine.GoldPricing;
import com.ornnplanner.engine.Model;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.service.PlannerService;
import com.ornnplanner.arena.ArenaSetup;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * The patch impact's measures, run inside each side's context (the seeds of one patch over a copy of the database): the
 * same builds on both sides, the basic report's defensive index and the offensive report's index at the key minutes,
 * the damage and cooldown of each ability, the lane duels (the draft tables' race), the best build's robust score and the
 * effective gold of the changed items. Nothing is written to the database it runs on.
 */
@Service
public class ImpactProbe {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final ChampionCatalog champions;
    private final CampaignService campaign;
    private final ProgressionService progression;
    private final EffectTestService effect;
    private final OffenseTestService offense;
    private final BuildScore scorer;
    private final ArenaService arena;
    private final DraftTablesService tables;
    private final PlannerService planner;
    private final PassiveValueService passives;

    public ImpactProbe(ChampionCatalog champions, @Lazy CampaignService campaign, @Lazy ProgressionService progression,
                       @Lazy EffectTestService effect, @Lazy OffenseTestService offense, @Lazy BuildScore scorer,
                       @Lazy ArenaService arena, @Lazy DraftTablesService tables, PlannerService planner,
                       @Lazy PassiveValueService passives) {
        this.champions = champions;
        this.campaign = campaign;
        this.progression = progression;
        this.effect = effect;
        this.offense = offense;
        this.scorer = scorer;
        this.arena = arena;
        this.tables = tables;
        this.planner = planner;
        this.passives = passives;
    }

    public String patch() {
        return champions.patch();
    }

    /** Champion name -> unit code (the seed's). */
    public String unitOf(String champion) {
        for (Map<String, Object> s : champions.summaries()) {
            if (champion.equals(s.get("nome"))) {
                return String.valueOf(s.get("code"));
            }
        }
        return null;
    }

    /**
     * The builds of each champion, chosen once (on the older side) and then given to both: the newest campaign's
     * standard and best kits, else the progression's most likely build on the champion's base.
     */
    public List<ImpactModel.Target> targets(List<String> names) {
        List<ImpactModel.Target> out = new ArrayList<>();
        for (String c : names) {
            String unit = unitOf(c);
            if (unit == null) {
                continue;
            }
            ImpactModel.Target t = new ImpactModel.Target();
            t.champion = c;
            t.unit = unit;
            CampaignService.Known k = campaign.known(unit);
            t.build = k.standard;
            t.best = k.best;
            t.source = k.patch != null ? "campanha " + k.patch : k.syntheticBase ? "progressão" : "salva";
            if (t.build.steps == null || t.build.steps.isEmpty()) {
                t.build.steps = new ArrayList<>();
                ProgressionService.Answer a = progression.answer(c, List.of(), List.of(), List.of(), null, 1);
                if (!a.continuations.isEmpty()) {
                    for (ProgressionService.Step s : a.continuations.get(0).steps) {
                        t.build.steps.add(new BuildData.Step(s.itemId, true));
                    }
                }
                t.build.name = "progressão";
                t.best = t.build;
                t.source = "progressão";
            }
            out.add(t);
        }
        return out;
    }

    /** Every measure the request asks for, on this side's seeds. */
    public ImpactModel.ProbeResult measure(ImpactModel.ProbeRequest req) {
        ImpactModel.ProbeResult out = new ImpactModel.ProbeResult();
        out.patch = patch();
        Map<String, ImpactModel.Target> byName = new LinkedHashMap<>();
        for (ImpactModel.Target t : req.targets) {
            byName.put(t.champion, t);
        }
        for (String c : req.indexed) {
            ImpactModel.Target t = byName.get(c);
            if (t == null) {
                continue;
            }
            ImpactModel.Measures m = out.champions.computeIfAbsent(c, k -> new ImpactModel.Measures());
            for (double minute : req.minutes) {
                timed(out, "indice", () -> {
                    List<ImpactModel.DefensiveReading> d = defensive(copy(t.build), minute);
                    List<ImpactModel.OffensiveReading> o = offensive(copy(t.build), minute);
                    m.defensiveTests.put(key(minute), d);
                    m.offensiveTests.put(key(minute), o);
                    m.defensive.put(key(minute), ImpactModel.defensiveIndex(d, null));
                    m.offensive.put(key(minute), ImpactModel.offensiveIndex(o, null));
                }, c);
            }
        }
        for (String c : req.abilities) {
            ImpactModel.Target t = byName.get(c);
            if (t != null) {
                ImpactModel.Measures m = out.champions.computeIfAbsent(c, k -> new ImpactModel.Measures());
                timed(out, "habilidades", () -> m.abilities = abilities(copy(t.build), req.abilityMinute), c);
            }
        }
        for (String c : req.scored) {
            ImpactModel.Target t = byName.get(c);
            if (t != null) {
                ImpactModel.Measures m = out.champions.computeIfAbsent(c, k -> new ImpactModel.Measures());
                timed(out, "nota", () -> m.score = scorer.robust(copy(t.best), null).total, c);
            }
        }
        if (!req.duels.isEmpty()) {
            long t0 = System.nanoTime();
            out.duelStarts = duels(req, byName, out);
            for (double[] starts : out.duelStarts) {
                out.duels.add(starts == null ? null : java.util.Arrays.stream(starts).average().orElse(0));
            }
            out.seconds.merge("duelo", (System.nanoTime() - t0) / 1e9, Double::sum);
            out.counts.merge("duelo", req.duels.size(), Integer::sum);
        }
        for (ImpactModel.ItemJob j : req.items) {
            timed(out, "item", () -> {
                ImpactModel.ItemMeasure im = item(j, byName.get(j.champion), req.itemMinute);
                if (im != null) {
                    out.items.add(im);
                }
            }, j.item);
        }
        return out;
    }

    private static String key(double minute) {
        return minute == Math.rint(minute) ? String.valueOf((long) minute) : String.format(Locale.ROOT, "%.2f", minute);
    }

    private static void timed(ImpactModel.ProbeResult out, String kind, Runnable r, String who) {
        long t0 = System.nanoTime();
        try {
            r.run();
        } catch (RuntimeException e) {
            out.errors.add(kind + " " + who + ": " + (e.getMessage() == null ? e.toString() : e.getMessage()));
        }
        out.seconds.merge(kind, (System.nanoTime() - t0) / 1e9, Double::sum);
        out.counts.merge(kind, 1, Integer::sum);
    }

    /** The basic report's scenarios (as the robust score reads them): each one's weight and raw measures. */
    List<ImpactModel.DefensiveReading> defensive(BuildData.Build build, double minute) {
        EffectModel.Report rep = effect.report("basico");
        EffectModel.Request req = new EffectModel.Request();
        req.build = build;
        req.minute = minute;
        for (EffectModel.Entry e : rep.tests) {
            EffectModel.Job j = new EffectModel.Job();
            j.testKey = e.key;
            req.jobs.add(j);
        }
        List<EffectModel.Outcome> out = effect.evaluate(req);
        List<ImpactModel.DefensiveReading> l = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            EffectModel.Outcome o = out.get(i);
            if (o.build != null && o.reference != null) {
                ImpactModel.DefensiveReading r = new ImpactModel.DefensiveReading();
                r.weight = rep.tests.get(i).weight;
                r.build = o.build;
                r.reference = o.reference;
                l.add(r);
            }
        }
        return l;
    }

    /** The offensive report's targets: each one's weight and raw measures. */
    List<ImpactModel.OffensiveReading> offensive(BuildData.Build build, double minute) {
        List<OffenseModel.Entry> targets = offense.report().targets;
        OffenseModel.Request req = new OffenseModel.Request();
        req.build = build;
        req.minute = minute;
        for (OffenseModel.Entry e : targets) {
            OffenseModel.Job j = new OffenseModel.Job();
            j.targetKey = e.key;
            req.jobs.add(j);
        }
        List<OffenseModel.Outcome> out = targets.isEmpty() ? List.of() : offense.evaluate(req);
        List<ImpactModel.OffensiveReading> l = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            OffenseModel.Outcome o = out.get(i);
            if (o.build != null && o.reference != null) {
                ImpactModel.OffensiveReading r = new ImpactModel.OffensiveReading();
                r.weight = targets.get(i).weight;
                r.build = o.build;
                r.reference = o.reference;
                l.add(r);
            }
        }
        return l;
    }

    /** Each ability's raw damage and cooldown at the minute (the rank the build has then), against the lab's ragdoll. */
    List<ImpactModel.Ability> abilities(BuildData.Build build, double minute) {
        List<ImpactModel.Ability> out = new ArrayList<>();
        for (Map<String, Object> m : arena.abilityValues(build, minute, null)) {
            Object slot = m.get("slot");
            if (slot == null || "P".equals(slot) || !List.of("1", "2", "3", "R").contains(String.valueOf(slot))) {
                continue;
            }
            ImpactModel.Ability a = new ImpactModel.Ability();
            a.slot = String.valueOf(slot);
            a.name = String.valueOf(m.getOrDefault("name", a.slot));
            a.rank = m.get("rank") instanceof Number ? ((Number) m.get("rank")).intValue() : 0;
            a.damage = m.get("damage") instanceof Number ? ((Number) m.get("damage")).doubleValue() : null;
            a.cooldown = m.get("cooldown") instanceof Number ? ((Number) m.get("cooldown")).doubleValue() : null;
            out.add(a);
        }
        return out;
    }

    /** The lane duels: side a's race (0..100) in each start, run in parallel (null = could not run). */
    private List<double[]> duels(ImpactModel.ProbeRequest req, Map<String, ImpactModel.Target> byName, ImpactModel.ProbeResult out) {
        Map<String, Arena.Input> prepared = new LinkedHashMap<>();
        List<Callable<double[]>> jobs = new ArrayList<>();
        for (ImpactModel.DuelJob d : req.duels) {
            Arena.Input a;
            Arena.Input b;
            try {
                a = prepared.computeIfAbsent(d.a + "|" + d.minute, k -> fighter(byName.get(d.a), d.minute, 0, req.brain));
                b = prepared.computeIfAbsent(d.b + "|" + d.minute + "|1", k -> fighter(byName.get(d.b), d.minute, 1, req.brain));
            } catch (RuntimeException e) {
                out.errors.add("duelo " + d.a + " x " + d.b + ": " + (e.getMessage() == null ? e.toString() : e.getMessage()));
                jobs.add(() -> null);
                continue;
            }
            jobs.add(() -> {
                double[] s = new double[req.starts];
                for (int k = 0; k < req.starts; k++) {
                    s[k] = tables.race(List.of(a), List.of(b), k, req.duration);
                }
                return s;
            });
        }
        return ArenaService.parallel(jobs);
    }

    /** A champion's fighter at a minute with its standard build (as the draft tables prepare it, with a fixed brain). */
    private Arena.Input fighter(ImpactModel.Target t, double minute, int team, String brain) {
        if (t == null) {
            throw new IllegalArgumentException("sem build");
        }
        ArenaSetup.Slot me = new ArenaSetup.Slot();
        me.team = team;
        me.build = copy(t.build);
        me.minute = minute;
        me.brain = brain;
        ArenaSetup.Slot dummy = new ArenaSetup.Slot();
        dummy.team = 1 - team;
        dummy.dummy = new ArenaModel.Dummy();
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = team == 0 ? List.of(me, dummy) : List.of(dummy, me);
        return arena.prepareSlots(sc).get(team == 0 ? 0 : 1);
    }

    /** An item's cost, the gold of its stats and (in a build that holds it) the estimated gold of its passives. */
    private ImpactModel.ItemMeasure item(ImpactModel.ItemJob j, ImpactModel.Target t, double minute) {
        Model.ReferenceData ref = planner.referenceData();
        Model.ItemDef def = null;
        for (Model.ItemDef d : ref.items.values()) {
            if (j.item.equals(d.name)) {
                def = d;
            }
        }
        if (def == null) {
            return null;
        }
        ImpactModel.ItemMeasure m = new ImpactModel.ItemMeasure();
        m.item = def.name;
        m.cost = def.cost;
        GoldPricing.StaticResult st = GoldPricing.staticEfficiency(def, ref.statPrices, ref.baseItemNames);
        m.efficiency = st.pct;
        m.statGold = def.cost * st.pct / 100;
        m.effective = m.statGold;
        if (t != null && holds(t.build, def.id, ref)) {
            PassiveValueService.EstimateRequest er = new PassiveValueService.EstimateRequest();
            er.build = copy(t.build);
            er.minutes.add(minute);
            double gold = 0;
            boolean found = false;
            for (PassiveValueService.Sample s : passives.estimate(er)) {
                for (PassiveValueService.ItemValues iv : s.items) {
                    if (iv.itemId == def.id) {
                        found = true;
                        for (PassiveValueService.PassiveValue p : iv.passives) {
                            gold += p.gold == null ? 0 : p.gold;
                        }
                    }
                }
            }
            if (found) {
                m.champion = t.champion;
                m.passiveGold = gold;
                m.effective += gold;
            }
        }
        return m;
    }

    /** The build buys the item, or an item made from it. */
    private static boolean holds(BuildData.Build b, long id, Model.ReferenceData ref) {
        for (BuildData.Step s : b.steps == null ? List.<BuildData.Step>of() : b.steps) {
            if (s.itemId != null && contains(s.itemId, id, ref, 0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(long item, long id, Model.ReferenceData ref, int depth) {
        if (item == id) {
            return true;
        }
        Model.ItemDef d = ref.items.get(item);
        if (d == null || depth > 6) {
            return false;
        }
        for (Model.ComponentRef c : d.components) {
            if (contains(c.itemId, id, ref, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    static BuildData.Build copy(BuildData.Build b) {
        return b == null ? null : JSON.convertValue(b, BuildData.Build.class);
    }
}
