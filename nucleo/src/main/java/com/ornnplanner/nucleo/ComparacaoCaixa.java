package com.ornnplanner.nucleo;

import com.ornnplanner.arena.BuildDelta;
import com.ornnplanner.arena.QuickCompare;
import com.ornnplanner.arena.SeenBy;
import com.ornnplanner.engine.BuildData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The item comparison of the site: the app's {@code POST /api/quick/compare | suggest | fits | delta} (and the
 * passives' values, {@code POST /api/lab/effect-values}) in the browser, by the same {@link QuickCompare}, over the
 * planner's data ({@link Planejador}) and the zero-second fights of {@link ArenaCaixa}. The page sends every build inline.
 */
public final class ComparacaoCaixa extends QuickCompare {

    private final ArenaCaixa arena;

    public ComparacaoCaixa(Planejador planner, ArenaCaixa arena) {
        super(planner, new BuildDelta(planner));
        this.arena = arena;
    }

    @Override
    protected SeenBy.Base startBase(BuildData.Build build, double minute) {
        return arena.startBase(build, minute);
    }

    @Override
    protected List<Map<String, Object>> effectValues(BuildData.Build build, double minute) {
        return arena.effectValues(build, minute);
    }

    /** {acao: compare | suggest | fits | delta | valores, pedido} -> what the app answers. */
    @SuppressWarnings("unchecked")
    public Object handle(Object tree) {
        Map<String, Object> m = (Map<String, Object>) tree;
        String action = String.valueOf(m.get("acao"));
        Object asked = m.get("pedido");
        switch (action) {
            case "compare":
                return PlannerCodec.encQuickCompareResult(compare(PlannerCodec.decQuickCompareRequest(asked)));
            case "suggest":
                return PlannerCodec.encQuickCompareResult(suggest(PlannerCodec.decQuickCompareRequest(asked)));
            case "fits": {
                Map<String, Object> out = new LinkedHashMap<>();
                fits(PlannerCodec.decQuickCompareRequest(asked)).forEach((id, f) ->
                        out.put(String.valueOf(id), PlannerCodec.encQuickCompareFit(f)));
                return out;
            }
            case "delta":
                return PlannerCodec.encBuildDeltaDelta(delta(PlannerCodec.decQuickCompareDeltaRequest(asked)));
            case "valores": {
                Request r = PlannerCodec.decQuickCompareRequest(asked);
                if (r.build == null) {
                    throw new IllegalArgumentException("Sem build.");
                }
                return new ArrayList<Object>(arena.effectValues(r.build, r.minute));
            }
            default:
                throw new IllegalArgumentException("pedido desconhecido: " + action);
        }
    }
}
