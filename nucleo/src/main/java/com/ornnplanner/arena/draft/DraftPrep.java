package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 38, part 2, step 5: the draft's lists over a game, in the core (moved out of the app's {@code DraftService}), so
 * the box's draft runs the same rule in the browser. What the data comes from is a hook: the app reads the profiles, the
 * imported meta and the measured tables; the box reads them from its exported file ({@code nucleo/DraftCaixa}).
 */
public abstract class DraftPrep {

    /** The duo's table (Dragão + Suporte against Dragão + Suporte). */
    public static final String DUO = "Dragão 2x2";

    protected final DraftBook catalog;

    protected DraftPrep(DraftBook catalog) {
        this.catalog = catalog;
    }

    // ------------------------------------------------------------------ the hooks

    /** Every champion as the draft reads it, without lanes from the meta (the profiles: classes, damage, toughness...). */
    protected abstract List<DraftModel.Champ> baseChamps();

    /** Champion -> lane -> stats of an elo (null = the first one); empty without an imported meta. */
    protected abstract Map<String, Map<String, DraftModel.Meta>> meta(String elo);

    /** The measured lane advantage of a over b (-1..1), or null. */
    protected abstract Double advantage(String a, String b, String lane);

    /** The mechanics that punish (null while they are computed, or without them). */
    protected DraftModel.Punish punish() {
        return null;
    }

    /** Every profiled champion's lane labels (empty without profiles). */
    protected Map<String, List<String>> profileLabels() {
        return new LinkedHashMap<>();
    }

    /** The measured composition multipliers (empty when not calibrated). */
    protected Map<String, Double> calibration() {
        return new LinkedHashMap<>();
    }

    /** The calibration's numbers (correlation, sample, cost). */
    protected Map<String, Double> calibrationInfo() {
        return new LinkedHashMap<>();
    }

    /** The imported meta's description for the screen (source, date, elos). */
    protected Map<String, Object> metaInfo() {
        return new LinkedHashMap<>();
    }

    /** How many measured rows the tables have. */
    protected int measuredRows() {
        return 0;
    }

    // ------------------------------------------------------------------ the rule

    public DraftBook catalog() {
        return catalog;
    }

