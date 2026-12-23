package com.ornnplanner.arena;

import com.ornnplanner.engine.BuildData;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** The app's {@link QuickCompare}: the saved builds, the fights of {@link ArenaService} and its threads. */
@Service
public class QuickCompareService extends QuickCompare {

    private final ArenaService arena;
    private final BuildRepository builds;

    public QuickCompareService(PlannerService planner, ArenaService arena, BuildRepository builds, BuildDeltaService deltas) {
        super(planner, deltas);
        this.arena = arena;
        this.builds = builds;
    }

    @Override
    protected SeenBy.Base startBase(BuildData.Build build, double minute) {
        return arena.startBase(build, minute);
    }

    @Override
    protected List<Map<String, Object>> effectValues(BuildData.Build build, double minute) {
        return arena.effectValues(build, minute);
    }

    @Override
    protected BuildData.Build saved(Long id) {
        return builds.findBuild(id).orElse(null);
    }

    @Override
    protected <T> List<T> all(List<Supplier<T>> runs) {
        List<java.util.concurrent.Callable<T>> jobs = new ArrayList<>();
        runs.forEach(r -> jobs.add(r::get));
        return ArenaService.parallel(jobs);
    }
}
