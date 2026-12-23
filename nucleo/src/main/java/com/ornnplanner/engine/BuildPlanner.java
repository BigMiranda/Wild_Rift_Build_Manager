package com.ornnplanner.engine;

import com.ornnplanner.engine.BuildData.Build;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.ItemEdit;
import com.ornnplanner.engine.Model.MinutePoint;
import com.ornnplanner.engine.Model.TimelineResult;
import com.ornnplanner.engine.Model.TimelineStep;
import com.ornnplanner.nucleo.PlannerCodec;

import java.util.ArrayList;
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

    /** Minutes after the purchase an evolved form is reached (Rodada 13), null when it is itself from the purchase. */
    Double evolveAfter(String name);

    /** A request that cannot be served (the app turns it into a 400). */
    default RuntimeException refuse(String message) {
        return new IllegalArgumentException(message);
    }

    /**
     * The build with {@code itemId} in the purchase at {@code slot}, or as a new purchase: right after {@code atMinute},
     * or after the last one. The one swap of the item comparisons: the timeline and the shop's rules are the caller's
     * next step (the quick comparison and the effectiveness candidates only differ in what they measure then).
     */
    default Build withItem(Build build, Integer slot, Long itemId, Double atMinute) {
        Build b = PlannerCodec.decBuildDataBuild(PlannerCodec.encBuildDataBuild(build));
        if (b.steps == null) {
            b.steps = new ArrayList<>();
        }
        if (itemId == null) {
            throw refuse("Escolha um item.");
        }
        if (slot == null) {
            b.steps.add(insertPosition(build, atMinute), new BuildData.Step(itemId, true));
            return b;
        }
        if (slot < 0 || slot >= b.steps.size() || b.steps.get(slot).moment() || b.steps.get(slot).sell()) {
            throw refuse("Escolha uma compra da build.");
        }
        b.steps.get(slot).itemId = itemId;
        return b;
    }

    /** Where a new purchase goes: before the first purchase after {@code atMinute}, or at the end. */
    default int insertPosition(Build build, Double atMinute) {
        int end = build.steps == null ? 0 : build.steps.size();
        if (atMinute == null) {
            return end;
        }
        for (TimelineStep s : calculate(build).steps) {
            if (!s.implied && s.minute > atMinute + 1e-9) {
                return s.buildIndex;
            }
        }
        return end;
    }
}
