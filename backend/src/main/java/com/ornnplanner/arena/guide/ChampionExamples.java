package com.ornnplanner.arena.guide;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.draft.CounterMechanics;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.purpose.PurposeModel;
import com.ornnplanner.arena.purpose.PurposeService;
import com.ornnplanner.arena.style.ResponseService;
import com.ornnplanner.arena.style.ThreatProfileService;
import com.ornnplanner.arena.track.TrunkService;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.seed.RuneCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.ornnplanner.arena.draft.DraftPrep;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Rodada 39: the examples behind a guide's conditions. Each champion as the conditions read it ({@link Guide.Enemy}), where
 * each of its traits was read from ({@link CounterMechanics.Evidence}), its lanes, and a preview: a common build (the first
 * trunk of its track, else its likely build) with the rune page and spells it uses most in the confirmed real matches,
 * else the ones its subclass uses most. Of the real matches only these counted choices leave here, never a match or a
 * player.
 */
@Service
public class ChampionExamples {

    private static final Logger log = LoggerFactory.getLogger(ChampionExamples.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long KEEP_MS = 600_000;
    /** The jungle's spell, as the pt-BR game names it. */
    private static final String SMITE = "Golpear";

    public static class Example {
        public String campeao;
        public String codigo;
        public List<String> rotas = new ArrayList<>();
        public String classe;
        public List<String> subclasses = new ArrayList<>();
        /** fisico | magico | misto (the kit's; null = unknown), and its shares. */
        public String dano;
        public double fisico;
        public double magico;
        public double verdadeiro;
        /** Mechanics and attributes ("tem") and the lane's threat profile. */
        public List<String> tem = new ArrayList<>();
        public List<String> perfil = new ArrayList<>();
        /** The purposes its profile gives it (the rules only: nothing of the user's builds). */
        public List<String> propositos = new ArrayList<>();
        /** Trait -> where it was read from. */
        public Map<String, List<CounterMechanics.Evidence>> motivos = new LinkedHashMap<>();
        /** What the user corrected by hand ("classe", "tem.cura"...). */
        public List<String> corrigido = new ArrayList<>();
        /** Its power timing, as measured (null = not measured). */
        public com.ornnplanner.arena.style.PowerCurveCatalog.Power poder;
        public Preview previa;
    }

    public static class Preview {
        /** The archetype of the build ("Lutador"...), null for a likely build. */
        public String nome;
        public String arquetipo;
        public List<Long> itens = new ArrayList<>();
        public BuildData.RunePage runePage;
        public List<String> feiticos = new ArrayList<>();
        /** campeao = its own most used page; subclasse = its peers'; null = no page known. */
        public String runasDe;
    }

    private final GuideService guides;
    private final ChampionCatalog champions;
    private final ChampionProfiles profiles;
    private final RuneCatalog runes;
    private final ObjectProvider<CounterMechanics> counter;
    private final ObjectProvider<TrunkService> trunks;
    private final ObjectProvider<ThreatProfileService> threats;
    private final PurposeService purposes;
    private final JdbcTemplate jdbc;
    private final com.ornnplanner.arena.style.PowerCurveCatalog powers;
    private List<Example> kept;
    private long keptAt;
    private long keptVersion;
    private final ClassificationService corrections;

    public ChampionExamples(GuideService guides, ChampionCatalog champions, ChampionProfiles profiles, RuneCatalog runes,
                            ObjectProvider<CounterMechanics> counter, ObjectProvider<TrunkService> trunks,
                            ObjectProvider<ThreatProfileService> threats, PurposeService purposes, JdbcTemplate jdbc,
                            com.ornnplanner.arena.style.PowerCurveCatalog powers, ClassificationService corrections) {
        this.corrections = corrections;
        this.powers = powers;
        this.guides = guides;
        this.champions = champions;
        this.profiles = profiles;
        this.runes = runes;
        this.counter = counter;
        this.trunks = trunks;
        this.threats = threats;
        this.purposes = purposes;
        this.jdbc = jdbc;
    }

    /** Every champion, by name (kept ten minutes: new matches and trunks change it). */
    public synchronized List<Example> all() {
        long version = corrections.version();
        if (kept != null && keptVersion == version && System.currentTimeMillis() - keptAt < KEEP_MS) {
            return kept;
        }
        CounterMechanics cm = counter.getIfAvailable();
        Map<String, CounterMechanics.Traits> traits = cm == null ? Map.of() : cm.traits();
        // the profiles come from the tags the app warms after the start: until then they stay out (never a second a champion)
        ThreatProfileService th = threats.getIfAvailable();
        Map<String, ThreatProfileService.Tag> tags = th == null ? Map.of() : th.tagsIfReady();
        TrunkService ts = trunks.getIfAvailable();
        Map<String, TrunkService.Champion> tracked = ts == null ? Map.of() : ts.stored().champions;
        Map<String, Map<List<String>, Integer>> pages = new TreeMap<>();
        Map<String, Map<List<String>, Integer>> spells = new TreeMap<>();
        count(pages, spells, null);
        Map<String, Map<List<String>, Integer>> peerPages = bySubclass(pages);
        Map<String, Map<List<String>, Integer>> peerSpells = bySubclass(spells);

        List<Example> out = new ArrayList<>();
        for (Map<String, Object> c : champions.summaries()) {
            String name = String.valueOf(c.get("nome"));
            Guide.Enemy e = guides.enemyOfChampion(name);
            Example x = new Example();
            x.campeao = name;
            x.codigo = String.valueOf(c.get("code"));
            x.classe = e.championClass;
            x.subclasses = e.subclasses;
            x.dano = e.damage;
            ChampionProfiles.Profile p = profiles.of(name);
            if (p != null) {
                x.rotas = p.lanes;
                x.fisico = p.physical;
                x.magico = p.magic;
                x.verdadeiro = p.trueDamage;
            }
            x.tem.addAll(e.mechanics);
            x.tem.addAll(e.attributes);
            ThreatProfileService.Tag tag = tags == null ? null : tags.get(name);
            x.perfil = tag == null ? List.of() : ResponseService.keysOf(tag.lanes);
            PurposeModel.Champion pc = purposes.champion(name);
            if (pc != null) {
                purposes.model().purposesOf(pc, List.of(), List.of()).forEach(f -> x.propositos.add(f.key));
            }
            CounterMechanics.Traits t = traits.get(name);
            if (t != null) {
                x.motivos.putAll(t.evidence);
            }
            x.corrigido = corrections.marks(name);
            x.poder = powers.of(name);
            x.previa = preview(name, tracked.get(name), cm, pages, spells, peerPages, peerSpells);
            out.add(x);
        }
        if (tags != null) {
            kept = out;
            keptAt = System.currentTimeMillis();
            keptVersion = version;
        }
        return out;
    }

    private Preview preview(String name, TrunkService.Champion tracked, CounterMechanics cm, Map<String, Map<List<String>, Integer>> pages,
                            Map<String, Map<List<String>, Integer>> spells, Map<String, Map<List<String>, Integer>> peerPages,
                            Map<String, Map<List<String>, Integer>> peerSpells) {
        Preview v = new Preview();
        TrunkService.Trunk trunk = tracked == null ? null
                : tracked.trunks.stream().filter(k -> k.build != null && k.lock != null && k.lock.ok).findFirst().orElse(null);
        if (trunk != null) {
            v.nome = trunk.archetypeName;
            v.arquetipo = trunk.archetype;
            trunk.build.steps.stream().filter(s -> s.itemId != null && !s.sell()).forEach(s -> v.itens.add(s.itemId));
        } else if (cm != null) {
            v.itens.addAll(cm.likelyItems(name));
        }
        String sub = subclass(name);
        BuildData.RunePage own = page(top(pages.get(name)));
        v.runePage = own != null ? own : page(top(peerPages.get(sub)));
        v.runasDe = own != null ? "campeao" : v.runePage != null ? "subclasse" : null;
        List<String> fs = pair(spells.get(name));
        fs = fs != null ? fs : pair(peerSpells.get(sub));
        if (fs != null) {
            v.feiticos = new ArrayList<>(fs);
        }
        return v.itens.isEmpty() && v.runePage == null ? null : v;
    }

    /** What real players of a champion take: a page per keystone, the most used first, and its most used spells. */
    public static class Loadouts {
        public List<BuildData.RunePage> pages = new ArrayList<>();
        /** In how many matches each page's keystone was seen. */
        public List<Integer> seen = new ArrayList<>();
        public List<String> spells = new ArrayList<>();
        /** campeao = the first page is the champion's own; subclasse = its peers'; null = no page known. */
        public String from;
        /** The champion's own matches these were counted in. */
        public int matches;
    }

    /**
     * The rune pages of the confirmed matches for the guides: the champion's own keystones (the first one, then those seen
     * at least twice), and its subclass peers' when it has no page of its own.
     */
    public Loadouts loadouts(String champion) {
        return loadouts(champion, null);
    }

    /**
     * The same, only from who played it in the jungle (true: the matches with Smite) or in a lane (false: without it); null
     * = every match. A lane asked with no match of the champion there answers empty: the caller has its own rule.
     */
    public Loadouts loadouts(String champion, Boolean jungle) {
        Map<String, Map<List<String>, Integer>> pages = new TreeMap<>();
        Map<String, Map<List<String>, Integer>> spells = new TreeMap<>();
        count(pages, spells, jungle);
        if (jungle != null && !spells.containsKey(champion)) {
            return new Loadouts();
        }
        Loadouts out = new Loadouts();
        boolean own = pages.containsKey(champion);
        String sub = subclass(champion);
        Map<List<String>, Integer> counts = own ? pages.get(champion) : bySubclass(pages).getOrDefault(sub, Map.of());
        Map<String, Map<List<String>, Integer>> byKeystone = new TreeMap<>();
        counts.forEach((page, n) -> byKeystone.computeIfAbsent(page.get(0), k -> new LinkedHashMap<>()).put(page, n));
        Map<String, Integer> total = new TreeMap<>();
        byKeystone.forEach((k, v) -> total.put(k, v.values().stream().mapToInt(Integer::intValue).sum()));
        total.entrySet().stream()
                .sorted(java.util.Comparator.comparingInt((Map.Entry<String, Integer> e) -> -e.getValue()).thenComparing(Map.Entry::getKey))
                .forEach(e -> {
                    BuildData.RunePage page = page(top(byKeystone.get(e.getKey())));
                    if (page != null && (out.pages.isEmpty() || e.getValue() >= 2)) {
                        out.pages.add(page);
                        out.seen.add(e.getValue());
                    }
                });
        out.from = out.pages.isEmpty() ? null : own ? "campeao" : "subclasse";
        List<String> fs = pair(spells.get(champion));
        fs = fs != null ? fs : pair(bySubclass(spells).get(sub));
        if (fs != null) {
            out.spells.addAll(fs);
        }
        out.matches = spells.getOrDefault(champion, Map.of()).values().stream().mapToInt(Integer::intValue).sum();
        return out;
    }

    /** What a confirmed player took: the page (five names) and the pair, empty when not read whole. */
    private static class Setup {
        String champion;
        List<String> page = List.of();
        List<String> pair = List.of();
        /** It ended with a support item (the starter or what it becomes). */
        boolean support;
    }

    /** Where the confirmed matches show a champion: with Smite = the jungle, with a support item = support. */
    public DraftPrep.RealLanes lanes(String champion) {
        DraftPrep.RealLanes out = new DraftPrep.RealLanes();
        for (Setup s : setups()) {
            if (s.champion.equals(champion) && !s.pair.isEmpty()) {
                boolean jungle = s.pair.contains(SMITE);
                out.matches++;
                out.jungle += jungle ? 1 : 0;
                out.support += !jungle && s.support ? 1 : 0;
            }
        }
        return out;
    }

    private List<Setup> setups;
    private long setupsAt;
    private static final long SETUPS_MS = 60_000;

    /** The rune pages and pairs of spells of the confirmed players, counted by champion ({@code jungle}: see loadouts). */
    private void count(Map<String, Map<List<String>, Integer>> pages, Map<String, Map<List<String>, Integer>> spells, Boolean jungle) {
        for (Setup s : setups()) {
            if (jungle != null && (s.pair.isEmpty() || s.pair.contains(SMITE) != jungle)) {
                continue;
            }
            if (!s.page.isEmpty()) {
                pages.computeIfAbsent(s.champion, k -> new LinkedHashMap<>()).merge(s.page, 1, Integer::sum);
            }
            if (!s.pair.isEmpty()) {
                spells.computeIfAbsent(s.champion, k -> new LinkedHashMap<>()).merge(s.pair, 1, Integer::sum);
            }
        }
    }

    /** Every confirmed player's setup, read again after a minute (the live match asks for ten at a time). */
    private synchronized List<Setup> setups() {
        long now = System.currentTimeMillis();
        if (setups != null && now - setupsAt < SETUPS_MS) {
            return setups;
        }
        List<Setup> out = new ArrayList<>();
        try {
            Set<String> supportItems = new HashSet<>(jdbc.queryForList("SELECT name FROM item WHERE section = 'preparacao' OR (section = 'evolucao' "
                    + "AND item_group IN (SELECT name FROM item WHERE section = 'preparacao'))", String.class));
            jdbc.query("SELECT campeao, medidas FROM partida_importada_jogador WHERE confirmado = 1", rs -> {
                String champion = rs.getString(1);
                String raw = rs.getString(2);
                if (champion == null || raw == null) {
                    return;
                }
                try {
                    JsonNode gear = JSON.readTree(raw).path("equipamento");
                    Setup s = new Setup();
                    s.champion = champion;
                    List<String> page = names(gear.path("runas"));
                    s.page = page.size() == 5 ? page : List.of();
                    List<String> pair = names(gear.path("feiticos")).stream().sorted().collect(Collectors.toList());
                    s.pair = pair.size() == 2 ? pair : List.of();
                    s.support = names(gear.path("itens")).stream().anyMatch(supportItems::contains);
                    out.add(s);
                } catch (java.io.IOException e) {
                    log.debug("Unreadable measures of a player of {}", champion);
                }
            });
            setups = out;
            setupsAt = now;
        } catch (DataAccessException e) {
            log.debug("No real matches to read the pages from: {}", e.getMessage());   // a copy without that table
            return out;
        }
        return out;
    }

    private static List<String> names(JsonNode list) {
        List<String> out = new ArrayList<>();
        list.forEach(x -> {
            if (x.hasNonNull("nome")) {
                out.add(x.get("nome").asText());
            }
        });
        return out;
    }

    private Map<String, Map<List<String>, Integer>> bySubclass(Map<String, Map<List<String>, Integer>> byChampion) {
        Map<String, Map<List<String>, Integer>> out = new TreeMap<>();
        byChampion.forEach((name, counts) -> {
            Map<List<String>, Integer> to = out.computeIfAbsent(subclass(name), k -> new LinkedHashMap<>());
            counts.forEach((k, n) -> to.merge(k, n, Integer::sum));
        });
        return out;
    }

    private String subclass(String champion) {
        List<String> s = profiles.subclassesOf(champion);
        return s == null || s.isEmpty() ? "" : s.get(0);
    }

    /**
     * The most used pair of spells of where the champion is played most: with Smite only when more than half of its matches
     * had it. A laner's matches spread over several pairs while a jungler's have one, so the plain count gave Smite to
     * champions played mostly in a lane.
     */
    static List<String> pair(Map<List<String>, Integer> counts) {
        if (counts == null) {
            return null;
        }
        int all = counts.values().stream().mapToInt(Integer::intValue).sum();
        int smite = counts.entrySet().stream().filter(e -> e.getKey().contains(SMITE)).mapToInt(Map.Entry::getValue).sum();
        boolean jungle = 2 * smite > all;
        Map<List<String>, Integer> there = new LinkedHashMap<>();
        counts.forEach((k, n) -> {
            if (k.contains(SMITE) == jungle) {
                there.put(k, n);
            }
        });
        return top(there);
    }

    /** The most counted (the first in alphabetical order among equals, so the same matches give the same answer). */
    private static List<String> top(Map<List<String>, Integer> counts) {
        if (counts == null) {
            return null;
        }
        List<String> best = null;
        int n = 0;
        for (Map.Entry<List<String>, Integer> e : counts.entrySet()) {
            if (e.getValue() > n || e.getValue() == n && e.getKey().toString().compareTo(best.toString()) < 0) {
                best = e.getKey();
                n = e.getValue();
            }
        }
        return best;
    }

    private String treeOf(String rune) {
        return runes.catalog().runes.stream().filter(r -> r.name.equals(rune)).map(r -> r.tree).findFirst().orElse(null);
    }

    /** Five names read (the keystone, three of the primary tree, one of the secondary) as a page. */
    private BuildData.RunePage page(List<String> names) {
        if (names == null) {
            return null;
        }
        String primary = treeOf(names.get(1));
        String secondary = treeOf(names.get(4));
        if (primary == null || secondary == null) {
            return null;
        }
        BuildData.RunePage p = new BuildData.RunePage();
        p.primary = primary;
        p.secondary = secondary;
        p.keystone = names.get(0);
        p.primaryRunes = new ArrayList<>(names.subList(1, 4));
        p.secondaryRune = names.get(4);
        return p;
    }
}
