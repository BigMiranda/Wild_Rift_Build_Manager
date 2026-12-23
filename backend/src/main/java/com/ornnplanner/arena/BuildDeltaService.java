package com.ornnplanner.arena;

import com.ornnplanner.service.PlannerService;
import org.springframework.stereotype.Service;

/** The app's {@link BuildDelta} ("swap and recalculate the whole build"), over its planner. */
@Service
public class BuildDeltaService extends BuildDelta {

    public BuildDeltaService(PlannerService planner) {
        super(planner);
    }
}
