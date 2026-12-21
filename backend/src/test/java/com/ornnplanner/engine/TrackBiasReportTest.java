package com.ornnplanner.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.calc.BuildScore;
import com.ornnplanner.arena.discovery.DiscoveryModel;
import com.ornnplanner.arena.discovery.DiscoveryService;
import com.ornnplanner.arena.fight.BuildArchetypes;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Rodada 33, part 1 (report style, opt-in): the pull toward tank, measured before changing anything. On a <b>copy</b>,
 * for every champion with at least {@code track.min} real builds: the last full campaign's first place, the real builds
 * (the end-of-match items read), and, for the champions named in {@code track.today}, the Discovery of today in the quick
 * budget. By class: defensive items per build, the share of tank builds where the real players almost never build tank,
 * and how exotic the proposal is. Then the note of the commonest real build against the campaign's tank build of the
 * carries whose campaign gave tank, part by part.
 *
 * <pre>./mvnw test -Dtest=TrackBiasReportTest -Dtrack.report=data/ornn-planner.db
 *   [-Dtrack.min=8 -Dtrack.campaign="Patch 7.3f - todos" -Dtrack.today=Kai'Sa,Lux -Dtrack.notes=6 -Dtrack.out=target/track/vies.md]</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "track.report", matches = ".+")
class TrackBiasReportTest {

    static final Path COPY = Paths.get("target/track/copy.db");
    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final List<String> CARRIES = List.of("Atirador", "Mago", "Assassino");
    /** The archetypes that carry defense: tank, bruiser, hybrid. */
    static final List<String> DEFENSIVE_KINDS = List.of("tanque", "lutador", "hibrido");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Files.createDirectories(COPY.getParent());
        Files.copy(Paths.get(System.getProperty("track.report")), COPY, StandardCopyOption.REPLACE_EXISTING);
        r.add("planner.db-path", COPY::toString);
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlannerService planner;
    @Autowired
    BuildArchetypes archetypes;
    @Autowired
    BuildScore score;
    @Autowired
    LeagueService league;
    @Autowired
    BuildRepository builds;
    @Autowired
    DiscoveryService discovery;
    @Autowired
    TrackService trackService;

    private final StringBuilder out = new StringBuilder();

    private void line(String f, Object... a) {
        String s = a.length == 0 ? f : String.format(Locale.ROOT, f, a);
        out.append(s).append('\n');
        System.out.println(s);
        try {
            Path p = Paths.get(System.getProperty("track.out", "target/track/vies.md"));
            Files.createDirectories(p.toAbsolutePath().getParent());
            Files.write(p, out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The champion's base build: its first saved one (runes, spells, gold), else the campaign's synthetic one. */
    private BuildRepository.Build base(String unit, String champion) {
        for (BuildRepository.Build b : builds.findBuildSummaries()) {
            if (unit.equals(b.unitCode)) {
                BuildRepository.Build full = builds.findBuild(b.id).orElseThrow();
                return JSON.convertValue(full, BuildRepository.Build.class);
            }
        }
        BuildRepository.Build b = new BuildRepository.Build();
        b.name = champion;
        b.unitCode = unit;
        b.goldPerMin = 700;
        b.xpPerMin = 700;
        b.runePage = new BuildRepository.RunePage();
        return b;
    }

    private BuildRepository.Build with(BuildRepository.Build base, List<Long> items) {
        BuildRepository.Build b = JSON.convertValue(base, BuildRepository.Build.class);
        b.id = null;
        b.steps = new ArrayList<>();
        for (Long id : items) {
            b.steps.add(new BuildRepository.Step(id, true));
        }
        return b;
    }

    private final Map<Long, Boolean> defensive = new HashMap<>();

    /** An item is defensive when most of its stat gold goes to the defense family (classificacao_*.yml). */
    private boolean defensive(BuildRepository.Build base, long id) {
        return defensive.computeIfAbsent(id, k -> {
            BuildArchetypes.Archetype a = archetypes.of(with(base, List.of(k)), null);
            return a != null && a.shares.getOrDefault("defesa", 0.0) > 0.5;
        });
    }

    /** One set of builds of a class, summed. */
    static final class Tally {
        int champions;
        int builds;
        double defensiveItems;
        int tank;
        int tankWhereRealRarely;
        int realRarely;
        double common;
        double neverSeen;
        int proposals;
    }

    @Test
    void bias() throws IOException {
        int min = Integer.getInteger("track.min", 8);
        String campaign = System.getProperty("track.campaign", "Patch 7.3f - todos");
        Set<String> today = new LinkedHashSet<>();
        for (String c : System.getProperty("track.today", "").split(",")) {
            if (!c.isBlank()) {
                today.add(c.trim());
            }
        }
        int notes = Integer.getInteger("track.notes", 6);
        Map<String, Long> ids = new HashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));

        // the real builds, by champion
        Map<String, List<List<Long>>> real = new TreeMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT campeao, medidas FROM partida_importada_jogador WHERE medidas IS NOT NULL")) {
            JsonNode m = JSON.readTree(String.valueOf(row.get("medidas")));
            JsonNode itens = m.path("equipamento").path("itens");
            List<Long> list = new ArrayList<>();
            for (JsonNode it : itens) {
                Long id = ids.get(it.path("nome").asText());
                if (id != null) {
                    list.add(id);
                }
            }
            if (list.size() >= 3) {
                real.computeIfAbsent(String.valueOf(row.get("campeao")), k -> new ArrayList<>()).add(list);
            }
        }
        line("# Rodada 33, parte 1: o viés para tanque, medido antes de mexer");
        line("");
        line("Campeões com %d ou mais builds reais lidas (fim de partida, 3 ou mais itens): %d. Campanha: \"%s\" (o 1º lugar de cada campeão).",
                min, real.values().stream().filter(l -> l.size() >= min).count(), campaign);
        line("");
        Map<String, Tally[]> byClass = new TreeMap<>();   // [campaign, today, real]
        List<String[]> carriesTank = new ArrayList<>();
        List<String> perChampion = new ArrayList<>();
        for (Map.Entry<String, List<List<Long>>> e : real.entrySet()) {
            if (e.getValue().size() < min) {
                continue;
            }
            String champion = e.getKey();
            String unit = league.unitOf(champion);
            String cls = league.mainClass(champion);
            if (unit == null || cls == null) {
                continue;
            }
            BuildRepository.Build base = base(unit, champion);
            Tally[] t = byClass.computeIfAbsent(cls, k -> new Tally[] {new Tally(), new Tally(), new Tally()});
            // the real side: frequencies and archetypes
            Map<Long, Integer> freq = new HashMap<>();
            int realTank = 0;
            Map<String, Integer> realKinds = new TreeMap<>();
            for (List<Long> b : e.getValue()) {
                new LinkedHashSet<>(b).forEach(id -> freq.merge(id, 1, Integer::sum));
                BuildArchetypes.Archetype a = archetypes.of(with(base, b), null);
                String key = a == null ? "?" : a.key;
                realKinds.merge(key, 1, Integer::sum);
                realTank += "tanque".equals(key) ? 1 : 0;
                t[2].builds++;
                t[2].defensiveItems += b.stream().filter(id -> defensive(base, id)).count();
            }
            t[2].champions++;
            t[2].tank += realTank;
            int n = e.getValue().size();
            boolean rarely = realTank <= 0.1 * n;
            Set<Long> common = new LinkedHashSet<>();
            freq.forEach((id, c) -> {
                if (c >= 0.1 * n) {
                    common.add(id);
                }
            });
            // the campaign's first place
            List<Long> camp = campaignFirst(unit, campaign);
            String campKey = null;
            if (camp != null) {
                campKey = add(t[0], base, camp, rarely, common, freq);
                // the pull: a carry given a tank or bruiser build (more defense) that its real players (almost) never build
                int same = realKinds.getOrDefault(campKey, 0);
                if (CARRIES.contains(cls) && DEFENSIVE_KINDS.contains(campKey) && same <= 0.1 * n) {
                    carriesTank.add(new String[] {champion, unit, campKey});
                }
            }
            String todayKey = null;
            if (today.contains(champion)) {
                long t0 = System.nanoTime();
                List<Long> now = discoveryToday(base);
                double sec = (System.nanoTime() - t0) / 1e9;
                if (now != null) {
                    todayKey = add(t[1], base, now, rarely, common, freq);
                    todayKey = todayKey + String.format(Locale.ROOT, " (%.0f s)", sec);
                }
            }
            perChampion.add(String.format(Locale.ROOT, "| %s | %s | %d | %s | %s | %s |", champion, cls, n, realKinds, campKey == null ? "—" : campKey,
                    todayKey == null ? "—" : todayKey));
        }
        line("## Por classe");
        line("");
        line("| classe | conjunto | campeões | itens defensivos por build | builds tanque | tanque onde o real quase nunca é tanque | itens comuns no campeão (≥10%% dos reais) | itens nunca vistos nele |");
        line("|---|---|---:|---:|---:|---|---:|---:|");
        String[] names = {"campanha", "hoje (amostra)", "reais"};
        byClass.forEach((cls, t) -> {
            for (int k = 0; k < 3; k++) {
                Tally x = t[k];
                if (x.builds == 0) {
                    continue;
                }
                line("| %s | %s | %d | %.2f | %d de %d (%.0f%%) | %s | %s | %s |", cls, names[k], x.champions, x.defensiveItems / x.builds, x.tank,
                        x.builds, 100.0 * x.tank / x.builds,
                        k == 2 ? "—" : String.format(Locale.ROOT, "%d de %d", x.tankWhereRealRarely, x.realRarely),
                        k == 2 ? "—" : String.format(Locale.ROOT, "%.0f%%", 100 * x.common / Math.max(1, x.proposals)),
                        k == 2 ? "—" : String.format(Locale.ROOT, "%.2f por build", x.neverSeen / Math.max(1, x.proposals)));
            }
        });
        line("");
        line("## Por campeão");
        line("");
        line("| campeão | classe | builds reais | arquétipos das reais | 1º da campanha | 1º de hoje (tempo) |");
        line("|---|---|---:|---|---|---|");
        perChampion.forEach(this::line);
        line("");
        line("## A causa, pela nota: a build real mais comum x a da campanha, nos carregadores a quem ela deu tanque, lutador ou híbrido");
        line("");
        line("Nota a 15 min, leitura rápida (`BuildScore.Options.quick`), as mesmas partes e pesos de `nota_builds`.");
        line("");
        line("| campeão | build | arquétipo | média | p20 | piso | total | %s |", String.join(" | ", BuildScore.PARTS));
        line("|---|---|---|---:|---:|---:|---:|%s", "---:|".repeat(BuildScore.PARTS.size()));
        int done = 0;
        for (String[] c : carriesTank) {
            if (done++ >= notes) {
                break;
            }
            BuildRepository.Build base = base(c[1], c[0]);
            List<Long> commonest = commonest(real.get(c[0]));
            for (Object[] pair : new Object[][] {{"real mais comum", commonest}, {"campanha (" + c[2] + ")", campaignFirst(c[1], campaign)}}) {
                @SuppressWarnings("unchecked")
                List<Long> items = (List<Long>) pair[1];
                BuildRepository.Build b = with(base, items);
                BuildScore.Score s = score.score(b, 15, BuildScore.Options.quick());
                StringBuilder parts = new StringBuilder();
                for (String p : BuildScore.PARTS) {
                    parts.append(String.format(Locale.ROOT, " %.1f×%.2f |", s.parts.getOrDefault(p, Double.NaN), s.weights.getOrDefault(p, 0.0)));
                }
                line("| %s | %s | %s | %.1f | %.1f | %.1f | %.1f |%s", c[0], pair[0], s.archetype, s.mean, s.p20, -s.floorPenalty, s.total, parts);
                line("|  | itens: %s | | | | | |%s", names(items), " |".repeat(BuildScore.PARTS.size()));
            }
        }
        trackSection(campaign, real);
        if (carriesTank.isEmpty()) {
            line("| — | nenhum carregador com o 1º da campanha tanque / lutador / híbrido onde o real quase nunca é | | | | |");
        }
    }

    /** Rodada 33, part 2: the track on the real data, and the lock over the campaign's first places and the real builds. */
    private void trackSection(String campaign, Map<String, List<List<Long>>> real) {
        Map<Long, String> byId = new HashMap<>();
        planner.itemViews().forEach(i -> byId.put(i.id, i.name));
        Map<String, TrackModel.Track> tracks = trackService.tracks();
        Map<String, int[]> byOrigin = new TreeMap<>();
        Map<String, int[]> lockByClass = new TreeMap<>();   // [campaign ok, campaign n, commonest real ok, real n]
        List<String> examples = new ArrayList<>();
        for (TrackModel.Track t : tracks.values()) {
            byOrigin.computeIfAbsent(t.origin, k -> new int[1])[0]++;
            if (t.cls == null) {
                continue;
            }
            int[] x0 = lockByClass.computeIfAbsent(t.cls, k -> new int[4]);
            if (TrackModel.FROM_REAL.equals(t.origin)) {
                for (List<Long> b : real.getOrDefault(t.champion, List.of())) {
                    List<String> n = new ArrayList<>();
                    b.forEach(id -> n.add(byId.getOrDefault(id, String.valueOf(id))));
                    x0[3]++;
                    x0[2] += trackService.check(t.champion, n, null).ok ? 1 : 0;
                }
            }
            String unit = league.unitOf(t.champion);
            List<Long> camp = campaignFirst(unit, campaign);
            if (camp == null) {
                continue;
            }
            List<String> names = new ArrayList<>();
            camp.forEach(id -> names.add(byId.getOrDefault(id, String.valueOf(id))));
            TrackModel.Check c = trackService.check(t.champion, names, null);
            int[] x = lockByClass.computeIfAbsent(t.cls, k -> new int[4]);
            x[1]++;
            x[0] += c.ok ? 1 : 0;
            if (TrackModel.FROM_REAL.equals(t.origin) && examples.size() < 12) {
                examples.add(String.format(Locale.ROOT, "| %s | %s | %s | %s | %.0f%% | %s |", t.champion, t.lanes.isEmpty() ? "—" : t.lanes.get(0).archetype,
                        t.lanes.isEmpty() ? "—" : String.join(" + ", t.lanes.get(0).core), c.archetype, 100 * c.onTrack, c.reason));
            }
        }
        line("");
        line("## O trilho (parte 2) nos dados reais");
        line("");
        StringBuilder o = new StringBuilder();
        byOrigin.forEach((k, v) -> o.append(k).append(' ').append(v[0]).append("; "));
        line("De onde vêm os arquétipos de cada campeão: %s.", o);
        line("");
        line("| classe | 1º da campanha que passa na trava | builds reais (dos campeões com trilho próprio) que passam |");
        line("|---|---:|---:|");
        lockByClass.forEach((cls, x) -> line("| %s | %d de %d | %d de %d |", cls, x[0], x[1], x[2], x[3]));
        line("");
        line("| campeão | 1º arquétipo do trilho | núcleo | arquétipo do 1º da campanha | itens dele no trilho | trava |");
        line("|---|---|---|---|---:|---|");
        examples.forEach(this::line);
    }

    private String add(Tally t, BuildRepository.Build base, List<Long> items, boolean rarely, Set<Long> common, Map<Long, Integer> freq) {
        BuildArchetypes.Archetype a = archetypes.of(with(base, items), null);
        String key = a == null ? "?" : a.key;
        t.builds++;
        t.champions++;
        t.proposals++;
        t.defensiveItems += items.stream().filter(id -> defensive(base, id)).count();
        if ("tanque".equals(key)) {
            t.tank++;
        }
        if (rarely) {
            t.realRarely++;
            if ("tanque".equals(key)) {
                t.tankWhereRealRarely++;
            }
        }
        t.common += items.stream().filter(common::contains).count() / (double) items.size();
        t.neverSeen += items.stream().filter(id -> !freq.containsKey(id)).count();
        return key;
    }

    private String names(List<Long> items) {
        Map<Long, String> byId = new HashMap<>();
        planner.itemViews().forEach(i -> byId.put(i.id, i.name));
        List<String> out = new ArrayList<>();
        items.forEach(id -> out.add(byId.getOrDefault(id, String.valueOf(id))));
        return String.join(", ", out);
    }

    private List<Long> commonest(List<List<Long>> builds) {
        Map<Long, Integer> freq = new HashMap<>();
        builds.forEach(b -> new LinkedHashSet<>(b).forEach(id -> freq.merge(id, 1, Integer::sum)));
        List<Long> best = null;
        double top = -1;
        for (List<Long> b : builds) {
            double s = b.stream().mapToInt(id -> freq.getOrDefault(id, 0)).sum();
            if (s > top) {
                top = s;
                best = b;
            }
        }
        return best;
    }

    /** The campaign's first place for a unit: its 5 items and boots (null when the campaign did not reach it). */
    private List<Long> campaignFirst(String unit, String campaign) {
        List<String> rows = jdbc.queryForList("SELECT result FROM build_discovery WHERE unit_code = ? AND campaign = ? AND status = 'feito' "
                + "AND result IS NOT NULL ORDER BY updated_at DESC LIMIT 1", String.class, unit, campaign);
        if (rows.isEmpty()) {
            return null;
        }
        try {
            JsonNode ranked = JSON.readTree(rows.get(0)).path("discovery").path("ranked");
            if (!ranked.isArray() || ranked.size() == 0) {
                return null;
            }
            List<Long> items = new ArrayList<>();
            ranked.get(0).path("items").forEach(n -> items.add(n.asLong()));
            if (ranked.get(0).hasNonNull("boots")) {
                items.add(ranked.get(0).get("boots").asLong());
            }
            return items;
        } catch (IOException e) {
            return null;
        }
    }

    /** Today's Discovery, quick budget, from the champion's base: its first place. */
    private List<Long> discoveryToday(BuildRepository.Build base) {
        DiscoveryModel.Request r = new DiscoveryModel.Request();
        r.build = base;
        r.budget = DiscoveryModel.QUICK;
        DiscoveryModel.Result res = discovery.run(r, null);
        if (res.ranked == null || res.ranked.isEmpty()) {
            return null;
        }
        DiscoveryModel.KitView k = res.ranked.get(0);
        List<Long> items = new ArrayList<>(k.items);
        if (k.boots != null) {
            items.add(k.boots);
        }
        return items;
    }
}
