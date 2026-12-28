package com.ornnplanner.arena.progressao;

import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What Ao vivo suggests, measured (report style, opt-in): each real build left out in turn, its next item hidden at every
 * point and asked of the old model (the Discovery's, saved and guide builds) and of the real one, both told the same: what
 * was held and the five enemies of that match. The match left out takes its ten builds with it.
 *
 * <pre>./mvnw test -Dtest=RealProgressionReportTest -Dlive.report=target/live/copy.db   (a copy: it is opened as it is)</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "live.report", matches = ".+")
class RealProgressionReportTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("planner.db-path", () -> System.getProperty("live.report"));
    }

    @Autowired
    RealProgression real;
    @Autowired
    ProgressionService progression;
    @Autowired
    TrackService tracks;

    private static final class Tally {
        int cases, top1, top3, late, lateTop3;

        void add(int at, boolean isLate) {
            cases++;
            top1 += at == 0 ? 1 : 0;
            top3 += at >= 0 && at < 3 ? 1 : 0;
            late += isLate ? 1 : 0;
            lateTop3 += isLate && at >= 0 && at < 3 ? 1 : 0;
        }

        String text() {
            return String.format(Locale.ROOT, "%d cases: top1 %.1f%%, top3 %.1f%%; from the 3rd item on (%d) top3 %.1f%%",
                    cases, 100.0 * top1 / cases, 100.0 * top3 / cases, late, 100.0 * lateTop3 / Math.max(1, late));
        }
    }

    @Test
    void report() {
        Map<Long, ProgressionModel.Item> items = progression.items();
        List<TrackModel.RealBuild> builds = tracks.realBuilds();
        Map<Long, List<TrackModel.RealBuild>> byMatch = builds.stream().collect(Collectors.groupingBy(b -> b.match));
        ProgressionModel old = progression.model();
        ProgressionModel now = real.model();
        Tally before = new Tally();
        Tally after = new Tally();
        Tally withOwn = new Tally();
        for (TrackModel.RealBuild b : builds) {
            List<ProgressionModel.Trajectory> one = real.trajectories(List.of(b), items);
            if (one.isEmpty()) {
                continue;
            }
            List<Long> seq = one.get(0).items;
            List<String> enemies = byMatch.get(b.match).stream().filter(x -> !Objects.equals(x.side, b.side)).map(x -> x.champion).collect(Collectors.toList());
            Boolean support = seq.stream().anyMatch(id -> items.get(id).support) ? Boolean.TRUE : null;
            Set<String> out = new HashSet<>();
            real.trajectories(byMatch.get(b.match), items).forEach(t -> out.add(t.key()));
            List<ProgressionModel.Trajectory> rest = now.known().stream().filter(t -> !out.contains(t.key())).collect(Collectors.toList());
            boolean own = rest.stream().filter(t -> b.champion.equalsIgnoreCase(t.champion)).count() >= 3;
            for (int k = 0; k < seq.size(); k++) {
                List<Long> held = new ArrayList<>(seq.subList(0, k));
                ProgressionModel.Context c = progression.context(old, b.champion, held, List.of(), enemies, support);
                ProgressionModel.Context d = progression.context(now, b.champion, held, List.of(), enemies, support);
                d.archetype = ProgressionService.archetypeOf(d.champion, d.subclasses, rest);
                d.exclude = out;
                long next = seq.get(k);
                before.add(new ArrayList<>(old.next(c).keySet()).indexOf(next), k >= 2);
                int at = new ArrayList<>(now.next(d).keySet()).indexOf(next);
                after.add(at, k >= 2);
                if (own) {
                    withOwn.add(at, k >= 2);
                }
            }
        }
        Map<String, Integer> sources = new HashMap<>();
        old.known().forEach(t -> sources.merge(t.source, 1, Integer::sum));
        System.out.println("builds reais: " + builds.size() + ", partidas: " + byMatch.size() + ", modelo antigo: " + sources);
        System.out.println("ANTES  " + before.text());
        System.out.println("AGORA  " + after.text());
        System.out.println("AGORA (campeões com 3+ builds suas)  " + withOwn.text());
    }
}
