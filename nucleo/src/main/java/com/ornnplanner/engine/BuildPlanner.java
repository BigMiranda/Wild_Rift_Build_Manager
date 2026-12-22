package com.ornnplanner.engine;

import com.ornnplanner.engine.BuildData.Build;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.ItemEdit;
import com.ornnplanner.engine.Model.MinutePoint;
import com.ornnplanner.engine.Model.TimelineResult;

import java.util.List;
import java.util.Map;

/**
 * Rodada 38: what the fight's assembly asks of a planner: a build's timeline, its sheet holding some items at a level
 * and minute, and the shop's items. The app's {@code PlannerService} reads them from its database; the browser's
 * {@code Planejador} from the exported files. Both run {@link BuildTimeline}.
 */
public interface BuildPlanner {

    /** The build's timeline. */
    TimelineResult calculate(Build build);

    /** The build's champion holding {@code items} at a level and minute ({@link BuildTimeline#snapshot}). */
    MinutePoint snapshot(Build build, List<Long> items, int level, double minute, Map<Long, ItemDef> extra,
                         Map<Long, ItemEdit> edits);

    /** The shop's items by id (a copy the caller may read; their stat lines as the catalog has them). */
    Map<Long, ItemDef> shopItems();
}
