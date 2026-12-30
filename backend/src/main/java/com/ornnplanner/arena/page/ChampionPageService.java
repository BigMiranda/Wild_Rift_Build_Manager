package com.ornnplanner.arena.page;

import com.ornnplanner.arena.guide.ChampionExamples;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.seed.SeedYaml;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The champion's page (docs/reconstrucao.md): everything that answers "what do I build, and when does it change" in one
 * answer. Each archetype of the champion's track is a path (the trunk of the real builds, its rune page and spells) with
 * the swaps the enemy team asks for; a swap only exists while its hypothesis ({@code quando_muda_<patch>.yml}) holds in
 * the real matches. Counts only: nothing here names a match or a player. Kept until a match or a correction changes.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ChampionPageService {

    /** A hypothesis with its reading. */
    public static class Rule {
        public String chave;
        public int aPartirDe;
        public List<String> arquetipos = new ArrayList<>();
        public boolean vale;
        public int builds;
        public double z;
        public List<SituationModel.Point> pontos = new ArrayList<>();
    }

    public static class Item {
        public long id;
        /** The part of the archetype's builds with it (the champion's own weigh more), and in how many of its own. */
        public double parte;
        public int proprias;
        public boolean nucleo;
        public boolean bota;
    }

    public static class Swap {
        public long sai;
        public long entra;
    }

    public static class Change {
        public String regra;
        public List<Swap> trocas = new ArrayList<>();
        /** The build already has what the situation asks for. */
        public List<Long> jaTem = new ArrayList<>();
    }

    public static class Path {
        public String arquetipo;
        public String nome;
        public double parte;
        public int proprias;
        public int doArquetipo;
        public List<Item> itens = new ArrayList<>();
        /** The next items of the archetype, for who wants to change one. */
        public List<Item> alternativas = new ArrayList<>();
        public List<Change> muda = new ArrayList<>();
        public BuildData.Build build;
    }

    public static class Page {
        public String codigo;
        public String nome;
        public String classe;
        public List<String> subclasses = new ArrayList<>();
        public List<String> rotas = new ArrayList<>();
        public String dano;
        public List<String> tem = new ArrayList<>();
        /** reais | subclasse | classe | usuario | sem (TrackModel). */
        public String origem;
        public int builds;
        /** The user's own among them (never exported). */
        public int minhas;
        public String runasDe;
        public List<Path> caminhos = new ArrayList<>();
    }

    private final TrackService tracks;
    private final PlannerService planner;
    private final GuideService guides;
    private final ChampionExamples examples;
    private final ChampionCatalog champions;
    private final com.ornnplanner.arena.guide.ClassificationService corrections;
    private final Map<String, Object> seed;
    private final boolean warm;
    private String keptKey;
    private List<Rule> rules = List.of();
    private Map<String, Page> pages = Map.of();

    public ChampionPageService(TrackService tracks, PlannerService planner, GuideService guides, ChampionExamples examples,
                               ChampionCatalog champions, com.ornnplanner.arena.guide.ClassificationService corrections,
                               @Value("${planner.seed.changes:classpath:seed/quando_muda_7_3h.yml}") Resource file,
                               @Value("${planner.pages.warm:false}") boolean warm) {
        this.warm = warm;
        this.corrections = corrections;
        this.tracks = tracks;
        this.planner = planner;
        this.guides = guides;
        this.examples = examples;
        this.champions = champions;
        this.seed = SeedYaml.load(file);
    }

    /** The first reading takes half a minute (the profiles and every real build): it starts with the app. */
    @EventListener(ApplicationReadyEvent.class)
    public void warm() {
        if (!warm) {
            return;
        }
        Thread t = new Thread(() -> {
            try {
                page("");
            } catch (RuntimeException e) {
                // the screen asks again and shows the error
            }
        }, "pagina-do-campeao");
        t.setDaemon(true);
        t.start();
    }

    public synchronized Page page(String code) {
        refresh();
        return pages.get(code);
    }

    /** Every page and the hypotheses, read together; the same lists until something changes. */
    public static class All {
        public List<Page> pages;
        public List<Rule> rules;
    }

    public synchronized All all() {
        refresh();
        All a = new All();
        a.pages = List.copyOf(pages.values());
        a.rules = rules;
        return a;
    }

    /** The grid: each champion with its first path's items, and the hypotheses as they stand. */
    public synchronized Map<String, Object> index() {
        refresh();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Page p : pages.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("codigo", p.codigo);
            m.put("nome", p.nome);
            m.put("classe", p.classe);
            m.put("rotas", p.rotas);
            m.put("dano", p.dano);
            m.put("tem", p.tem);
            m.put("origem", p.origem);
            m.put("builds", p.builds);
            m.put("minhas", p.minhas);
            m.put("caminhos", p.caminhos.stream().map(c -> c.nome).collect(Collectors.toList()));
            m.put("itens", p.caminhos.isEmpty() ? List.of()
                    : p.caminhos.get(0).itens.stream().map(i -> i.id).collect(Collectors.toList()));
            list.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("patch", champions.patch());
        out.put("partidas", tracks.realBuilds().stream().map(b -> b.match).distinct().count());
        out.put("builds", tracks.realBuilds().size());
        out.put("campeoes", list);
        out.put("regras", rules);
        return out;
    }

    // ------------------------------------------------------------------ building

    /** The shop as the rules read it. */
    private static class Shop {
        final Map<String, Model.ItemDef> byName = new HashMap<>();
        final Set<String> boots = new HashSet<>();
        final Set<String> parts = new HashSet<>();
        final Map<String, List<String>> groups = new HashMap<>();

        Shop(Iterable<Model.ItemDef> items) {
            for (Model.ItemDef i : items) {
                byName.put(i.name, i);
                if (i.boots()) {
                    boots.add(i.name);
                }
                if (!i.finished()) {
                    parts.add(i.name);
                }
                if (i.exclusiveGroups != null && !i.exclusiveGroups.isEmpty()) {
                    groups.put(i.name, i.exclusiveGroups);
                }
            }
        }

        boolean stat(String item, String part) {
            return byName.get(item).stats.stream().anyMatch(l -> l.type != null && l.type.contains(part));
        }

        boolean armor(String item) {
            return byName.get(item).stats.stream().anyMatch(l -> "Armor".equals(l.type));
        }

        boolean mr(String item) {
            return byName.get(item).stats.stream().anyMatch(l -> "Magic Resistance".equals(l.type));
        }

        boolean says(String item, String text) {
            return byName.get(item).passives.stream().anyMatch(p -> p.text != null && p.text.contains(text));
        }
    }

    private void refresh() {
        String key = tracks.key() + "|" + corrections.version();
        if (key.equals(keptKey)) {
            return;
        }
        Shop shop = new Shop(planner.referenceData().items.values());
        rules = readRules(shop);
        Map<String, ChampionExamples.Example> known = new HashMap<>();
        examples.all().forEach(x -> known.put(x.campeao, x));
        Map<String, Page> out = new LinkedHashMap<>();
        for (Map<String, Object> c : champions.summaries()) {
            String name = String.valueOf(c.get("nome"));
            Page p = pageOf(name, String.valueOf(c.get("code")), tracks.track(name), known.get(name), shop);
            out.put(p.codigo, p);
        }
        pages = out;
        keptKey = key;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> seedRules() {
        return (List<Map<String, Object>>) seed.get("regras");
    }

    private static int num(Object o, int d) {
        return o instanceof Number ? ((Number) o).intValue() : d;
    }

    @SuppressWarnings("unchecked")
    private List<Rule> readRules(Shop shop) {
        List<TrackModel.RealBuild> builds = tracks.realBuilds();
        Map<String, List<TrackModel.RealBuild>> sides = new HashMap<>();
        builds.forEach(b -> sides.computeIfAbsent(b.match + b.side, k -> new ArrayList<>()).add(b));
        Map<Long, Set<String>> sidesOf = new HashMap<>();
        builds.forEach(b -> sidesOf.computeIfAbsent(b.match, k -> new HashSet<>()).add(b.side));
        Map<String, Guide.Enemy> enemies = new HashMap<>();
        List<Rule> out = new ArrayList<>();
        for (Map<String, Object> s : seedRules()) {
            Rule r = new Rule();
            r.chave = String.valueOf(s.get("chave"));
            r.aPartirDe = num(s.get("a_partir_de"), 3);
            r.arquetipos = (List<String>) s.getOrDefault("arquetipos", List.of());
            Map<String, String> kind = (Map<String, String>) s.get("inimigo");
            List<SituationModel.Obs> obs = new ArrayList<>();
            for (TrackModel.RealBuild b : builds) {
                if (!r.arquetipos.isEmpty() && !r.arquetipos.contains(b.archetype)) {
                    continue;
                }
                List<TrackModel.RealBuild> other = sidesOf.get(b.match).stream().filter(x -> !x.equals(b.side))
                        .flatMap(x -> sides.get(b.match + x).stream()).collect(Collectors.toList());
                Double v = other.size() < 5 ? null : measure(s, b.items, shop);
                if (v == null) {
                    continue;
                }
                int n = (int) other.stream().filter(o -> isOf(enemies.computeIfAbsent(o.champion, guides::enemyOfChampion), kind)).count();
                obs.add(new SituationModel.Obs(b.match + b.side, b.archetype, n, v));
            }
            SituationModel.Reading x = SituationModel.read(r.chave, obs, num(seed.get("sorteios"), 400),
                    ((Number) seed.getOrDefault("z_minimo", 2.5)).doubleValue(), num(seed.get("minimo_builds"), 150));
            r.vale = x.holds;
            r.builds = x.builds;
            r.z = x.z;
            r.pontos = x.points;
            out.add(r);
        }
        return out;
    }

    private static boolean isOf(Guide.Enemy e, Map<String, String> kind) {
        if (kind.containsKey("dano")) {
            return kind.get("dano").equals(e.damage);
        }
        if (kind.containsKey("tem")) {
            return e.mechanics != null && e.mechanics.contains(kind.get("tem"));
        }
        return kind.get("classe").equals(e.championClass);
    }

    /** The measure of a rule on one build (null = it says nothing: no defensive item at all). */
    private static Double measure(Map<String, Object> rule, List<String> items, Shop shop) {
        switch (String.valueOf(rule.get("papel"))) {
            case "rm_sobre_armadura":
                double armor = 0;
                double mr = 0;
                for (String i : items) {
                    armor += shop.armor(i) ? shop.byName.get(i).cost : 0;
                    mr += shop.mr(i) ? shop.byName.get(i).cost : 0;
                }
                return armor + mr <= 0 ? null : mr / (armor + mr);
            case "corta_cura":
                return items.stream().anyMatch(i -> shop.says(i, String.valueOf(rule.get("texto")))) ? 1.0 : 0.0;
            case "penetracao":
                return items.stream().anyMatch(i -> shop.stat(i, "Penetration")) ? 1.0 : 0.0;
            default:
                throw new IllegalStateException("papel desconhecido: " + rule.get("papel"));
        }
    }

    private Page pageOf(String name, String code, TrackModel.Track t, ChampionExamples.Example x, Shop shop) {
        Page p = new Page();
        p.codigo = code;
        p.nome = name;
        if (x != null) {
            p.classe = x.classe;
            p.subclasses = x.subclasses;
            p.rotas = x.rotas;
            p.dano = x.dano;
            p.tem = x.tem;
            p.runasDe = x.previa == null ? null : x.previa.runasDe;
        }
        if (t == null) {
            p.origem = TrackModel.NONE;
            return p;
        }
        p.origem = t.origin;
        p.builds = t.builds;
        p.minhas = t.mine.values().stream().mapToInt(Integer::intValue).sum();
        for (TrackModel.Lane l : t.lanes) {
            List<String> trunk = TrackModel.trunk(l, shop.boots, shop.parts, shop.groups, tracks.settings());
            if (trunk.isEmpty()) {
                continue;
            }
            Path c = new Path();
            c.arquetipo = l.archetype;
            c.nome = tracks.archetypeNames().getOrDefault(l.archetype, l.archetype);
            c.parte = l.share;
            c.proprias = l.ownBuilds;
            c.doArquetipo = l.poolBuilds;
            Map<String, TrackModel.ItemShare> shares = new HashMap<>();
            l.items.forEach(i -> shares.put(i.name, i));
            trunk.forEach(i -> c.itens.add(item(i, l, shares.get(i), shop)));
            List<TrackModel.ItemShare> order = new ArrayList<>(l.items);
            if (l.ownBuilds >= tracks.settings().minBuilds) {
                order.sort(Comparator.comparingInt((TrackModel.ItemShare i) -> -i.own));
            }
            order.stream().filter(i -> !trunk.contains(i.name) && !shop.parts.contains(i.name)).limit(6)
                    .forEach(i -> c.alternativas.add(item(i.name, l, i, shop)));
            c.muda = changes(l, trunk, order.stream().map(i -> i.name).collect(Collectors.toList()), shop);
            c.build = build(name, code, c, x);
            p.caminhos.add(c);
        }
        return p;
    }

    private static Item item(String name, TrackModel.Lane l, TrackModel.ItemShare s, Shop shop) {
        Item i = new Item();
        i.id = shop.byName.get(name).id;
        i.parte = s == null ? 0 : s.share;
        i.proprias = s == null ? 0 : s.own;
        i.nucleo = l.core.contains(name);
        i.bota = shop.boots.contains(name);
        return i;
    }

    private List<Change> changes(TrackModel.Lane l, List<String> trunk, List<String> order, Shop shop) {
        List<Change> out = new ArrayList<>();
        for (int k = 0; k < rules.size(); k++) {
            Rule r = rules.get(k);
            Map<String, Object> s = seedRules().get(k);
            if (!r.vale || !r.arquetipos.isEmpty() && !r.arquetipos.contains(l.archetype)) {
                continue;
            }
            Predicate<String> gives;
            Predicate<String> yields;
            switch (String.valueOf(s.get("papel"))) {
                case "rm_sobre_armadura":
                    gives = shop::mr;
                    yields = shop::armor;
                    break;
                case "corta_cura":
                    gives = i -> shop.says(i, String.valueOf(s.get("texto")));
                    yields = i -> !shop.boots.contains(i);
                    break;
                default:
                    gives = i -> shop.stat(i, "Penetration");
                    yields = i -> true;
            }
            Change c = new Change();
            c.regra = r.chave;
            trunk.stream().filter(gives).forEach(i -> c.jaTem.add(shop.byName.get(i).id));
            boolean oneIsEnough = !"rm_sobre_armadura".equals(s.get("papel"));
            if (!oneIsEnough || c.jaTem.isEmpty()) {
                for (SituationModel.Swap w : SituationModel.swaps(trunk, l.core, order, gives, yields, shop.boots, shop.parts, shop.groups)) {
                    Swap v = new Swap();
                    v.sai = shop.byName.get(w.out).id;
                    v.entra = shop.byName.get(w.in).id;
                    c.trocas.add(v);
                }
            }
            if (!c.trocas.isEmpty() || !c.jaTem.isEmpty()) {
                out.add(c);
            }
        }
        return out;
    }

    /** The path as a build any screen opens: the counted rune page and spells, at the default pace. */
    private static BuildData.Build build(String name, String code, Path c, ChampionExamples.Example x) {
        BuildData.Build b = new BuildData.Build();
        b.name = name + " · " + c.nome;
        b.unitCode = code;
        b.goldPerMin = 700;
        b.xpPerMin = 700;
        b.assumeHalfItems = true;
        b.assumeSmallItems = true;
        b.steps = new ArrayList<>();
        c.itens.forEach(i -> b.steps.add(new BuildData.Step(i.id, true)));
        if (x != null && x.previa != null) {
            b.runePage = x.previa.runePage;
            b.spells = x.previa.feiticos;
        }
        return b;
    }
}
