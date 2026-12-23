package com.ornnplanner.engine;

import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The order of a trunk, measured (report style, opt-in, on a copy): each real build left out in turn, the trunk built
 * from the others, ordered by frequency (before) and by the order of purchase (after), against the order that build was
 * bought in. The items chosen are the same both ways.
 *
 * <pre>./mvnw test -Dtest=TrackOrderReportTest -Dorder.report=data/ornn-planner.db [-Dorder.out=target/order/ordem.md]</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "order.report", matches = ".+")
class TrackOrderReportTest {

    static final Path COPY = Paths.get("target/order/copy.db");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Files.createDirectories(COPY.getParent());
        Files.copy(Paths.get(System.getProperty("order.report")), COPY, StandardCopyOption.REPLACE_EXISTING);
        r.add("planner.db-path", COPY::toString);
    }

    @Autowired
    TrackService tracks;
    @Autowired
    PlannerService planner;

    private final Set<String> boots = new HashSet<>();
    private final Set<String> parts = new HashSet<>();
    private final Map<String, List<String>> groups = new HashMap<>();
    private final StringBuilder out = new StringBuilder();

    private void line(String f, Object... a) {
        String s = a.length == 0 ? f : String.format(Locale.ROOT, f, a);
        out.append(s).append('\n');
    }

    private static final class Tally {
        long pairs, right, first, builds, held, items, stackPlaces, stacks;
    }

    @Test
    void report() throws IOException {
        planner.referenceData().items.values().forEach(i -> {
            if (i.boots()) {
                boots.add(i.name);
            }
            if (!i.finished()) {
                parts.add(i.name);
            }
            if (i.exclusiveGroups != null) {
                groups.put(i.name, i.exclusiveGroups);
            }
        });
        TrackModel.Settings s = tracks.settings();
        Set<String> stacking = s.stacking;
        line("Acúmulo (dos dados): %s", stacking);
        Map<String, TrackModel.Track> now = tracks.tracks();
        List<TrackModel.RealBuild> all = new ArrayList<>(tracks.realBuilds());
        Map<String, Tally> tally = new LinkedHashMap<>();
        for (int i = 0; i < all.size(); i++) {
            TrackModel.RealBuild b = all.get(i);
            TrackModel.Track t = now.get(b.champion);
            TrackModel.Champion c = new TrackModel.Champion();
            c.name = t.champion;
            c.cls = t.cls;
            c.subclass = t.subclass;
            c.damage = t.damage;
            List<TrackModel.RealBuild> rest = new ArrayList<>(all);
            rest.remove(i);
            TrackModel.Lane lane = TrackModel.tracks(rest, List.of(c), tracks.corrections(), boots, parts, s).get(c.name).lanes.stream()
                    .filter(l -> l.archetype.equals(b.archetype)).findFirst().orElse(null);
            if (lane == null) {
                continue;
            }
            List<String> bought = b.items.stream().distinct().filter(n -> !boots.contains(n) && !parts.contains(n)).collect(Collectors.toList());
            boolean many = lane.ownBuilds >= s.minBuilds;
            for (String how : List.of("antes", "depois")) {
                Map<String, Double> kept = lane.before;
                if ("antes".equals(how)) {
                    lane.before = new HashMap<>();
                    s.stacking = Set.of();
                }
                List<String> trunk = TrackModel.trunk(lane, boots, parts, groups, s);
                lane.before = kept;
                s.stacking = stacking;
                trunk = trunk.stream().filter(n -> !boots.contains(n)).collect(Collectors.toList());
                for (String key : many ? List.of(how + " todas", how + " com builds próprias") : List.of(how + " todas")) {
                    Tally x = tally.computeIfAbsent(key, k -> new Tally());
                    x.builds++;
                    x.items += bought.size();
                    x.held += bought.stream().filter(trunk::contains).count();
                    if (!bought.isEmpty() && !trunk.isEmpty()) {
                        x.first += bought.get(0).equals(trunk.get(0)) ? 1 : 0;
                    }
                    for (int a = 0; a < bought.size(); a++) {
                        for (int z = a + 1; z < bought.size(); z++) {
                            int pa = trunk.indexOf(bought.get(a));
                            int pz = trunk.indexOf(bought.get(z));
                            if (pa >= 0 && pz >= 0) {
                                x.pairs++;
                                x.right += pa < pz ? 1 : 0;
                            }
                        }
                    }
                }
            }
        }
        tally.forEach((k, x) -> line("%-28s builds %d | itens no tronco %.1f%% | pares na ordem certa %.1f%% (%d) | 1º item igual %.1f%%",
                k, x.builds, 100.0 * x.held / x.items, 100.0 * x.right / x.pairs, x.pairs, 100.0 * x.first / x.builds));

        // the trunks as they come out, before and after
        Map<String, Integer> moved = new LinkedHashMap<>();
        Map<String, String> pictures = new LinkedHashMap<>();
        for (String how : List.of("antes", "depois")) {
            double places = 0;
            int n = 0;
            int late = 0;
            for (TrackModel.Track t : now.values()) {
                for (TrackModel.Lane l : t.lanes) {
                    Map<String, Double> kept = l.before;
                    if ("antes".equals(how)) {
                        l.before = new HashMap<>();
                        s.stacking = Set.of();
                    }
                    List<String> trunk = TrackModel.trunk(l, boots, parts, groups, s);
                    l.before = kept;
                    s.stacking = stacking;
                    List<String> finished = trunk.stream().filter(x -> !boots.contains(x)).collect(Collectors.toList());
                    for (int p = 0; p < finished.size(); p++) {
                        if (stacking.contains(finished.get(p))) {
                            places += p + 1;
                            n++;
                            late += p > 1 ? 1 : 0;
                        }
                    }
                    String key = t.champion + " [" + l.archetype + "]";
                    if ("antes".equals(how)) {
                        pictures.put(key, String.join(" > ", trunk));
                    } else {
                        String[] old = pictures.get(key).split(" > ");
                        int d = 0;
                        for (int p = 0; p < trunk.size(); p++) {
                            d += Math.abs(p - java.util.Arrays.asList(old).indexOf(trunk.get(p)));
                        }
                        moved.put(key, d);
                        pictures.put(key, "  antes:  " + String.join(" > ", old) + "\n  depois: " + String.join(" > ", trunk));
                    }
                }
            }
            line("%s: item de acúmulo no tronco, lugar médio %.2f, do 3º em diante %d de %d", how, places / n, late, n);
        }
        line("Troncos: %d, mudaram de ordem %d", moved.size(), moved.values().stream().filter(d -> d > 0).count());
        moved.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(12)
                .forEach(e -> line("%s (deslocamento %d)%n%s", e.getKey(), e.getValue(), pictures.get(e.getKey())));
        moved.keySet().stream().filter(k -> k.startsWith("Ornn ") || k.startsWith("Kai'Sa ")).forEach(k -> line("%s%n%s", k, pictures.get(k)));
        Path file = Paths.get(System.getProperty("order.out", "target/order/ordem.md"));
        Files.write(file, out.toString().getBytes(StandardCharsets.UTF_8));
    }
}
