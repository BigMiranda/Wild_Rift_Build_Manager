package com.ornnplanner.nucleo;

import com.ornnplanner.arena.draft.DraftBook;
import com.ornnplanner.arena.draft.DraftModel;
import com.ornnplanner.arena.draft.DraftPrep;
import com.ornnplanner.arena.draft.LiveGameModel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 38, part 2, step 5: the draft of the box. The core's {@link DraftPrep} over the file the app exports
 * ({@code GET /api/caixa/draft}: the seed, every champion as the draft reads it, the meta per elo, the measured tables,
 * the calibration, the profiles' labels and the mechanics' punishments), so the lists are the app's own.
 */
public final class DraftCaixa extends DraftPrep {

    private final List<Map<String, Object>> champTrees = new ArrayList<>();
    private final Map<String, Object> metaByElo;
    private final Map<String, Object> metaInfo;
    private final Map<String, double[]> table = new LinkedHashMap<>();
    private final Map<String, Double> calibration = new LinkedHashMap<>();
    private final Map<String, Double> calibrationInfo = new LinkedHashMap<>();
    private final int rows;
    private final Map<String, List<String>> labels = new LinkedHashMap<>();
    private final Map<String, Object> punishments;

    @SuppressWarnings("unchecked")
    private DraftCaixa(DraftBook book, Map<String, Object> d) {
        super(book);
        for (Object c : list(d.get("campeoes"))) {
            champTrees.add((Map<String, Object>) c);
        }
        this.metaByElo = map(d.get("meta"));
        this.metaInfo = map(d.get("meta_info"));
        map(d.get("tabelas")).forEach((k, v) -> {
            List<Object> x = list(v);
            table.put(k, new double[] {num(x.get(0)), num(x.get(1))});
        });
        map(d.get("calibracao")).forEach((k, v) -> calibration.put(k, num(v)));
        map(d.get("calibracao_info")).forEach((k, v) -> calibrationInfo.put(k, num(v)));
        this.rows = (int) num(d.get("linhas_medidas"));
        map(d.get("perfis")).forEach((k, v) -> {
            List<String> l = new ArrayList<>();
            for (Object x : list(v)) {
                l.add(String.valueOf(x));
            }
            labels.put(k, l);
        });
        this.punishments = d.get("punicoes") instanceof Map ? (Map<String, Object>) d.get("punicoes") : null;
    }

    /** The draft from the exported file's tree. */
    @SuppressWarnings("unchecked")
    public static DraftCaixa of(Object tree) {
        Map<String, Object> d = (Map<String, Object>) tree;
        return new DraftCaixa(new DraftBook(map(d.get("semente"))), d);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        return o instanceof List ? (List<Object>) o : new ArrayList<>();
    }

    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    @Override
    protected List<DraftModel.Champ> baseChamps() {
        // a fresh list every time (the lanes are written on it)
        List<DraftModel.Champ> out = new ArrayList<>();
        for (Map<String, Object> c : champTrees) {
            out.add(PlannerCodec.decDraftModelChamp(c));
        }
        return out;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Map<String, Map<String, DraftModel.Meta>> meta(String elo) {
        Object e = elo != null && metaByElo.containsKey(elo) ? metaByElo.get(elo)
                : metaByElo.isEmpty() ? null : metaByElo.values().iterator().next();
        Map<String, Map<String, DraftModel.Meta>> out = new LinkedHashMap<>();
        map(e).forEach((champion, lanes) -> {
            Map<String, DraftModel.Meta> m = new LinkedHashMap<>();
            map(lanes).forEach((lane, x) -> m.put(lane, PlannerCodec.decDraftModelMeta(x)));
            out.put(champion, m);
        });
        return out;
    }

    /** The app's {@code DraftTablesService.advantage}: the mean race of a over b in a lane, -1..1. */
    @Override
    protected Double advantage(String a, String b, String lane) {
        double[] x = table.get(lane + "|" + a + "|" + b);
        if (x != null) {
            return (x[0] / x[1] - 50) / 50;
        }
        double[] y = table.get(lane + "|" + b + "|" + a);
        return y == null ? null : -(y[0] / y[1] - 50) / 50;
    }

    @Override
    protected DraftModel.Punish punish() {
        if (punishments == null) {
            return null;
        }
        return new DraftModel.Punish() {
            @Override
            public double of(String b, String a) {
                List<Object> x = list(map(punishments.get(b)).get(a));
                return x.isEmpty() ? 0 : num(x.get(0));
            }

            @Override
            public String why(String b, String a) {
                List<Object> x = list(map(punishments.get(b)).get(a));
                return x.size() < 2 || "".equals(x.get(1)) ? null : String.valueOf(x.get(1));
            }
        };
    }

    @Override
    protected Map<String, List<String>> profileLabels() {
        return labels;
    }

    @Override
    protected Map<String, Double> calibration() {
        return new LinkedHashMap<>(calibration);
    }

    @Override
    protected Map<String, Double> calibrationInfo() {
        return new LinkedHashMap<>(calibrationInfo);
    }

    @Override
    protected Map<String, Object> metaInfo() {
        return metaInfo;
    }

    @Override
    protected int measuredRows() {
        return rows;
    }

    /**
     * One request of the draft screen, as the app's controller answers it: {@code acao} "sugestoes" (game and path), "estado"
     * (the next turn and what each side cannot pick), "jogo" (a game upgraded, as saved), "proximo" (the next game of a
     * series), "lanes" (each champion's possible lanes of an elo).
     */
    @SuppressWarnings("unchecked")
    public Object handle(Object tree) {
        Map<String, Object> q = map(tree);
        String what = String.valueOf(q.get("acao"));
        if ("lanes".equals(what)) {
            return possibleLanes(q.get("elo") == null ? null : String.valueOf(q.get("elo")));
        }
        LiveGameModel.Game g = PlannerCodec.decLiveGameModelGame(q.get("game"));
        if ("sugestoes".equals(what)) {
            List<DraftModel.Pick> path = new ArrayList<>();
            for (Object p : list(q.get("path"))) {
                path.add(PlannerCodec.decDraftModelPick(p));
            }
            return PlannerCodec.encDraftPrepSuggestions(suggest(g, path));
        }
        if ("estado".equals(what)) {
            catalog.upgrade(g);
            Map<String, Object> out = new LinkedHashMap<>();
            DraftBook.Turn next = catalog.next(g);
            out.put("next", next == null ? null : PlannerCodec.encDraftBookTurn(next));
            out.put("unavailableBlue", new ArrayList<>(catalog.unavailable(g, LiveGameModel.BLUE)));
            out.put("unavailableRed", new ArrayList<>(catalog.unavailable(g, LiveGameModel.RED)));
            out.put("fearlessBlue", new ArrayList<>(catalog.fearlessUsed(g, LiveGameModel.BLUE)));
            out.put("fearlessRed", new ArrayList<>(catalog.fearlessUsed(g, LiveGameModel.RED)));
            return out;
        }
        if ("jogo".equals(what)) {
            if (g.version == null) {
                g.version = LiveGameModel.VERSION;
            }
            catalog.upgrade(g);
            return PlannerCodec.encLiveGameModelGame(g);
        }
        if ("proximo".equals(what)) {
            return PlannerCodec.encLiveGameModelGame(catalog.nextInSeries(g));
        }
        throw new IllegalArgumentException("Pedido de draft desconhecido: " + what);
    }
}
