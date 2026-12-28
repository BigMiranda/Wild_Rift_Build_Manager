package com.ornnplanner.arena.progressao;

import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The next item in a followed match (Partidas > Ao vivo), by what players really buy: the progression's chain (Rodada 19)
 * over the builds read in the confirmed matches only. The {@link ProgressionService}'s own sources (the Discovery, the
 * saved builds, the guides) are the simulator's and the user's experiments, and in a live match they gave a jungle
 * Pantheon a tank's build. The Atlas, the AIs' banks and the draft tables keep the full model: nothing measured changes.
 */
@Service
public class RealProgression {

    static final String SOURCE = "reais";
    /** Where the boots go in a build whose order was read from the end screen (their slot there says nothing). */
    private static final int BOOTS_AT = 2;

    private final ProgressionService progression;
    private final TrackService tracks;
    private ProgressionModel model;
    private String key;

    public RealProgression(@Lazy ProgressionService progression, @Lazy TrackService tracks) {
        this.progression = progression;
        this.tracks = tracks;
    }

    /** The chain over the real builds; the full one while no match was imported. */
    public synchronized ProgressionModel model() {
        String k = tracks.key();
        if (model == null || !k.equals(key)) {
            Map<Long, ProgressionModel.Item> items = progression.items();
            List<ProgressionModel.Trajectory> known = trajectories(tracks.realBuilds(), items);
            model = known.isEmpty() ? null : new ProgressionModel(items, known, progression.settings());
            key = k;
        }
        return model == null ? progression.model() : model;
    }

    /** As {@link ProgressionService#answer}: the next item and the k most likely continuations. */
    public ProgressionService.Answer answer(String champion, List<Long> held, List<Long> components, List<String> enemies, Boolean support, Integer k) {
        return progression.answer(model(), champion, held, components, enemies, support, null, k);
    }

    /** The real builds as the chain reads them: finished items and boots, in the order bought. */
    List<ProgressionModel.Trajectory> trajectories(List<TrackModel.RealBuild> builds, Map<Long, ProgressionModel.Item> items) {
        Map<String, Long> ids = new HashMap<>();
        items.values().forEach(i -> ids.put(i.name, i.id));
        List<ProgressionModel.Trajectory> out = new ArrayList<>();
        for (TrackModel.RealBuild b : builds) {
            List<Long> seq = new ArrayList<>();
            for (String n : b.items) {
                Long id = ids.get(n);
                if (id != null && !seq.contains(id)) {
                    seq.add(id);
                }
            }
            bootsInPlace(seq, items);
            if (seq.size() < 2) {
                continue;
            }
            ProgressionModel.Trajectory t = progression.trajectory(b.champion, SOURCE, 1, seq);
            t.archetype = b.archetype;
            out.add(t);
        }
        return out;
    }

    /** The end screen keeps the boots in the last slot: they go after the first two items, as in the tracks. */
    static void bootsInPlace(List<Long> seq, Map<Long, ProgressionModel.Item> items) {
        int last = seq.size() - 1;
        if (last > BOOTS_AT && items.get(seq.get(last)).boots) {
            seq.add(BOOTS_AT, seq.remove(last));
        }
    }
}
