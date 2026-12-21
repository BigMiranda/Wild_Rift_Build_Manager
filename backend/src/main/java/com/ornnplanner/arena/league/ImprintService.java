package com.ornnplanner.arena.league;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.AutoBrain;
import com.ornnplanner.arena.impact.PatchSeeds;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.CatalogRepository;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The imprints of the AIs ({@link Imprint}): each patch's catalog read from its seed files (the patch's own file of each
 * base, else the newest older one, as {@link PatchSeeds}), and what each champion's league builds use, drawn as the
 * league draws them (the natural progression of each bout of its bank, its base build's runes and spells).
 */
@Service
public class ImprintService {

    /** The seed bases an imprint reads. */
    static final Map<String, String> BASES = Map.of("kits", "kits", "champions", "campeoes", "shop", "loja",
            "itemEffects", "efeitos_itens", "combat", "combate", "runes", "runas");

    private final LeagueService league;
    private final CatalogRepository items;
    private final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
    private final Map<String, Imprint.Catalog> catalogs = new ConcurrentHashMap<>();
    private final Map<String, Imprint.Loadout> loadouts = new ConcurrentHashMap<>();
    private volatile Map<String, List<String>> versions;

    /** The class rule's share and the least share of a champion's bouts an item needs to be in its imprint. */
    private final double classShare;
    private final double itemShare;

    @SuppressWarnings("unchecked")
    public ImprintService(LeagueService league, CatalogRepository items,
                          @org.springframework.beans.factory.annotation.Value("${planner.seed.league:classpath:seed/treino_liga_7_3f.yml}") Resource file) {
        this.league = league;
        this.items = items;
        Map<String, Object> s = Map.of();
        try (InputStream in = file.getInputStream()) {
            Object root = new Yaml().load(in);
            Object x = root instanceof Map ? ((Map<String, Object>) root).get("impressao") : null;
            if (x instanceof Map) {
                s = (Map<String, Object>) x;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.classShare = s.get("limiar_classe") instanceof Number ? ((Number) s.get("limiar_classe")).doubleValue() : 0.20;
        this.itemShare = s.get("frequencia_item") instanceof Number ? ((Number) s.get("frequencia_item")).doubleValue() : 0.10;
    }

    public double classShare() {
        return classShare;
    }

    /** The app's patch: the one the AIs are trained and judged in. */
    public String currentPatch() {
        return league.policies().gamePatch();
    }

    // ------------------------------------------------------------------ catalogs

    Map<String, List<String>> versions() {
        Map<String, List<String>> v = versions;
        if (v == null) {
            List<String> names = new ArrayList<>();
            try {
                for (Resource r : resolver.getResources("classpath:seed/*.yml")) {
                    if (r.getFilename() != null) {
                        names.add(r.getFilename());
                    }
                }
            } catch (IOException e) {
                throw new IllegalStateException("seed listing", e);
            }
            v = PatchSeeds.versions(names);
            versions = v;
        }
        return v;
    }

    /** Whether the seeds still have a catalog for a patch (every base has its file or an older one). */
    public boolean hasCatalog(String patch) {
        if (patch == null) {
            return false;
        }
        for (String base : BASES.values()) {
            if (PatchSeeds.fileFor(base, patch, versions()) == null) {
                return false;
            }
        }
        return true;
    }

    /**
     * A patch's catalog (null = the seeds no longer have it). The current patch's sheets are the Arena's live ones, the
     * ones its fights read.
     */
    @SuppressWarnings("unchecked")
    public Imprint.Catalog catalog(String patch) {
        if (!hasCatalog(patch)) {
            return null;
        }
        Imprint.Catalog c = catalogs.computeIfAbsent(patch, p -> {
            Imprint.Catalog x = new Imprint.Catalog();
            x.patch = p;
            Map<String, List<String>> v = versions();
            x.sheets = section(load(PatchSeeds.fileFor("kits", p, v)), "campeoes");
            x.champions = section(load(PatchSeeds.fileFor("campeoes", p, v)), "campeoes");
            x.shop = section(load(PatchSeeds.fileFor("loja", p, v)), "itens");
            x.itemEffects = section(load(PatchSeeds.fileFor("efeitos_itens", p, v)), "itens");
            Map<String, Object> combat = load(PatchSeeds.fileFor("combate", p, v));
            x.combatItems = section(combat, "itens");
            x.combatRunes = section(combat, "runas");
            x.combatSpells = section(combat, "feiticos");
            Map<String, Object> runes = load(PatchSeeds.fileFor("runas", p, v));
            Map<String, Object> all = new LinkedHashMap<>(section(runes, "fundamentais"));
            all.putAll(section(runes, "runas"));
            x.runes = all;
            return x;
        });
        if (patch.equals(currentPatch())) {
            Imprint.Catalog live = new Imprint.Catalog();
            live.patch = c.patch;
            live.sheets = (Map<String, Object>) league.arena().kits().get("campeoes");
            live.champions = c.champions;
            live.shop = c.shop;
            live.itemEffects = c.itemEffects;
            live.combatItems = c.combatItems;
            live.runes = c.runes;
            live.combatRunes = c.combatRunes;
            live.combatSpells = c.combatSpells;
            return live;
        }
        return c;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> root, String key) {
        Object v = root.get(key);
        return v instanceof Map ? (Map<String, Object>) v : Map.of();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> load(String file) {
        try (InputStream in = resolver.getResource("classpath:seed/" + file).getInputStream()) {
            Object y = new Yaml().load(in);
            return y instanceof Map ? (Map<String, Object>) y : Map.of();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
    }

    // ------------------------------------------------------------------ what the league uses

    /**
     * What a champion's league builds use: the items in at least {@code frequencia_item} of the bouts of its bank (the
     * natural progression at the bout's minute, as {@link LeagueService#slot} draws them; the bank also pulls builds
     * to other archetypes, whose odd items are in a few bouts only) and its base build's runes and spells.
     */
    public Imprint.Loadout loadout(String champion) {
        return loadouts.computeIfAbsent(champion.toLowerCase(), k -> {
            Imprint.Loadout l = new Imprint.Loadout();
            Map<Long, String> names = new LinkedHashMap<>();
            items.findAllItems().forEach((id, def) -> names.put(id, def.name));
            Set<String> seen = new HashSet<>();
            Map<String, Integer> count = new java.util.TreeMap<>();
            for (LeagueModel.Bout b : league.bank(List.of(champion))) {
                if (!champion.equals(b.player)) {
                    continue;
                }
                long sample = b.sample * 31 + 1;
                String key = b.minute + "|" + b.opponent + "|" + sample + "|" + b.archetype;
                if (!seen.add(key)) {
                    continue;
                }
                for (Long id : new java.util.LinkedHashSet<>(league.items(champion, b.minute, List.of(b.opponent), sample, b.archetype))) {
                    String n = names.get(id);
                    if (n != null) {
                        count.merge(n, 1, Integer::sum);
                    }
                }
            }
            int bouts = Math.max(1, seen.size());
            count.forEach((n, times) -> {
                if (times >= itemShare * bouts) {
                    l.items.add(n);
                }
            });
            BuildData.Build base = league.base(champion);
            if (base.runePage != null) {
                add(l.runes, base.runePage.keystone);
                if (base.runePage.primaryRunes != null) {
                    base.runePage.primaryRunes.forEach(r -> add(l.runes, r));
                }
                add(l.runes, base.runePage.secondaryRune);
            }
            if (base.spells != null) {
                base.spells.forEach(s -> add(l.spells, s));
            }
            return l;
        });
    }

    private static void add(Set<String> to, String name) {
        if (name != null && !name.isBlank()) {
            to.add(name);
        }
    }

    /** Forgets the drawn loadouts (the progression or a base build changed). */
    public void forget() {
        loadouts.clear();
    }

    // ------------------------------------------------------------------ imprints

    /** A champion's imprint in a patch's catalog, for a loadout (null loadout = its league's of today). */
    public Imprint champion(String champion, String patch, Imprint.Loadout loadout) {
        Imprint.Catalog c = catalog(patch);
        return c == null ? null : Imprint.of(champion, c, loadout == null ? loadout(champion) : loadout);
    }

    /** A class AI's imprint in a patch: its members', each with its league's loadout of today. */
    public Imprint ofClass(String cls, String patch) {
        Imprint.Catalog c = catalog(patch);
        if (c == null) {
            return null;
        }
        Map<String, Imprint> members = new LinkedHashMap<>();
        for (String m : league.ofClass(cls)) {
            members.put(m, Imprint.of(m, c, loadout(m)));
        }
        return Imprint.ofClass(members, patch);
    }

    /** The imprint of an owner (a champion, or class:<Class>) in the current patch, as saved with its trained AI. */
    public Imprint current(String owner) {
        return owner.startsWith(AutoBrain.CLASS_PREFIX)
                ? ofClass(owner.substring(AutoBrain.CLASS_PREFIX.length()), currentPatch())
                : champion(owner, currentPatch(), null);
    }

    /**
     * Why an owner's AI trained with {@code then} needs training again in the current patch (null = nothing it uses
     * changed). A champion's is read for the same items, runes and spells it was trained with.
     */
    public String judge(String owner, Imprint then, double classShare) {
        if (owner.startsWith(AutoBrain.CLASS_PREFIX)) {
            if (then.members == null) {
                return null;
            }
            Imprint.Catalog c = catalog(currentPatch());
            Map<String, Imprint> now = new LinkedHashMap<>();
            for (Map.Entry<String, Imprint> e : then.members.entrySet()) {
                now.put(e.getKey(), Imprint.of(e.getKey(), c, Imprint.loadoutOf(e.getValue())));
            }
            return Imprint.classDiff(then, now, classShare, league.players(owner));
        }
        Imprint now = champion(owner, currentPatch(), Imprint.loadoutOf(then));
        return now == null ? null : Imprint.diff(then, now);
    }

    /**
     * What a patch change would send to training: every champion with a sheet whose imprint (its league's loadout of
     * today) differs between the two patches' catalogs, and every class by the class rule. Without the imprints, a patch
     * change sent everyone.
     */
    public Map<String, Object> compare(String from, String to, double classShare) {
        Imprint.Catalog a = catalog(from);
        Imprint.Catalog b = catalog(to);
        if (a == null || b == null) {
            throw new IllegalArgumentException("Sem catálogo do " + (a == null ? from : to) + ".");
        }
        Map<String, String> champions = new LinkedHashMap<>();
        Map<String, Imprint> before = new LinkedHashMap<>();
        Map<String, Imprint> after = new LinkedHashMap<>();
        List<String> all = league.withSheet();
        for (String c : all) {
            Imprint.Loadout l = loadout(c);
            Imprint x = Imprint.of(c, a, l);
            Imprint y = Imprint.of(c, b, l);
            before.put(c, x);
            after.put(c, y);
            String why = Imprint.diff(x, y);
            if (why != null) {
                champions.put(c, why);
            }
        }
        Map<String, String> classes = new LinkedHashMap<>();
        List<String> classNames = league.bankSettings().classes;
        for (String cls : classNames) {
            Map<String, Imprint> then = new LinkedHashMap<>();
            Map<String, Imprint> now = new LinkedHashMap<>();
            for (String m : league.ofClass(cls)) {
                then.put(m, before.get(m));
                now.put(m, after.get(m));
            }
            String why = Imprint.classDiff(Imprint.ofClass(then, from), now, classShare, league.players(AutoBrain.CLASS_PREFIX + cls));
            if (why != null) {
                classes.put(cls, why);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("de", from);
        out.put("para", to);
        out.put("campeoes", all.size());
        out.put("classes", classNames.size());
        out.put("campeoesInvalidados", champions);
        out.put("classesInvalidadas", classes);
        out.put("semImpressao", all.size() + classNames.size());
        return out;
    }

    /**
     * An AI saved before the imprints: its imprint rebuilt from the catalog of the patch it was trained in, with its
     * league's loadout of today (null = that catalog no longer exists).
     */
    public Imprint rebuilt(String owner, String trainedPatch) {
        if (!hasCatalog(trainedPatch)) {
            return null;
        }
        return owner.startsWith(AutoBrain.CLASS_PREFIX)
                ? ofClass(owner.substring(AutoBrain.CLASS_PREFIX.length()), trainedPatch)
                : champion(owner, trainedPatch, null);
    }
}
