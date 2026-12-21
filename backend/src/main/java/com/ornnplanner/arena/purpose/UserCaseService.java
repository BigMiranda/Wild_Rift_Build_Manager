package com.ornnplanner.arena.purpose;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.draft.MetaStats;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.progressao.ProgressionModel;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.learn.Samples;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import com.ornnplanner.arena.ArenaSetup;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 22, part 6: a user's real case (docs/casos/*.yml): a match read from a screenshot, the champion's first items
 * fixed, and the question of the best boots and last items against that composition, with the items it had. The
 * candidates (the real build, the user's hypothesis, the best of a search in the free slots) fight what the purpose
 * "linha de frente que inicia" asks: surviving the two biggest threats together, starting and holding in the 5 x 5, and
 * the team winning it; at the screenshot's minute with the enemies' items, and at 25 with their likely progression. The
 * single swaps (each of the user's items in place of the real one) and the first purchase are measured too. Champions
 * marked "?" are resolved by their items and the hint, and listed to be confirmed.
 */
@Service
public class UserCaseService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public static class Player {
        public String champion;
        public String raw;
        public boolean confirmed;
        public String lane;
        public List<Long> items = new ArrayList<>();
        public List<String> unknownItems = new ArrayList<>();
    }

    public static class Candidate {
        public String label;
        public List<String> free = new ArrayList<>();
        public List<Long> items = new ArrayList<>();
        /** At the screenshot's minute and at 25 with the enemies' progression. */
        public Map<String, Double> now = new LinkedHashMap<>();
        public Map<String, Double> later = new LinkedHashMap<>();
        public double score;
        public String confidence;
    }

    public static class Report {
        public String question;
        public List<Player> allies = new ArrayList<>();
        public List<Player> enemies = new ArrayList<>();
        public List<String> toConfirm = new ArrayList<>();
        public List<Candidate> candidates = new ArrayList<>();
        public List<String> sentences = new ArrayList<>();
        public String firstPurchase;
        public List<Guide.Node> branch = new ArrayList<>();
        public List<String> notes = new ArrayList<>();
        public int fights;
        public double seconds;
    }

    private final ArenaService arena;
    private final PlannerService planner;
    private final ChampionProfiles profiles;
    private final MetaStats meta;
    private final LeagueService league;
    private final ProgressionService progression;
    private final PurposeService purposes;
    private final com.ornnplanner.seed.RuneCatalog runes;

    public UserCaseService(ArenaService arena, PlannerService planner, ChampionProfiles profiles, MetaStats meta, @Lazy LeagueService league,
                           @Lazy ProgressionService progression, PurposeService purposes, com.ornnplanner.seed.RuneCatalog runes) {
        this.arena = arena;
        this.planner = planner;
        this.profiles = profiles;
        this.meta = meta;
        this.league = league;
        this.progression = progression;
        this.purposes = purposes;
        this.runes = runes;
    }

    /** Settings of a run (the regression test uses fewer seeds and no search). */
    public static class Settings {
        public int seeds = 3;
        public boolean search = true;
        public int searchItems = 8;
        public int searchBoots = 3;
        public boolean later = true;
    }

    @SuppressWarnings("unchecked")
    public Report run(Path caseFile, Settings set) {
        long t0 = System.nanoTime();
        Map<String, Object> c;
        try (InputStream in = Files.newInputStream(caseFile)) {
            c = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalArgumentException("Não li o caso " + caseFile, e);
        }
        Report rep = new Report();
        rep.question = String.valueOf(c.getOrDefault("pergunta_do_usuario", "")).trim();
        Map<String, Long> byName = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> byName.put(norm(i.name), i.id));
        Map<String, Object> match = (Map<String, Object>) c.getOrDefault("partida", Map.of());
        double minute = minutes(String.valueOf(match.getOrDefault("duracao", "21:36")));
        Set<String> taken = new LinkedHashSet<>();
        for (Object o : (List<Object>) c.getOrDefault("aliado", List.of())) {
            rep.allies.add(player((Map<String, Object>) o, byName, taken, rep));
        }
        for (Object o : (List<Object>) c.getOrDefault("inimigo", List.of())) {
            rep.enemies.add(player((Map<String, Object>) o, byName, taken, rep));
        }
        Player me = rep.allies.get(0);
        Map<String, Object> mine = (Map<String, Object>) ((List<Object>) c.get("aliado")).get(0);
        List<Long> fixed = ids((List<Object>) c.getOrDefault("fixo", List.of()), byName, rep);
        BuildRepository.Build base = base(me.champion, (List<Object>) mine.getOrDefault("runas", List.of()), mine);
        // the two biggest threats: the enemies with the most gold (the screenshot's)
        List<Map<String, Object>> enemyRows = (List<Map<String, Object>>) (List<?>) c.get("inimigo");
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < enemyRows.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingDouble(i -> -PurposeModel.num(enemyRows.get(i).get("ouro"), 0)));
        List<Integer> threats = order.subList(0, Math.min(2, order.size()));
        // the candidates
        List<Candidate> cands = new ArrayList<>();
        cands.add(candidate("build real", (List<Object>) c.get("build_real"), fixed, byName, rep));
        cands.add(candidate("hipótese do usuário", (List<Object>) c.get("hipotese_usuario"), fixed, byName, rep));
        if (set.search) {
            cands.addAll(search(me, base, fixed, rep, threats, minute, set));
        }
        int[] fights = {0};
        for (Candidate k : cands) {
            k.now = measure(me, base, k.items, rep, threats, minute, set.seeds, false, fights);
            if (set.later) {
                k.later = measure(me, base, k.items, rep, threats, 25, set.seeds, true, fights);
            }
            k.score = score(k.now) * (set.later ? 0.5 : 1) + (set.later ? 0.5 * score(k.later) : 0);
            k.confidence = rep.toConfirm.isEmpty() ? "média (fichas e IAs)" : "baixa: " + rep.toConfirm.size() + " campeões a confirmar";
        }
        cands.sort(Comparator.comparingDouble((Candidate k) -> -k.score).thenComparing(k -> k.label));
        rep.candidates = cands;
        // the single swaps: each of the user's items in place of the real one
        Candidate real = cands.stream().filter(k -> k.label.equals("build real")).findFirst().orElse(null);
        Candidate hyp = cands.stream().filter(k -> k.label.equals("hipótese do usuário")).findFirst().orElse(null);
        if (real != null && hyp != null) {
            for (int i = 0; i < Math.min(real.free.size(), hyp.free.size()); i++) {
                List<Long> swapped = new ArrayList<>(real.items);
                Long out = byName.get(norm(real.free.get(i)));
                Long in = byName.get(norm(hyp.free.get(i)));
                if (out == null || in == null) {
                    continue;
                }
                swapped.set(swapped.indexOf(out), in);
                Map<String, Double> s = measure(me, base, swapped, rep, threats, minute, set.seeds, false, fights);
                rep.sentences.add(String.format(Locale.ROOT, "%s no lugar de %s: vivo %s s contra %s e %s juntos (era %.1f s); vitória na luta 5 x 5 %s pp; segura %s inimigos.",
                        hyp.free.get(i), real.free.get(i), signed(s.get("vivo_2x1") - real.now.get("vivo_2x1")),
                        rep.enemies.get(threats.get(0)).champion, rep.enemies.get(threats.size() > 1 ? threats.get(1) : threats.get(0)).champion,
                        real.now.get("vivo_2x1"), signed(100 * (s.get("vitoria") - real.now.get("vitoria"))), signed(s.get("segura") - real.now.get("segura"))));
            }
        }
        // the first purchase: which free item of the best candidate first (alone after the fixed ones)
        Candidate best = cands.get(0);
        String firstBest = null;
        double firstTop = Double.NEGATIVE_INFINITY;
        for (String n : best.free) {
            Long id = byName.get(norm(n));
            if (id == null) {
                continue;
            }
            List<Long> just = new ArrayList<>(fixed);
            just.add(id);
            double s = score(measure(me, base, just, rep, threats, minute, set.seeds, false, fights));
            if (s > firstTop) {
                firstTop = s;
                firstBest = n;
            }
        }
        rep.firstPurchase = firstBest;
        // the sentences comparing the candidates
        for (Candidate k : cands) {
            rep.sentences.add(String.format(Locale.ROOT, "%s (%s): nota %.0f; aos %.0f min vive %.1f s contra os dois, segura %.1f, inicia %.0f%%, o time vence %.0f%%%s.",
                    k.label, String.join(", ", k.free), 100 * k.score, minute, k.now.get("vivo_2x1"), k.now.get("segura"),
                    100 * k.now.get("inicia"), 100 * k.now.get("vitoria"),
                    k.later.isEmpty() ? "" : String.format(Locale.ROOT, "; aos 25 com a progressão deles: vive %.1f s, o time vence %.0f%%",
                            k.later.get("vivo_2x1"), 100 * k.later.get("vitoria"))));
        }
        if (hyp != null && cands.get(0) != hyp) {
            Candidate top = cands.get(0);
            rep.sentences.add(String.format(Locale.ROOT, "A hipótese do usuário perde para \"%s\": %s.", top.label, better(top, hyp)));
        }
        // a branch for the guide, when the case asks for it (another candidate than the real build wins)
        if (real != null && cands.get(0) != real) {
            Guide.Node magic = new Guide.Node();
            magic.kind = "condicao";
            magic.cond = new Guide.Condition();
            magic.cond.type = "inimigos_dano";
            magic.cond.value = "magico";
            magic.cond.count = 3;
            Guide.Node pen = new Guide.Node();
            pen.kind = "condicao";
            pen.cond = new Guide.Condition();
            pen.cond.type = "inimigos_mecanica";
            pen.cond.value = "dano_pct_vida";
            pen.note = "caso do usuário: " + caseFile.getFileName();
            pen.then = decisions(cands.get(0).items);
            pen.otherwise = decisions(real.items);
            magic.then.add(pen);
            magic.otherwise = decisions(real.items);
            rep.branch = Guide.normalize(new ArrayList<>(List.of(magic)));
            rep.notes.add("Ramo sugerido para a guia do Ornn: \"3 ou mais inimigos com dano mágico\" e \"inimigos com dano por % da Vida\" → "
                    + cands.get(0).label + ", reconectando ao núcleo nos itens fixos.");
        }
        rep.fights = fights[0];
        rep.seconds = (System.nanoTime() - t0) / 1e9;
        return rep;
    }

    private static String better(Candidate a, Candidate b) {
        List<String> out = new ArrayList<>();
        for (String k : List.of("vivo_2x1", "segura", "inicia", "vitoria")) {
            double d = a.now.getOrDefault(k, 0.0) - b.now.getOrDefault(k, 0.0);
            if (Math.abs(d) > 1e-6) {
                out.add(String.format(Locale.ROOT, "%s %s", k, "vitoria".equals(k) || "inicia".equals(k) ? signed(100 * d) + " pp" : signed(d)));
            }
        }
        return out.isEmpty() ? "as mesmas medidas" : String.join(", ", out);
    }

    /** The measures of one set of the champion's items. */
    Map<String, Double> measure(Player me, BuildRepository.Build base, List<Long> items, Report rep, List<Integer> threats, double minute,
                                int seeds, boolean later, int[] fights) {
        double vivo = 0;
        double segura = 0;
        double inicia = 0;
        double win = 0;
        for (int s = 0; s < seeds; s++) {
            // 1 x 2: the champion against the two biggest threats together
            List<ArenaSetup.Slot> slots = new ArrayList<>();
            slots.add(slot(me, base, items, 0, minute, 4700, 0));
            for (int t = 0; t < threats.size(); t++) {
                Player e = rep.enemies.get(threats.get(t));
                slots.add(slot(e, null, enemyItems(e, rep, minute, later, s), 1, minute, 5300 + 60 * t, (t == 0 ? 1 : -1) * (100 + 40 * s)));
            }
            Samples.Fight row = fight(slots, 20, me.champion);
            fights[0]++;
            vivo += row == null ? 0 : row.measures.getOrDefault("tempo_vivo", 0.0);
            // 5 x 5
            List<ArenaSetup.Slot> team = new ArrayList<>();
            for (int i = 0; i < rep.allies.size(); i++) {
                Player a = rep.allies.get(i);
                team.add(i == 0 ? slot(me, base, items, 0, minute, 4600, 0)
                        : slot(a, null, later ? enemyItems(a, rep, minute, true, s) : a.items, 0, minute, 4450 - 40 * i, (i % 2 == 0 ? 1 : -1) * (120.0 + 50 * i + 20 * s)));
            }
            for (int i = 0; i < rep.enemies.size(); i++) {
                Player e = rep.enemies.get(i);
                team.add(slot(e, null, enemyItems(e, rep, minute, later, s), 1, minute, 5400 + 40 * i, (i % 2 == 0 ? 1 : -1) * (120.0 + 50 * i + 20 * s)));
            }
            ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
            sc.fighters = team;
            sc.duration = 30;
            List<Samples.Fight> rows = java.util.Collections.synchronizedList(new ArrayList<>());
            ArenaModel.Result res = arena.runMeasured(sc, rows::add);
            fights[0]++;
            Samples.Fight mine = rows.stream().filter(r -> r.team == 0 && me.champion.equals(r.champion)).findFirst().orElse(null);
            if (mine != null) {
                double len = Math.max(1e-6, mine.measures.getOrDefault("duracao", 30.0));
                segura += mine.measures.getOrDefault("segura", 0.0) / len;
                inicia += mine.measures.getOrDefault("iniciou", 0.0);
            }
            win += res.winner == 0 ? 1 : res.winner == -1 ? 0.5 : 0;
        }
        Map<String, Double> out = new LinkedHashMap<>();
        out.put("vivo_2x1", vivo / seeds);
        out.put("segura", segura / seeds);
        out.put("inicia", inicia / seeds);
        out.put("vitoria", win / seeds);
        return out;
    }

    /** A candidate's score: surviving the two (of 20 s), holding (2 enemies = 1), starting and the team winning. */
    static double score(Map<String, Double> m) {
        if (m == null || m.isEmpty()) {
            return 0;
        }
        return 0.35 * Math.min(1, m.get("vivo_2x1") / 20) + 0.25 * m.get("vitoria") + 0.2 * Math.min(1, m.get("segura") / 2) + 0.2 * m.get("inicia");
    }

    private Samples.Fight fight(List<ArenaSetup.Slot> slots, double duration, String champion) {
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = slots;
        sc.duration = duration;
        List<Samples.Fight> rows = java.util.Collections.synchronizedList(new ArrayList<>());
        arena.runMeasured(sc, rows::add);
        return rows.stream().filter(r -> r.team == 0 && champion.equals(r.champion)).findFirst().orElse(null);
    }

    /** An enemy's items: the screenshot's, or (later) its likely progression from them to 25. */
    private List<Long> enemyItems(Player e, Report rep, double minute, boolean later, int seed) {
        if (!later) {
            return e.items;
        }
        try {
            List<String> others = new ArrayList<>();
            rep.allies.forEach(a -> others.add(a.champion));
            List<ProgressionModel.Sample> s = progression.sample(e.champion, e.items, List.of(), others, null, 25, 1, 1000L + seed);
            return s.isEmpty() || s.get(0).items.isEmpty() ? e.items : new ArrayList<>(s.get(0).items);
        } catch (RuntimeException ex) {
            return e.items;
        }
    }

    private ArenaSetup.Slot slot(Player p, BuildRepository.Build base, List<Long> items, int team, double minute, double x, double y) {
        ArenaSetup.Slot s = new ArenaSetup.Slot();
        s.team = team;
        BuildRepository.Build b = base != null ? base : JSON.convertValue(league.base(p.champion), BuildRepository.Build.class);
        b.id = null;
        s.build = b;
        s.minute = minute;
        s.holdItems = new ArrayList<>(items);
        s.brain = "auto";
        s.x = x;
        s.y = y;
        return s;
    }

    /** The search in the free slots: tier-3 boots x pairs of the shop's items that serve the champion's purpose best. */
    private List<Candidate> search(Player me, BuildRepository.Build base, List<Long> fixed, Report rep, List<Integer> threats, double minute, Settings set) {
        String purpose = "linha_de_frente_que_inicia";
        PurposeModel.Champion c = purposes.champion(me.champion);
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        List<Model.ItemDef> boots = new ArrayList<>();
        List<Model.ItemDef> finished = new ArrayList<>();
        for (Model.ItemDef d : items.values()) {
            if (fixed.contains(d.id)) {
                continue;
            }
            if (d.boots() && d.cost >= 900) {
                boots.add(d);
            } else if ("aprimorado".equals(d.section) && !d.boots()) {
                finished.add(d);
            }
        }
        Comparator<Model.ItemDef> worth = Comparator.comparingDouble(d -> -purposes.model().read(c, purpose, purposes.item(d), purposes.prices()).efficiency);
        boots.sort(worth.thenComparing(d -> d.name));
        finished.sort(worth.thenComparing(d -> d.name));
        List<Model.ItemDef> b = boots.subList(0, Math.min(set.searchBoots, boots.size()));
        List<Model.ItemDef> f = finished.subList(0, Math.min(set.searchItems, finished.size()));
        List<Candidate> all = new ArrayList<>();
        int[] fights = {0};
        for (Model.ItemDef bt : b) {
            for (int i = 0; i < f.size(); i++) {
                for (int j = i + 1; j < f.size(); j++) {
                    Candidate k = new Candidate();
                    k.label = "busca";
                    k.free = List.of(bt.name, f.get(i).name, f.get(j).name);
                    k.items = new ArrayList<>(fixed);
                    k.items.addAll(List.of(bt.id, f.get(i).id, f.get(j).id));
                    k.score = score(measure(me, base, k.items, rep, threats, minute, 1, false, fights));
                    all.add(k);
                }
            }
        }
        all.sort(Comparator.comparingDouble((Candidate k) -> -k.score).thenComparing(k -> String.join(",", k.free)));
        List<Candidate> top = new ArrayList<>(all.subList(0, Math.min(2, all.size())));
        for (int i = 0; i < top.size(); i++) {
            top.get(i).label = "busca " + (i + 1);
        }
        rep.notes.add(String.format(Locale.ROOT, "Busca nos 3 espaços livres: %d botas x %d pares de itens (os que mais servem ao propósito), %d lutas de triagem.",
                b.size(), f.size() * (f.size() - 1) / 2, fights[0]));
        return top;
    }

    private Candidate candidate(String label, List<Object> free, List<Long> fixed, Map<String, Long> byName, Report rep) {
        Candidate k = new Candidate();
        k.label = label;
        k.items = new ArrayList<>(fixed);
        for (Object o : free == null ? List.of() : free) {
            k.free.add(String.valueOf(o));
            Long id = byName.get(norm(String.valueOf(o)));
            if (id == null) {
                rep.notes.add("Item não achado na loja: " + o);
            } else {
                k.items.add(id);
            }
        }
        return k;
    }

    private List<Long> ids(List<Object> names, Map<String, Long> byName, Report rep) {
        List<Long> out = new ArrayList<>();
        for (Object o : names) {
            Long id = byName.get(norm(String.valueOf(o)));
            if (id == null) {
                rep.notes.add("Item não achado na loja: " + o);
            } else {
                out.add(id);
            }
        }
        return out;
    }

    /** A player of the case: its champion (named, probable, or resolved by its items and hint) and its items. */
    @SuppressWarnings("unchecked")
    private Player player(Map<String, Object> row, Map<String, Long> byName, Set<String> taken, Report rep) {
        Player p = new Player();
        p.raw = String.valueOf(row.get("campeao"));
        for (Object o : (List<Object>) row.getOrDefault("itens", List.of())) {
            Long id = byName.get(norm(String.valueOf(o)));
            if (id == null) {
                p.unknownItems.add(String.valueOf(o));
            } else if (!p.items.contains(id)) {
                p.items.add(id);
            }
        }
        String clean = p.raw.replaceAll("\\(.*?\\)", "").replace("?", "").trim();
        if (!clean.isEmpty() && profiles.of(clean) != null) {
            p.champion = profiles.of(clean).name;
            p.confirmed = !p.raw.contains("provável") && !p.raw.contains("?");
        } else {
            String probable = p.raw.matches(".*provável ([^)]+)\\).*") ? p.raw.replaceAll(".*provável ([^)]+)\\).*", "$1").trim() : null;
            if (probable != null && profiles.of(probable) != null) {
                p.champion = profiles.of(probable).name;
            } else {
                p.champion = resolve(p, taken);
            }
        }
        if (!p.confirmed) {
            rep.toConfirm.add(p.raw + " → " + p.champion);
        }
        taken.add(p.champion);
        return p;
    }

    /** A champion for a "?": the class of the hint (tank, mage) or of its items' damage, the most present in the meta. */
    private String resolve(Player p, Set<String> taken) {
        String hint = p.raw.toLowerCase(Locale.ROOT);
        double phys = 0;
        double mag = 0;
        Map<String, Double> prices = planner.referenceData().statPrices;
        for (Long id : p.items) {
            Model.ItemDef d = planner.referenceData().items.get(id);
            if (d == null) {
                continue;
            }
            for (Model.StatLine l : d.stats) {
                double g = (l.value == null ? 0 : l.value) * prices.getOrDefault(l.type, 0.0);
                if ("Ability Power".equals(l.type)) {
                    mag += g;
                } else if ("Attack Damage".equals(l.type) || (l.type != null && l.type.contains("Armor Penetration"))) {
                    phys += g;
                }
            }
        }
        String cls = hint.contains("tanque") ? "Tanque" : hint.contains("mago") ? "Mago" : mag > phys ? "Mago" : "Assassino";
        Map<String, Map<String, com.ornnplanner.arena.draft.DraftModel.Meta>> m = meta.of(null);
        String best = null;
        double top = -1;
        for (ChampionProfiles.Profile pr : profiles.all()) {
            if (taken.contains(pr.name) || !profiles.classesOf(pr.name).contains(cls)) {
                continue;
            }
            double pres = 0;
            for (com.ornnplanner.arena.draft.DraftModel.Meta x : m.getOrDefault(pr.name, Map.of()).values()) {
                pres = Math.max(pres, x.presence);
            }
            if (pres > top || pres == top && best != null && pr.name.compareTo(best) < 0) {
                top = pres;
                best = pr.name;
            }
        }
        return best == null ? "Garen" : best;
    }

    private BuildRepository.Build base(String champion, List<Object> runeNames, Map<String, Object> row) {
        BuildRepository.Build b = JSON.convertValue(league.base(champion), BuildRepository.Build.class);
        b.id = null;
        b.name = champion + " (caso)";
        if (!runeNames.isEmpty()) {
            BuildRepository.RunePage page = new BuildRepository.RunePage();
            List<String> names = new ArrayList<>();
            for (Object o : runeNames) {
                names.add(runeName(String.valueOf(o)));
            }
            page.keystone = names.get(0);
            page.primaryRunes = new ArrayList<>(names.subList(1, Math.max(1, names.size() - 1)));
            page.secondaryRune = names.size() > 1 ? names.get(names.size() - 1) : null;
            if (b.runePage != null) {
                page.primary = b.runePage.primary;
                page.secondary = b.runePage.secondary;
            }
            b.runePage = page;
        }
        return b;
    }

    /** A rune's catalog name from the case's (the start is enough: "Fertilizador" = "Fertilizador Ixtalense"). */
    private String runeName(String raw) {
        for (com.ornnplanner.seed.RuneCatalog.Rune r : runes.catalog().keystones) {
            if (r.name.startsWith(raw)) {
                return r.name;
            }
        }
        for (com.ornnplanner.seed.RuneCatalog.Rune r : runes.catalog().runes) {
            if (r.name.startsWith(raw)) {
                return r.name;
            }
        }
        return raw;
    }

    private List<Guide.Node> decisions(List<Long> items) {
        List<Guide.Node> out = new ArrayList<>();
        for (Long id : items) {
            Model.ItemDef d = planner.referenceData().items.get(id);
            Guide.Node n = new Guide.Node();
            n.decision = d != null && d.boots() ? "bota" : "item";
            n.itemId = id;
            out.add(n);
        }
        return out;
    }

    static double minutes(String mmss) {
        String[] p = mmss.split(":");
        try {
            return Integer.parseInt(p[0].trim()) + (p.length > 1 ? Integer.parseInt(p[1].trim()) / 60.0 : 0);
        } catch (NumberFormatException e) {
            return 20;
        }
    }

    static String norm(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    static String signed(double v) {
        return (v >= 0 ? "+" : "") + String.format(Locale.ROOT, "%.1f", v);
    }
}