    private static double num(Object o, double def) {
        return o instanceof Number ? ((Number) o).doubleValue() : def;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> lanesCfg() {
        return (Map<String, Object>) catalog.section("nota").getOrDefault("rotas", new LinkedHashMap<>());
    }

    public double minShare() {
        return num(lanesCfg().get("presenca_minima"), 0.10);
    }

    public double unseenSeedLane() {
        return num(lanesCfg().get("sem_meta_na_rota"), 0.05);
    }

    /** The screen shows "?" when no lane of a pick passes this. */
    public double unsureBelow() {
        return num(lanesCfg().get("incerto_abaixo"), 0.6);
    }

    /**
     * Rodada 20.b: the champions with their lane chances: the meta's presence share in each lane (the seed's lanes the
     * meta does not show get a small weight), else the seed's order; the possible lanes are the seed's plus the meta's
     * above the seed's minimum share.
     */
    public static List<DraftModel.Champ> withLanes(List<DraftModel.Champ> out, Map<String, Map<String, DraftModel.Meta>> meta,
                                                   DraftModel.Weights w, double minShare, double unseenSeedLane) {
        for (DraftModel.Champ c : out) {
            Map<String, DraftModel.Meta> m = meta == null ? null : meta.get(c.name);
            if (m == null) {
                m = new LinkedHashMap<>();
            }
            double total = 0;
            for (DraftModel.Meta x : m.values()) {
                total += Math.max(0, x.presence);
            }
            c.possibleLanes = new ArrayList<>(c.lanes);
            if (total <= 0) {
                c.lanePrior = DraftModel.seedPrior(c.lanes, w.seedLaneOrder);
                continue;
            }
            Map<String, Double> prior = new LinkedHashMap<>();
            for (Map.Entry<String, DraftModel.Meta> e : m.entrySet()) {
                double share = Math.max(0, e.getValue().presence) / total;
                prior.put(e.getKey(), share);
                if (share >= minShare && !c.possibleLanes.contains(e.getKey())) {
                    c.possibleLanes.add(e.getKey());
                }
            }
            for (String l : c.lanes) {
                prior.merge(l, unseenSeedLane, Math::max);
            }
            double sum = 0;
            for (double d : prior.values()) {
                sum += d;
            }
            final double total2 = sum;
            prior.replaceAll((k, v) -> v / total2);
            c.lanePrior = prior;
        }
        return out;
    }

    /** The champions of an elo with their lane chances. */
    public List<DraftModel.Champ> champs(String elo, DraftModel.Weights w) {
        return laned(meta(elo), w);
    }

    /** What the real matches show of where a champion plays (the app's own; the site has none). */
    public static class RealLanes {
        public int matches;
        /** With the jungle's spell. */
        public int jungle;
        /** With a support item, without that spell. */
        public int support;
    }

    protected RealLanes realLanes(String champion) {
        return null;
    }

    private List<DraftModel.Champ> laned(Map<String, Map<String, DraftModel.Meta>> meta, DraftModel.Weights w) {
        List<DraftModel.Champ> out = withLanes(baseChamps(), meta, w, minShare(), unseenSeedLane());
        double worth = num(lanesCfg().get("partidas_do_meta"), 10);
        for (DraftModel.Champ c : out) {
            withReal(c, realLanes(c.name), worth, minShare());
        }
        return out;
    }

    /**
     * A champion's lane chances with its real matches: the spell tells the jungle and the item the support; what is left
     * goes to the other lanes in the proportion they had. The meta counts as {@code worth} matches.
     */
    static void withReal(DraftModel.Champ c, RealLanes r, double worth, double minShare) {
        if (r == null || r.matches <= 0) {
            return;
        }
        double rest = 0;
        for (Map.Entry<String, Double> e : c.lanePrior.entrySet()) {
            rest += JUNGLE.equals(e.getKey()) || SUPPORT.equals(e.getKey()) ? 0 : e.getValue();
        }
        int others = r.matches - r.jungle - r.support;
        if (others > 0 && rest <= 0) {
            return;   // it plays a lane nothing here names: the meta stays
        }
        Map<String, Double> out = new LinkedHashMap<>();
        Map<String, Double> seen = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : c.lanePrior.entrySet()) {
            seen.put(e.getKey(), JUNGLE.equals(e.getKey()) || SUPPORT.equals(e.getKey()) || rest <= 0 ? 0.0 : others * e.getValue() / rest);
        }
        seen.put(JUNGLE, (double) r.jungle);
        seen.put(SUPPORT, (double) r.support);
        for (Map.Entry<String, Double> e : seen.entrySet()) {
            double share = (worth * c.lanePrior.getOrDefault(e.getKey(), 0.0) + e.getValue()) / (worth + r.matches);
            if (share > 0) {
                out.put(e.getKey(), share);
            }
            if (share >= minShare && !c.possibleLanes.contains(e.getKey())) {
                c.possibleLanes.add(e.getKey());
            }
        }
        c.lanePrior = out;
    }

    private static final String JUNGLE = "Selva";
    private static final String SUPPORT = "Suporte";

