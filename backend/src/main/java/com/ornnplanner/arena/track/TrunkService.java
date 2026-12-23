package com.ornnplanner.arena.track;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.calc.BuildScore;
import com.ornnplanner.arena.fight.BuildArchetypes;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.engine.Model;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * "Troncos pelo trilho" (Rodada 33, part 4): for every champion, one trunk per archetype of its track (the core and the
 * archetype's most frequent items, never the simulator's choice), with the simulator's suggestion beside it (one swap
 * inside the archetype, measured by the build note). Kept in {@code aprendizado} under {@link #KEY}, never as saved
 * builds: those feed the natural progression and, through it, the AIs' imprints. A champion is done again only when
 * its track's aggregates change ({@link Trunks#hash}). One job at a time, in its own thread.
 */
@Service
public class TrunkService {

    private static final Logger log = LoggerFactory.getLogger(TrunkService.class);
    public static final String KEY = "trilho_troncos";
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** One trunk: an archetype of the champion's track. */
    public static class Trunk {
        public String archetype;
        public String archetypeName;
        /** "vista em N partidas", "build do arquétipo"...: where the track came from. */
        public String origin;
        public int ownBuilds;
        public List<String> items = new ArrayList<>();
        public List<String> core = new ArrayList<>();
        public BuildData.Build build;
        public TrackModel.Check lock;
        public Double total;
        /** The simulator's suggestion (null when none passed the margin, or not measured). */
        public Suggestion suggestion;
    }

    public static class Suggestion {
        public String out;
        public String in;
        public double delta;
        public double total;
        public int tried;
    }

    public static class Champion {
        public String champion;
        public String hash;
        public String updated;
        public double seconds;
        public boolean measured;
        public List<Trunk> trunks = new ArrayList<>();
    }

    /** Everything kept: per champion. */
    public static class Trunks {
        public Map<String, Champion> champions = new TreeMap<>();
    }

    /** The job's state. */
    public static class Job {
        public boolean running;
        public String state = "parado";   // parado | rodando | pronto | erro | cancelado
        public int done;
        public int total;
        public int skipped;
        public String current;
        public String error;
        public String started;
        public String finished;
        public double seconds;
    }

    private final JdbcTemplate jdbc;
    private final TrackService tracks;
    private final PlannerService planner;
    private final BuildArchetypes archetypes;
    private final BuildScore score;
    private final LeagueService league;
    private final BuildRepository builds;
    private volatile Job job = new Job();
    private volatile boolean stop;

    public TrunkService(JdbcTemplate jdbc, TrackService tracks, PlannerService planner, BuildArchetypes archetypes, BuildScore score,
                        LeagueService league, BuildRepository builds) {
        this.jdbc = jdbc;
        this.tracks = tracks;
        this.planner = planner;
        this.archetypes = archetypes;
        this.score = score;
        this.league = league;
        this.builds = builds;
    }

    public Job job() {
        return job;
    }

    public void cancel() {
        stop = true;
    }

    /** The hash of what a trunk is made from: the fight rules, and the track's archetypes, core, boots and items rounded to a percent. */
    public static String hash(TrackModel.Track t) {
        StringBuilder b = new StringBuilder(t.origin).append("|t3|r").append(LeagueModel.FIGHT_RULES).append('|');
        for (TrackModel.Lane l : t.lanes) {
            b.append(l.archetype).append(':').append(l.core).append(':').append(l.boots).append(':');
            l.items.forEach(i -> b.append(i.name).append('=').append(Math.round(i.share * 100)).append(','));
            l.before.values().forEach(p -> b.append(Math.round(p * 20)).append('.'));
            b.append(';');
        }
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder h = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                h.append(String.format("%02x", d[i]));
            }
            return h.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The hash of every track: the daily routine redoes the trunks when it changes. */
    public String allHash() {
        StringBuilder b = new StringBuilder();
        tracks.tracks().forEach((k, t) -> b.append(k).append('=').append(hash(t)).append(';'));
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder h = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                h.append(String.format("%02x", d[i]));
            }
            return h.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Trunks stored() {
        List<String> rows = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, KEY);
        if (rows.isEmpty()) {
            return new Trunks();
        }
        try {
            return JSON.readValue(rows.get(0), Trunks.class);
        } catch (IOException e) {
            return new Trunks();
        }
    }

    private synchronized void keep(Champion c) {
        Trunks all = stored();
        all.champions.put(c.champion, c);
        try {
            jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                    + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado",
                    KEY, JSON.writeValueAsString(all), LocalDateTime.now().toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Starts the job over {@code champions} (null or empty = every champion with a track). {@code suggest}: measure the
     * simulator's suggestion (slow); {@code force}: redo the champions whose track did not change.
     */
    public synchronized Job start(List<String> champions, boolean suggest, boolean force) {
        if (job.running) {
            return job;
        }
        Map<String, TrackModel.Track> all = tracks.tracks();
        List<TrackModel.Track> todo = new ArrayList<>();
        if (champions == null || champions.isEmpty()) {
            all.values().stream().filter(t -> !t.lanes.isEmpty()).forEach(todo::add);
        } else {
            for (String c : champions) {
                TrackModel.Track t = tracks.track(c);
                if (t != null && !t.lanes.isEmpty()) {
                    todo.add(t);
                }
            }
        }
        Job j = new Job();
        j.running = true;
        j.state = "rodando";
        j.total = todo.size();
        j.started = LocalDateTime.now().toString();
        job = j;
        stop = false;
        Thread th = new Thread(() -> run(j, todo, suggest, force), "troncos-trilho");
        th.setDaemon(true);
        th.start();
        return j;
    }

    private void run(Job j, List<TrackModel.Track> todo, boolean suggest, boolean force) {
        long t0 = System.nanoTime();
        try {
            Trunks before = stored();
            for (TrackModel.Track t : todo) {
                if (stop) {
                    j.state = "cancelado";
                    break;
                }
                j.current = t.champion;
                Champion old = before.champions.get(t.champion);
                String h = hash(t);
                if (!force && old != null && h.equals(old.hash) && (old.measured || !suggest)) {
                    j.skipped++;
                    j.done++;
                    continue;
                }
                keep(champion(t, h, suggest));
                j.done++;
            }
            if (!"cancelado".equals(j.state)) {
                j.state = "pronto";
            }
        } catch (RuntimeException e) {
            log.warn("Troncos pelo trilho: {}", e.toString());
            j.state = "erro";
            j.error = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            j.current = null;
            j.running = false;
            j.finished = LocalDateTime.now().toString();
            j.seconds = (System.nanoTime() - t0) / 1e9;
        }
    }

    /** One champion's trunks (and suggestions when asked). */
    public Champion champion(TrackModel.Track t, String hash, boolean suggest) {
        long t0 = System.nanoTime();
        TrackModel.Settings s = tracks.settings();
        Map<String, Model.ItemDef> byName = new HashMap<>();
        Set<String> boots = new HashSet<>();
        Set<String> parts = new HashSet<>();
        Map<String, List<String>> groups = new HashMap<>();
        for (Model.ItemDef i : planner.referenceData().items.values()) {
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
        Map<String, String> names = archetypes.names();
        BuildData.Build base = base(t.champion);
        Champion c = new Champion();
        c.champion = t.champion;
        c.hash = hash;
        c.measured = suggest;
        for (TrackModel.Lane l : t.lanes) {
            Trunk k = new Trunk();
            k.archetype = l.archetype;
            k.archetypeName = names.getOrDefault(l.archetype, l.archetype);
            k.origin = t.origin;
            k.ownBuilds = l.ownBuilds;
            k.core = l.core;
            k.items = TrackModel.trunk(l, boots, parts, groups, s);
            k.build = with(base, k.items, byName, t.champion + " · " + k.archetypeName + " (do trilho)");
            k.lock = TrackModel.check(t, l.archetype, k.items, s);
            if (suggest) {
                suggest(t, l, k, base, boots, parts, groups, byName, s);
            }
            c.trunks.add(k);
        }
        c.updated = LocalDateTime.now().toString();
        c.seconds = (System.nanoTime() - t0) / 1e9;
        return c;
    }

    private void suggest(TrackModel.Track t, TrackModel.Lane l, Trunk k, BuildData.Build base, Set<String> boots, Set<String> parts,
                         Map<String, List<String>> groups, Map<String, Model.ItemDef> byName, TrackModel.Settings s) {
        BuildScore.Score mine = score.score(k.build, s.suggestMinute, BuildScore.Options.quick());
        k.total = mine.total;
        Suggestion best = null;
        int tried = 0;
        for (int slot = 0; slot < k.items.size(); slot++) {
            String out = k.items.get(slot);
            if (k.core.contains(out) || boots.contains(out)) {
                continue;
            }
            for (String in : TrackModel.candidates(l, k.items, slot, boots, parts, groups, s)) {
                List<String> swapped = new ArrayList<>(k.items);
                swapped.set(slot, in);
                swapped = reorder(l, swapped, boots, s);
                if (!TrackModel.check(t, l.archetype, swapped, s).ok) {
                    continue;
                }
                BuildData.Build b = with(base, swapped, byName, k.build.name);
                BuildArchetypes.Archetype a = archetypes.of(b, null);
                if (a == null || !l.archetype.equals(a.key)) {
                    continue;
                }
                tried++;
                BuildScore.Score sc = score.score(b, s.suggestMinute, BuildScore.Options.quick());
                double delta = sc.total - mine.total;
                if (delta >= s.suggestMargin && (best == null || delta > best.delta)) {
                    best = new Suggestion();
                    best.out = out;
                    best.in = in;
                    best.delta = delta;
                    best.total = sc.total;
                }
            }
        }
        if (best != null) {
            best.tried = tried;
        }
        k.suggestion = best;
        log.info(String.format(Locale.ROOT, "Troncos: %s %s nota %.1f, %d trocas medidas, sugestão %s", t.champion, l.archetype, mine.total, tried,
                best == null ? "nenhuma" : best.out + " -> " + best.in));
    }

    /** A swapped trunk in the order of purchase again, the boots where they were. */
    private static List<String> reorder(TrackModel.Lane l, List<String> items, Set<String> boots, TrackModel.Settings s) {
        List<String> others = new ArrayList<>(items);
        others.removeIf(boots::contains);
        List<String> out = new ArrayList<>(TrackModel.order(l, others, s));
        for (int i = 0; i < items.size(); i++) {
            if (boots.contains(items.get(i))) {
                out.add(Math.min(i, out.size()), items.get(i));
            }
        }
        return out;
    }

    /** The champion's base: its first saved build (runes, spells, gold), else the champion alone. */
    private BuildData.Build base(String champion) {
        String unit = league.unitOf(champion);
        for (BuildData.Build b : builds.findBuildSummaries()) {
            if (unit.equals(b.unitCode)) {
                return JSON.convertValue(builds.findBuild(b.id).orElseThrow(), BuildData.Build.class);
            }
        }
        BuildData.Build b = new BuildData.Build();
        b.name = champion;
        b.unitCode = unit;
        b.goldPerMin = 700;
        b.xpPerMin = 700;
        b.runePage = new BuildData.RunePage();
        return b;
    }

    private static BuildData.Build with(BuildData.Build base, List<String> items, Map<String, Model.ItemDef> byName, String name) {
        BuildData.Build b = JSON.convertValue(base, BuildData.Build.class);
        b.id = null;
        b.name = name;
        b.note = null;
        b.steps = new ArrayList<>();
        for (String it : items) {
            Model.ItemDef d = byName.get(it);
            if (d != null) {
                b.steps.add(new BuildData.Step(d.id, true));
            }
        }
        return b;
    }

    /** The screen's view: the job and every champion's trunks. */
    public Map<String, Object> view() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tarefa", job);
        out.put("troncos", stored().champions.values());
        out.put("hash", allHash());
        return out;
    }
}
