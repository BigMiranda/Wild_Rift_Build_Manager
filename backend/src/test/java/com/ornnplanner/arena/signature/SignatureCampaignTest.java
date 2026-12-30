package com.ornnplanner.arena.signature;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaSetup;
import com.ornnplanner.arena.league.Imprint;
import com.ornnplanner.arena.league.ImprintService;
import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

/**
 * Rodada 40: the campaign of the signatures (opt-in), over a <b>copy</b> of the database. Every fight is a line of
 * {@code campaign.out}, named by who fought with which items and by the imprint of their numbers: a stopped run goes on
 * where it was, a run of another patch only fights who changed, and any moment's file already writes a seed (the
 * rounds go through every champion before the next one). A file {@code <campaign.out>.pausa} stops it.
 *
 * <pre>./mvnw test -Dtest=SignatureCampaignTest -Dcampaign.db=copy.db -Dcampaign.out=celulas.jsonl
 *   [-Dcampaign.write=src/main/resources/seed/assinatura_medida_7_3i.yml -Dcampaign.threads=6 -Dcampaign.minutes=120
 *    -Dcampaign.champions=Ornn,Jinx]</pre>
 */
@SpringBootTest(properties = {"server.port=0", "spring.datasource.hikari.maximum-pool-size=12"})   // the fights only read
@EnabledIfSystemProperty(named = "campaign.db", matches = ".+")
class SignatureCampaignTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> DEFENSE = Set.of("Max Health", "Armor", "Magic Resistance");
    private static final Set<String> OFFENSE = Set.of("Attack Damage", "Ability Power", "% Attack Speed", "% Critical Rate",
            "Armor Penetration", "% Armor Penetration", "Magic Penetration", "% Magic Penetration");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("planner.db-path", () -> System.getProperty("campaign.db"));
    }

    @Autowired
    SignatureFights fights;
    @Autowired
    com.ornnplanner.arena.fight.ChampionProfiles profiles;
    @Autowired
    TrackService tracks;
    @Autowired
    PlannerService planner;
    @Autowired
    ImprintService imprints;

    private final Map<String, Object> known = new ConcurrentHashMap<>();
    private final Map<String, Arena.Input> ready = new ConcurrentHashMap<>();
    private final Map<String, String> prints = new ConcurrentHashMap<>();
    private final Map<Long, Model.ItemDef> items = new LinkedHashMap<>();
    private final Map<String, Model.ItemDef> byName = new LinkedHashMap<>();
    private BufferedWriter out;
    private Path pause;
    private long until;
    private Imprint.Catalog catalog;
    private Map<String, Object> plan;
    private double at;
    private int samples;

    /** A champion with what it holds: the items of a draw, one more or one less. */
    private class Held {
        final String champion;
        final double minute;
        final int sample;
        final List<Long> held;
        final double stacked;
        final long extra;
        final String key;

        Held(String champion, double minute, int sample, List<Long> held, long extra, double stacked) {
            this.champion = champion;
            this.minute = minute;
            this.sample = sample;
            this.held = held;
            this.extra = extra;
            this.stacked = stacked;
            this.key = champion + "|" + (int) minute + "|" + sample + "|" + held + (stacked > 0 ? "+" + stacked : "");
        }

        ArenaSetup.Slot slot() {
            ArenaSetup.Slot s = fights.slot(champion, minute, sample);
            s.holdItems = new ArrayList<>(held);
            return stacked > 0 ? fights.with(s, extra, stacked) : s;
        }

        /** Its key with the imprint of every number it fights with. */
        String full() {
            return key + "#" + prints.computeIfAbsent(champion + held, k -> {
                Imprint.Loadout l = new Imprint.Loadout();
                Imprint.Loadout own = imprints.loadout(champion);
                l.runes = own.runes;
                l.spells = own.spells;
                held.forEach(i -> l.items.add(items.get(i).name));
                Imprint p = Imprint.of(champion, catalog, l);
                return Integer.toHexString(new TreeMap<>(Map.of("a", String.valueOf(p.sheet), "b", p.stats, "c", p.items, "d", p.runes, "e", p.spells)).toString().hashCode());
            });
        }

        Arena.Input ready(int team) {
            return ready.computeIfAbsent(key + "@" + team, k -> fights.ready(slot(), team));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void campaign() throws Exception {
        plan = SignatureFights.map(fights.seed().get("campanha"));
        at = SignatureFights.num(plan.get("minuto"));
        samples = (int) SignatureFights.num(fights.seed().get("amostras"));
        planner.referenceData().items.values().forEach(i -> {
            items.put(i.id, i);
            byName.put(i.name, i);
        });
        catalog = imprints.catalog(imprints.currentPatch());
        Path file = Paths.get(System.getProperty("campaign.out", "target/assinatura/campanha.jsonl"));
        Files.createDirectories(file.toAbsolutePath().getParent());
        pause = Paths.get(file + ".pausa");
        until = System.currentTimeMillis() + (long) (Double.parseDouble(System.getProperty("campaign.minutes", "600")) * 60000);
        if (Files.exists(file)) {
            for (String l : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (l.endsWith("}")) {   // a line cut by a kill is fought again
                    Map<String, Object> m = JSON.readValue(l, Map.class);
                    known.put(String.valueOf(m.get("k")), m.get("v"));
                }
            }
        }
        String only = System.getProperty("campaign.champions");
        List<String> champions = only != null ? Arrays.asList(only.split(",")) : profiles.all().stream().map(p -> p.name).sorted().collect(Collectors.toList());
        List<String> rivals = (List<String>) plan.get("adversarios");
        List<List<String>> teams = teams((int) SignatureFights.num(plan.get("times")));
        out = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        ExecutorService pool = Executors.newFixedThreadPool(Integer.getInteger("campaign.threads", 6));
        long t0 = System.currentTimeMillis();
        try {
            // 1. everyone's signature
            List<Callable<Void>> jobs = new ArrayList<>();
            for (int k = 0; k < samples; k++) {
                for (Object minute : (List<?>) fights.seed().get("minutos")) {
                    for (String c : champions) {
                        int s = k;
                        jobs.add(() -> cell(drawn(c, SignatureFights.num(minute), s)));
                    }
                }
            }
            Set<String> others = new LinkedHashSet<>(rivals);
            teams.forEach(others::addAll);
            for (String c : others) {
                for (int k = 0; k < samples; k++) {
                    int s = k;
                    jobs.add(() -> cell(drawn(c, at, s)));
                }
            }
            run(pool, jobs, "assinaturas", t0);
            // 2. with and without each candidate
            Map<String, List<String>> defense = new LinkedHashMap<>();
            Map<String, List<String>> damage = new LinkedHashMap<>();
            jobs = new ArrayList<>();
            int least = (int) SignatureFights.num(plan.get("minimo_de_itens"));
            for (String c : champions) {
                List<String> all = candidates(c);
                List<String> d = all.stream().filter(i -> gives(i, DEFENSE)).collect(Collectors.toList());
                List<String> o = all.stream().filter(i -> gives(i, OFFENSE)).collect(Collectors.toList());
                defense.put(c, d.size() < least ? List.of() : d);
                damage.put(c, o.size() < least ? List.of() : o);
                Set<String> both = new LinkedHashSet<>(defense.get(c));
                both.addAll(damage.get(c));
                for (int k = 0; k < samples; k++) {
                    for (String i : both) {
                        for (Held h : pair(c, k, i)) {
                            jobs.add(() -> cell(h));
                        }
                    }
                }
            }
            run(pool, jobs, "itens", t0);
            // 3. the fights that check it: a team (or a rival) at a time through every champion
            for (int half = 0; half < samples; half += 2) {
                for (int o = 0; o < Math.max(teams.size(), rivals.size()); o++) {
                    jobs = new ArrayList<>();
                    for (String c : champions) {
                        for (int k = half; k < Math.min(samples, half + 2); k++) {
                            for (String i : defense.get(c)) {
                                for (Held h : pair(c, k, i)) {
                                    if (o < teams.size()) {
                                        List<Held> foes = foes(teams.get(o), k);
                                        jobs.add(() -> stands(h, foes));
                                    }
                                }
                            }
                            for (String i : damage.get(c)) {
                                for (Held h : pair(c, k, i)) {
                                    if (o < rivals.size()) {
                                        Held foe = drawn(rivals.get(o), at, k);
                                        jobs.add(() -> duel(h, foe));
                                    }
                                }
                            }
                        }
                    }
                    run(pool, jobs, "lutas " + (half / 2 + 1) + "/" + samples / 2 + " time " + (o + 1), t0);
                }
            }
            if (System.getProperty("campaign.write") != null) {
                write(Paths.get(System.getProperty("campaign.write")), champions, defense, damage, teams, rivals);
            }
        } finally {
            pool.shutdownNow();
            out.close();
        }
    }

    private boolean stopped() {
        return System.currentTimeMillis() > until || Files.exists(pause);
    }

    private void run(ExecutorService pool, List<Callable<Void>> jobs, String what, long t0) throws Exception {
        List<Future<Void>> all = new ArrayList<>();
        for (Callable<Void> j : jobs) {
            all.add(pool.submit(() -> stopped() ? null : j.call()));
        }
        for (Future<Void> f : all) {
            f.get();
        }
        synchronized (known) {
            out.flush();
        }
        System.out.println(what + ": " + known.size() + " guardadas, " + (System.currentTimeMillis() - t0) / 1000 + " s" + (stopped() ? " (pausada)" : ""));
    }

    private Void keep(String key, Callable<Object> fight) throws Exception {
        if (known.containsKey(key)) {
            return null;
        }
        Object v;
        try {
            v = fight.call();
        } catch (StackOverflowError e) {   // one fight never stops the others
            System.out.println(key + ": " + e);
            return null;
        }
        if (known.putIfAbsent(key, v) == null) {
            String line = JSON.writeValueAsString(Map.of("k", key, "v", v)) + "\n";
            synchronized (known) {
                out.write(line);
            }
        }
        return null;
    }

    private String cellKey(Held h) {
        return "c" + rules() + "|" + h.full();
    }

    private String standsKey(Held h, List<Held> foes) {
        return "t" + rules() + "|" + h.full() + "|" + foes.stream().map(Held::full).collect(Collectors.joining("/")).hashCode();
    }

    private String duelKey(Held h, Held foe) {
        return "d" + rules() + "|" + h.full() + "|" + foe.full();
    }

    private String rules() {
        return Math.round(SignatureFights.num(fights.seed().get("regras"))) + "." + com.ornnplanner.arena.league.LeagueModel.FIGHT_RULES;
    }

    private Void cell(Held h) throws Exception {
        return keep(cellKey(h), () -> fights.cell(h.slot(), h.minute));
    }

    private Void stands(Held h, List<Held> foes) throws Exception {
        return keep(standsKey(h, foes), () -> fights.standsReady(h.ready(0), foes.stream().map(f -> f.ready(1)).collect(Collectors.toList()),
                SignatureFights.num(plan.get("segundos"))));
    }

    private Void duel(Held h, Held foe) throws Exception {
        return keep(duelKey(h, foe), () -> fights.marginReady(h.ready(0), foe.ready(1)));
    }

    // ------------------------------------------------------------------ who, with what

    private final Map<String, Held> draws = new ConcurrentHashMap<>();

    private Held drawn(String champion, double minute, int sample) {
        return draws.computeIfAbsent(champion + minute + "|" + sample, k ->
                new Held(champion, minute, sample, List.copyOf(new LinkedHashSet<>(fights.slot(champion, minute, sample).holdItems)), 0, 0));
    }

    private List<Held> foes(List<String> team, int sample) {
        return team.stream().map(f -> drawn(f, at, sample)).collect(Collectors.toList());
    }

    /** The champion without the item and with it (empty = the shop would not sell it beside what it holds). */
    private List<Held> pair(String champion, int sample, String name) {
        Held base = drawn(champion, at, sample);
        Model.ItemDef d = byName.get(name);
        List<Long> without = base.held.stream().filter(i -> i != d.id).collect(Collectors.toList());
        for (Long i : without) {
            if (items.get(i).exclusiveGroups != null && d.exclusiveGroups != null
                    && items.get(i).exclusiveGroups.stream().anyMatch(d.exclusiveGroups::contains)) {
                return List.of();
            }
        }
        List<Long> with = new ArrayList<>(without);
        with.add(d.id);
        Object stacked = SignatureFights.map(plan.get("acumulos")).get(name);
        return List.of(new Held(champion, at, sample, without, 0, 0),
                new Held(champion, at, sample, with, d.id, stacked == null ? 0 : SignatureFights.num(stacked)));
    }

    private boolean gives(String item, Set<String> stats) {
        return byName.get(item).stats.stream().anyMatch(l -> stats.contains(l.type));
    }

    /** The finished items of the real builds: the champion's own weigh more than those of its class. */
    private List<String> candidates(String champion) {
        String cls = profiles.of(champion).mainClasses.get(0);
        double own = SignatureFights.num(plan.get("peso_do_campeao"));
        Map<String, Double> count = new TreeMap<>();
        for (TrackModel.RealBuild b : tracks.realBuilds()) {
            double w = champion.equals(b.champion) ? own : cls.equals(b.cls) ? 1 : 0;
            for (String i : w == 0 ? List.<String>of() : b.items) {
                Model.ItemDef d = byName.get(i);
                if (d != null && d.finished() && !d.boots()) {
                    count.merge(i, w, Double::sum);
                }
            }
        }
        List<String> order = new ArrayList<>(count.keySet());
        order.sort(Comparator.comparingDouble((String i) -> -count.get(i)));
        return order.subList(0, Math.min(order.size(), (int) SignatureFights.num(plan.get("candidatos"))));
    }

    /** Whole teams of the real matches, spread over them: only who was in them, and only for this run. */
    private List<List<String>> teams(int n) {
        Map<String, List<String>> sides = new TreeMap<>();
        for (TrackModel.RealBuild b : tracks.realBuilds()) {
            sides.computeIfAbsent(String.format("%09d", b.match) + b.side, k -> new ArrayList<>()).add(b.champion);
        }
        List<List<String>> whole = sides.values().stream().filter(t -> t.size() == 5).collect(Collectors.toList());
        List<List<String>> out = new ArrayList<>();
        for (int i = 0; i < n && !whole.isEmpty(); i++) {
            out.add(whole.get((int) ((long) i * whole.size() / n)));
        }
        return out;
    }

    // ------------------------------------------------------------------ the seed

    @SuppressWarnings("unchecked")
    private SignatureModel.Signature read(Collection<Held> hs, double minute) {
        List<Map<String, Map<String, Double>>> cells = new ArrayList<>();
        String champion = null;
        for (Held h : hs) {
            Object v = known.get(cellKey(h));
            if (v != null) {
                cells.add((Map<String, Map<String, Double>>) v);
                champion = h.champion;
            }
        }
        return cells.isEmpty() ? null : SignatureModel.read(SignatureModel.mean(cells),
                SignatureModel.settings(fights.seed(), minute, profiles.of(champion).mainClasses.get(0)));
    }

    private List<Held> draws(String c, double minute) {
        List<Held> hs = new ArrayList<>();
        for (int k = 0; k < samples; k++) {
            hs.add(drawn(c, minute, k));
        }
        return hs;
    }

    private void write(Path to, List<String> champions, Map<String, List<String>> defense, Map<String, List<String>> damage,
                       List<List<String>> teams, List<String> rivals) throws Exception {
        Map<String, SignatureModel.Signature> foes = new LinkedHashMap<>();
        for (List<String> t : teams) {
            t.forEach(c -> foes.computeIfAbsent(c, x -> read(draws(x, at), at)));
        }
        rivals.forEach(c -> foes.computeIfAbsent(c, x -> read(draws(x, at), at)));
        StringBuilder b = new StringBuilder("# GERADO por SignatureCampaignTest (Rodada 40): a assinatura medida de cada campeão. Não editar à mão.\n"
                + "# Protocolo em assinatura_7_3i.yml; o que cada número vale e o que foi conferido, em docs/rodada-40.md.\n"
                + "# ritmo: por tipo, [fixo por s, por ponto da Vida máxima, por ponto da atual ou perdida, parte da resistência que ignora,\n"
                + "#   ataques básicos que uma partida não vê]. itens: por mil de ouro (conta, lutas).\n");
        b.append("patch: \"").append(imprints.currentPatch()).append("\"\nregras: \"").append(rules()).append("\"\n");
        b.append("minuto_dos_itens: ").append((int) at).append("\ncampeoes:\n");
        int confirmed = 0;
        for (String c : champions) {
            b.append("  ").append(JSON.writeValueAsString(c)).append(":\n");
            for (Object minute : (List<?>) fights.seed().get("minutos")) {
                SignatureModel.Signature s = read(draws(c, SignatureFights.num(minute)), SignatureFights.num(minute));
                if (s != null) {
                    b.append("    ").append(minute).append(": ").append(JSON.writeValueAsString(SignatureItems.pack(s))).append("\n");
                }
            }
            confirmed += side(b, "defesa", c, defense.get(c), teams.size(), (h, o, k) -> {
                Object v = known.get(standsKey(h, foes(teams.get(o), k)));
                return v == null ? null : Math.log(SignatureFights.num(v));
            }, (sig) -> {
                double sum = 0;
                for (List<String> t : teams) {
                    sum += Math.log(SignatureModel.seconds(t.stream().map(foes::get).collect(Collectors.toList()), sig)) / teams.size();
                }
                return sum;
            });
            confirmed += side(b, "duelo", c, damage.get(c), rivals.size(), (h, o, k) -> {
                Object v = known.get(duelKey(h, drawn(rivals.get(o), at, k)));
                return v == null ? null : SignatureFights.num(v);
            }, (sig) -> {
                double sum = 0;
                for (String r : rivals) {
                    sum += SignatureModel.edge(sig, foes.get(r)) / rivals.size();
                }
                return sum;
            });
        }
        Files.write(to, b.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println("semente: " + champions.size() + " campeões, " + confirmed + " ordens confirmadas");
    }

    private interface Fought {
        Double of(Held h, int opponent, int sample);
    }

    /** One side (standing against teams, or duels) of a champion in the seed: each item's gain and the verdict; 1 = confirmed. */
    private int side(StringBuilder b, String name, String c, List<String> candidates, int opponents, Fought fought,
                     java.util.function.ToDoubleFunction<SignatureModel.Signature> value) throws Exception {
        List<SignatureItems.Gain> gains = new ArrayList<>();
        for (String i : candidates) {
            SignatureItems.Gain g = new SignatureItems.Gain();
            g.item = i;
            int cost = byName.get(i).cost;
            List<Held> without = new ArrayList<>();
            List<Held> with = new ArrayList<>();
            for (int k = 0; k < samples; k++) {
                List<Held> p = pair(c, k, i);
                if (!p.isEmpty() && known.containsKey(cellKey(p.get(0))) && known.containsKey(cellKey(p.get(1)))) {
                    without.add(p.get(0));
                    with.add(p.get(1));
                }
            }
            if (with.isEmpty()) {
                continue;
            }
            g.predicted = SignatureItems.perThousand(value.applyAsDouble(read(with, at)) - value.applyAsDouble(read(without, at)), cost);
            boolean whole = true;
            for (int o = 0; o < opponents && whole; o++) {
                List<Double> all = new ArrayList<>();
                List<Double> one = new ArrayList<>();
                List<Double> two = new ArrayList<>();
                for (int k = 0; k < with.size(); k++) {
                    Double x = fought.of(with.get(k), o, with.get(k).sample);
                    Double y = fought.of(without.get(k), o, with.get(k).sample);
                    if (x != null && y != null) {
                        double d = SignatureItems.perThousand(x - y, cost);
                        all.add(d);
                        (all.size() % 2 == 1 ? one : two).add(d);
                    }
                }
                if (all.isEmpty()) {
                    whole = false;
                    break;
                }
                g.fought.add(SignatureItems.mean(all));
                g.first.add(SignatureItems.mean(one));
                g.second.add(SignatureItems.mean(two.isEmpty() ? one : two));
            }
            if (whole) {
                gains.add(g);
            }
        }
        if (gains.isEmpty()) {
            return 0;
        }
        Map<String, Object> rule = SignatureFights.map(plan.get("confirma"));
        SignatureItems.Verdict v = SignatureItems.judge(gains, SignatureFights.num(rule.get("concordancia")), SignatureFights.num(rule.get("z")),
                (int) SignatureFights.num(rule.get("topo")));
        gains.sort(Comparator.comparingDouble((SignatureItems.Gain g) -> -g.predicted));
        Map<String, Object> list = new LinkedHashMap<>();
        gains.forEach(g -> list.put(g.item, List.of(SignatureItems.few(g.predicted), SignatureItems.few(SignatureItems.mean(g.fought)))));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("confirmada", v.confirmed);
        m.put("concordancia", SignatureItems.few(v.agreement));
        m.put("teto", SignatureItems.few(v.ceiling));
        m.put("topo", SignatureItems.few(v.best));
        m.put("z", SignatureItems.few(v.z));
        m.put("contra", v.opponents);
        m.put("itens", list);
        b.append("    ").append(name).append(": ").append(JSON.writeValueAsString(m)).append("\n");
        return v.confirmed ? 1 : 0;
    }
}