    /** Rodada 20.b: each champion's possible lanes (the seed's plus the meta's above the minimum), for the screen's prefill. */
    public Map<String, List<String>> possibleLanes(String elo) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (DraftModel.Champ c : champs(elo, weights())) {
            out.put(c.name, c.possibleLanes);
        }
        return out;
    }

    /** The draft's weights from the seed (and the measured calibration when it predicts out of sample). */
    @SuppressWarnings("unchecked")
    public DraftModel.Weights weights() {
        Map<String, Object> nota = catalog.section("nota");
        Map<String, Object> p = map(nota.get("pesos"));
        Map<String, Object> comp = map(nota.get("composicao"));
        Map<String, Object> m = map(nota.get("meta"));
        DraftModel.Weights w = new DraftModel.Weights();
        w.meta = num(p.get("meta"), w.meta);
        w.lane = num(p.get("rota"), w.lane);
        w.matchup = num(p.get("matchup"), w.matchup);
        w.composition = num(p.get("composicao"), w.composition);
        w.counter = num(p.get("contra"), w.counter);
        w.flex = num(p.get("flex"), w.flex);
        Map<String, Object> fx = map(nota.get("flex"));
        w.flexMin = num(fx.get("presenca_real"), w.flexMin);
        Map<String, Object> ct = map(nota.get("contra"));
        w.counterMechanics = num(ct.get("mecanicas"), w.counterMechanics);
        w.counterFullAfter = (int) num(ct.get("cheio_com"), w.counterFullAfter);
        w.counterTop = num(ct.get("mais_forte"), w.counterTop);
        w.banCounter = num(ct.get("banimentos"), w.banCounter);
        w.counterProfile = num(ct.get("perfis"), w.counterProfile);
        if (ct.get("perfis_vencem") instanceof Map) {
            ((Map<String, Object>) ct.get("perfis_vencem")).forEach((k, v) -> {
                List<String> beaten = new ArrayList<>();
                if (v instanceof List) {
                    ((List<Object>) v).forEach(x -> beaten.add(String.valueOf(x)));
                }
                w.profileBeats.put(k, beaten);
            });
        }
        w.metaPresence = num(m.get("presenca"), w.metaPresence);
        w.metaBan = num(m.get("banimento"), w.metaBan);
        w.metaWin = num(m.get("vitoria"), w.metaWin);
        w.metaWinScale = num(m.get("vitoria_escala"), w.metaWinScale);
        w.magicMin = num(comp.get("dano_magico_min"), w.magicMin);
        w.physicalMin = num(comp.get("dano_fisico_min"), w.physicalMin);
        w.frontline = (int) num(comp.get("linha_de_frente"), w.frontline);
        w.control = (int) num(comp.get("controle"), w.control);
        w.initiation = (int) num(comp.get("iniciacao"), w.initiation);
        w.longRange = (int) num(comp.get("alcance_longo"), w.longRange);
        w.healShield = (int) num(comp.get("cura_escudo"), w.healShield);
        w.scaling = num(comp.get("escalonamento"), w.scaling);
        w.beam = (int) num(nota.get("feixe"), w.beam);
        Map<String, Object> lc = map(nota.get("rotas"));
        if (lc.get("ordem_seed") instanceof List) {
            List<Object> o = (List<Object>) lc.get("ordem_seed");
            w.seedLaneOrder = new double[o.size()];
            for (int i = 0; i < o.size(); i++) {
                w.seedLaneOrder[i] = num(o.get(i), 0.05);
            }
        }
        w.userLaneMin = num(lc.get("marcada_minimo"), w.userLaneMin);
        w.undefinedLane = num(lc.get("indefinido"), w.undefinedLane);
        w.laneFitMin = num(lc.get("encaixe_minimo"), w.laneFitMin);
        map(nota.get("calibracao")).forEach((k, v) -> w.calibration.put(k, num(v, 1)));
        // the measured calibration only when it predicts out of sample (else the seed's)
        Double corr = calibrationInfo().get("correlacao_validada");
        if ((corr == null ? 0.0 : corr) >= num(nota.get("calibracao_minima"), 0.3)) {
            w.calibration.putAll(calibration());
        }
        return w;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    /**
     * The board of a game: the picks (Rodada 20.b: with their possible lanes and the lane fixed on the loading screen, if
     * any), the predictions fixed on empty cards, what each side cannot pick.
     */
    public DraftModel.Board board(LiveGameModel.Game g) {
        catalog.upgrade(g);
        DraftModel.Board b = new DraftModel.Board();
        for (String side : sides()) {
            List<LiveGameModel.Player> ps = g.team(side).players;
            for (int i = 0; i < ps.size(); i++) {
                LiveGameModel.Player p = ps.get(i);
                DraftModel.Pick pick = null;
                if (p.champion != null && !p.champion.trim().isEmpty()) {
                    pick = new DraftModel.Pick(side, p.champion, p.lane, false);
                    pick.lanes = p.lanes == null ? null : new ArrayList<>(p.lanes);
                } else {
                    String pred = g.predictions == null ? null : g.predictions.get(side + ":" + i);
                    if (pred != null && !pred.trim().isEmpty()) {
                        pick = new DraftModel.Pick(side, pred, p.lane, true);
                    }
                }
                if (pick != null) {
                    pick.slot = i;
                    b.picks.add(pick);
                }
            }
            b.order = pickOrder(g);
            Set<String> off = new LinkedHashSet<>(catalog.unavailable(g, side));
            b.unavailable.put(side, off);
        }
        return b;
    }

    private static List<String> sides() {
        List<String> out = new ArrayList<>();
        out.add(LiveGameModel.BLUE);
        out.add(LiveGameModel.RED);
        return out;
    }

    /** The model of a request: profiles, the meta of the game's elo, the tables (the duo where both partners are known). */
    public DraftModel model(LiveGameModel.Game g, DraftModel.Board board, DraftModel.Weights w) {
        Map<String, String> sideOf = new LinkedHashMap<>();
        Map<String, String> laneOf = new LinkedHashMap<>();
        for (DraftModel.Pick p : board.picks) {
            sideOf.put(p.champion, p.side);
        }
        DraftModel.Matchup m = (a, b, lane) -> {
            if ("Dragão".equals(lane) || "Suporte".equals(lane)) {
                // the duo: the partners of a (its side: the board's, or the other of b's) and of b
                String bs = sideOf.get(b);
                String as = sideOf.containsKey(a) ? sideOf.get(a)
                        : bs == null ? null : LiveGameModel.BLUE.equals(bs) ? LiveGameModel.RED : LiveGameModel.BLUE;
                String partnerLane = "Dragão".equals(lane) ? "Suporte" : "Dragão";
                String pa = as == null ? null : laneOf.get(as + "|" + partnerLane);
                String pb = bs == null ? null : laneOf.get(bs + "|" + partnerLane);
                if (pa != null && pb != null) {
                    String da = "Dragão".equals(lane) ? a + "+" + pa : pa + "+" + a;
                    String db = "Dragão".equals(lane) ? b + "+" + pb : pb + "+" + b;
                    Double d = advantage(da, db, DUO);
                    if (d != null) {
                        return d;
                    }
                }
            }
            return advantage(a, b, lane);
        };
        Map<String, Map<String, DraftModel.Meta>> mt = meta(g.elo);
        Map<String, List<String>> labels = w.counterProfile == 0 ? new LinkedHashMap<>() : profileLabels();
        DraftModel model = new DraftModel(laned(mt, w), mt, m, w, catalog.lanes())
                .withPunish(punish())
                .withProfiles(labels);
        // Rodada 20.b: the duo's partners by the most likely assignment of each team
        for (String side : sides()) {
            List<DraftModel.Pick> ps = board.of(side);
            List<String> likely = model.likelyLanes(board, side);
            for (int i = 0; i < ps.size(); i++) {
                laneOf.put(side + "|" + likely.get(i), ps.get(i).champion);
            }
        }
        return model;
    }

    /** Rodada 20.b: a team's lane distribution for the screen: each pick's lane chances and each lane's chance of being open. */
    public static class LaneView {
        /** Board order (slot = the card; -1 = a hypothetical pick of the tree). */
        public List<Map<String, Object>> picks = new ArrayList<>();
        public Map<String, Double> open = new LinkedHashMap<>();
        public boolean relaxed;
    }

    public static LaneView laneView(DraftModel model, DraftModel.Board b, String side) {
        LaneAssignment.Result a = model.assignment(b, side);
        LaneView v = new LaneView();
        List<DraftModel.Pick> ps = b.of(side);
        List<String> lanes = model.lanes();
        for (int i = 0; i < ps.size(); i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("slot", ps.get(i).slot);
            m.put("champion", ps.get(i).champion);
            m.put("predicted", ps.get(i).predicted);
            m.put("fixed", ps.get(i).lane);
            Map<String, Double> d = new LinkedHashMap<>();
            for (int l = 0; l < lanes.size(); l++) {
                if (a.marginal[i][l] >= 0.005) {
                    d.put(lanes.get(l), Math.round(a.marginal[i][l] * 1000) / 1000.0);
                }
            }
            m.put("lanes", d);
            m.put("likely", lanes.get(a.best[i]));
            v.picks.add(m);
        }
        for (int l = 0; l < lanes.size(); l++) {
            v.open.put(lanes.get(l), Math.round(a.open[l] * 1000) / 1000.0);
        }
        v.relaxed = a.relaxed;
        return v;
    }

    /**
     * Rodada 20.b: fills, in place, every picked (or predicted) card's lane that is still open with the one of the most
     * likely whole assignment of its team (the per-player panels read lanes from it).
     */
    public LiveGameModel.Game resolveInPlace(LiveGameModel.Game c) {
        DraftModel.Board b = board(c);
        DraftModel model = model(c, b, weights());
        for (String side : sides()) {
            List<DraftModel.Pick> ps = b.of(side);
            List<String> likely = model.likelyLanes(b, side);
            for (int i = 0; i < ps.size(); i++) {
                LiveGameModel.Player p = c.team(side).players.get(ps.get(i).slot);
                if (p.lane == null) {
                    p.lane = likely.get(i);
                }
            }
        }
        return c;
    }

    /** The picks in the order of the game's format (sides only). */
    public List<String> pickOrder(LiveGameModel.Game g) {
        List<String> out = new ArrayList<>();
        for (DraftBook.Turn t : catalog.format(g.mode).turns) {
            if ("escolha".equals(t.action)) {
                out.add(t.side);
            }
        }
        return out;
    }

    public static class Suggestions {
        public DraftBook.Turn next;
        public String ally;
        public String enemy;
        public List<DraftModel.Scored> predictions = new ArrayList<>();
        public List<DraftModel.Scored> recommendations = new ArrayList<>();
        public List<DraftModel.Scored> bans = new ArrayList<>();
        public DraftModel.Node node;
        public Map<String, Object> meta;
        public Map<String, Double> calibration;
        public Map<String, Double> calibrationInfo;
        /** The measured calibration is in the weights (its validated correlation passed the seed's minimum). */
        public boolean calibrationApplied;
        public int measuredRows;
        public DraftModel.Weights weights;
        /** Rodada 20.b: each side's lane distribution (after the branch's picks). */
        public Map<String, LaneView> lanes = new LinkedHashMap<>();
        /** Rodada 20.b: the screen shows "?" below this. */
        public double unsureBelow;
        /** Rodada 20.b: the mechanics that punish are in the counter-pick risk (false while they are computed). */
        public boolean mechanics;
    }

    /**
     * The lists for a game, after the branch {@code path} (hypothetical picks, in order): the enemy's 5 most likely next
     * picks, the ally's 5 best, the 5 bans, and the node of the branch (the beam's children of the side that picks next).
     */
    public Suggestions suggest(LiveGameModel.Game g, List<DraftModel.Pick> path) {
        List<DraftModel.Pick> branch = path == null ? new ArrayList<>() : path;
        DraftModel.Board base = board(g);
        DraftModel.Board b = base;
        for (DraftModel.Pick p : branch) {
            b = b.with(p);
        }
        DraftModel.Weights w = weights();
        DraftModel model = model(g, b, w);
        Suggestions s = new Suggestions();
        s.next = catalog.next(g);
        s.ally = g.allySide == null ? LiveGameModel.BLUE : g.allySide;
        s.enemy = g.enemyOf(s.ally);
        int k = w.beam;
        s.predictions = model.rank(b, s.enemy, k);
        s.recommendations = model.rank(b, s.ally, k);
        s.bans = model.threats(b, s.ally, k);
        s.node = model.expand(base, branch, pickOrder(g));
        s.meta = metaInfo();
        s.calibration = calibration();
        s.calibrationInfo = calibrationInfo();
        s.calibrationApplied = !w.calibration.isEmpty() && !s.calibration.isEmpty();
        s.measuredRows = measuredRows();
        s.weights = w;
        s.lanes.put(LiveGameModel.BLUE, laneView(model, b, LiveGameModel.BLUE));
        s.lanes.put(LiveGameModel.RED, laneView(model, b, LiveGameModel.RED));
        s.unsureBelow = unsureBelow();
        s.mechanics = punish() != null;
        return s;
    }
}
