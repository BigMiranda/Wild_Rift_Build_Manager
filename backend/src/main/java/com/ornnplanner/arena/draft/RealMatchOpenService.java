package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.engine.TimelineEngine;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import com.ornnplanner.arena.ArenaSetup;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 29, part 3: a real match's player opened elsewhere. Its build is a build that is not saved (the planner opens it
 * as a draft; "salvar como build" keeps it, private, with its origin in the note): the champion, the runes and spells
 * read, the path (the user's, else the estimate) as purchases with the given minutes as purchase moments, the gold and
 * experience per minute of the player's real totals over the match's length. The Arena gets the calibration's fight (the
 * 5 x 5 at the end) or the player against its real lane opponent; the simulated match gets the ten seats with these
 * builds, each in its lane.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RealMatchOpenService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    /** The calibration's lanes as the simulated match's roles. */
    private static final Map<String, String> ROLE = Map.of("Barão", "barao", "Selva", "selva", "Meio", "meio", "Dragão", "dupla", "Suporte", "suporte");

    private final JdbcTemplate jdbc;
    private final RealCalibrationService calibration;
    private final RealMatchScreenService screen;
    private final UserPathService paths;
    private final LeagueService league;
    private final PlannerService planner;
    private final com.ornnplanner.arena.MatchService matchService;
    private final com.ornnplanner.seed.ItemEffectCatalog itemEffects;

    public RealMatchOpenService(JdbcTemplate jdbc, RealCalibrationService calibration, RealMatchScreenService screen, UserPathService paths,
                                LeagueService league, PlannerService planner, com.ornnplanner.arena.MatchService matchService,
                                com.ornnplanner.seed.ItemEffectCatalog itemEffects) {
        this.matchService = matchService;
        this.itemEffects = itemEffects;
        this.jdbc = jdbc;
        this.calibration = calibration;
        this.screen = screen;
        this.paths = paths;
        this.league = league;
        this.planner = planner;
    }

    private RealCalibrationService.Player player(RealCalibrationService.Ready r, String key) {
        return r.players.stream().filter(p -> p.key.equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Jogador " + key + " não está na partida " + r.id + " ou não tem campeão."));
    }

    // ------------------------------------------------------------------ the build

    /**
     * A player's build as the planner reads it, not saved: its origin in the note ("da partida X, jogador Y"), which
     * path it follows in {@code caminho}: usuario (the user's, with its minutes) or partida (the slots' order, boots by the
     * progression).
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> build(long matchId, String key) {
        RealCalibrationService.Ready r = calibration.match(matchId);
        RealCalibrationService.Player p = player(r, key);
        Map<String, Object> saved = paths.find(matchId, key);
        Map<String, Object> path = null;
        if (saved != null && UserPathService.differences((Map<String, Object>) saved.get("caminho"), paths.gearOf(matchId, key)).isEmpty()) {
            path = (Map<String, Object>) saved.get("caminho");
        }
        BuildData.Build b = of(r, p, path);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("build", b);
        out.put("caminho", path != null ? "usuario" : "partida");
        out.put("campeao", p.champion);
        return out;
    }

    /** The build of a player: the given path (null = the estimated order, no minutes) over the champion's base. */
    @SuppressWarnings("unchecked")
    BuildData.Build of(RealCalibrationService.Ready r, RealCalibrationService.Player p, Map<String, Object> path) {
        BuildData.Build base = JSON.convertValue(league.base(p.champion), BuildData.Build.class);
        BuildData.Build b = new BuildData.Build();
        b.id = null;
        b.folderId = folder();
        b.unitCode = base.unitCode;
        b.championSetup = base.championSetup;
        b.itemSetup = base.itemSetup;
        String date = r.date == null ? "" : " (" + r.date.replace('T', ' ') + ")";
        b.name = p.champion + " · partida " + r.id + " · " + p.key;
        b.note = "Da partida " + r.id + date + ", jogador " + p.key + " (" + p.champion + "). Caminho: "
                + (path != null ? "dado pelo usuário" : p.path != null ? "a ordem dada pelo usuário"
                : "a ordem dos espaços da partida (as botas onde a progressão as compra, EST)") + ".";
        b.runePage = p.page;
        b.spells = new ArrayList<>(p.spells);
        b.matchEnd = r.minute;
        b.goldPerMin = p.gold != null && p.gold > TimelineEngine.STARTING_GOLD ? Math.round((p.gold - TimelineEngine.STARTING_GOLD) / r.minute) : base.goldPerMin;
        // the screen's "EXP total" is on another scale than the levels' table: only the share against the match's mean counts
        b.xpPerMin = Math.round(RealCalibrationService.XP_PER_MIN * p.xpFactor);
        Map<String, Long> ids = new LinkedHashMap<>();
        for (Model.ItemDef i : planner.itemViews()) {
            ids.put(i.name, i.id);
        }
        if (path != null) {
            for (Object o : (List<Object>) path.getOrDefault("itens", List.of())) {
                Map<String, Object> step = (Map<String, Object>) o;
                if (step.get("minuto") instanceof Number) {
                    BuildData.Step m = new BuildData.Step();
                    m.kind = BuildData.Step.MOMENT;
                    m.atMinute = ((Number) step.get("minuto")).doubleValue();
                    m.includeConditional = true;
                    b.steps.add(m);
                }
                for (Object c : (List<Object>) step.getOrDefault("componentes", List.of())) {
                    Long id = ids.get(String.valueOf(c));
                    if (id != null) {
                        b.steps.add(new BuildData.Step(id, true));
                    }
                }
                Long id = ids.get(String.valueOf(step.get("nome")));
                if (id != null) {
                    b.steps.add(new BuildData.Step(id, true));
                }
            }
            if (path.get("habilidades") instanceof List && !((List<Object>) path.get("habilidades")).isEmpty()) {
                BuildData.ChampionSetup cs = b.championSetup != null ? JSON.convertValue(b.championSetup, BuildData.ChampionSetup.class)
                        : new BuildData.ChampionSetup();
                List<String> levels = new ArrayList<>();
                for (Object x : (List<Object>) path.get("habilidades")) {
                    levels.add(String.valueOf(x));
                }
                cs.skillLevels = levels;
                b.championSetup = cs;
            }
        } else {
            // the match's order (its slots), not the progression's: what the player really bought first comes first
            for (Long id : p.path != null ? p.path : calibration.matchOrder(r, p)) {
                b.steps.add(new BuildData.Step(id, true));
            }
        }
        stackRates(b, p);
        return b;
    }

    /**
     * The build's rate of each stacking effect whose stacks the match read over the item's icon (Coração de Aço's
     * health gained): the stacks per minute held that reach the read amount at the match's end. The rate is EST: a
     * stack's worth is taken at the health halfway through its growth.
     */
    void stackRates(BuildData.Build b, RealCalibrationService.Player p) {
        for (RealCalibrationService.Stacked st : p.stacked) {
            Double rate = stackRate(b, st);
            if (rate == null) {
                continue;
            }
            BuildData.ItemSetup setup = b.itemSetup == null ? new BuildData.ItemSetup()
                    : JSON.convertValue(b.itemSetup, BuildData.ItemSetup.class);
            BuildData.RatePeriod period = new BuildData.RatePeriod();
            period.perMinute = Math.round(rate * 100) / 100.0;
            setup.rates.put(st.effectKey, new ArrayList<>(List.of(period)));
            b.itemSetup = setup;
        }
    }

    /** Stacks per minute held that give `st.amount` of its stat by the build's match end; null = not an effect with a rate. */
    Double stackRate(BuildData.Build b, RealCalibrationService.Stacked st) {
        if (st.effectKey == null || b.matchEnd == null) {
            return null;
        }
        String effect = st.effectKey.substring(st.effectKey.indexOf('|') + 1);
        com.ornnplanner.seed.EffectSpec.Effect f = itemEffects.effects(st.item).stream()
                .filter(e -> effect.equals(e.name) && e.rate != null).findFirst().orElse(null);
        if (f == null) {
            return null;
        }
        BuildData.Build plain = JSON.convertValue(b, BuildData.Build.class);
        if (plain.itemSetup != null && plain.itemSetup.rates != null) {
            plain.itemSetup.rates.remove(st.effectKey);
        }
        com.ornnplanner.engine.Model.TimelineResult t = planner.calculate(plain);
        Double bought = null;
        for (com.ornnplanner.engine.Model.TimelineStep step : t.steps) {
            if (step.itemId == st.itemId && !step.sold && !step.ignored) {
                bought = step.minute;
                break;
            }
        }
        if (bought == null || t.series.isEmpty()) {
            return null;
        }
        Double end = t.series.get(t.series.size() - 1).total.get(st.stat);
        double held = Math.max(1, b.matchEnd - bought);
        double perStack = stackWorth(f.rawLines(), st.stat, (end == null ? 0 : end) + st.amount / 2);
        return perStack <= 0 ? null : st.amount / perStack / held;
    }

    /** What one stack of an effect gives of a stat: its flat lines plus its ratio lines on that stat at this total. */
    static double stackWorth(List<Map<String, Object>> lines, String stat, double total) {
        double v = 0;
        for (Map<String, Object> l : lines) {
            if (!stat.equals(CountedStats.statCode(String.valueOf(l.get("tipo"))))) {
                continue;
            }
            if (l.get("ratio") instanceof Number) {
                if (stat.equals(CountedStats.statCode(String.valueOf(l.get("ref"))))) {
                    v += ((Number) l.get("ratio")).doubleValue() * total;
                }
            } else if (l.get("valor") instanceof Number) {
                v += ((Number) l.get("valor")).doubleValue();
            }
        }
        return v;
    }

    /**
     * Each stacking effect's rate over the real matches whose items show their stacks (the planner's hint): {"item|effect":
     * {media, n}} in stacks per minute held.
     */
    public Map<String, Map<String, Object>> stackRatesOfMatches() {
        Map<String, List<Double>> by = new LinkedHashMap<>();
        for (RealCalibrationService.Ready r : calibration.matches()) {
            for (RealCalibrationService.Player p : r.players) {
                if (p.stacked.isEmpty()) {
                    continue;
                }
                BuildData.Build b;
                try {
                    b = of(r, p, null);
                } catch (RuntimeException e) {
                    continue;
                }
                for (RealCalibrationService.Stacked st : p.stacked) {
                    List<BuildData.RatePeriod> rate = b.itemSetup == null ? null : b.itemSetup.rates.get(st.effectKey);
                    if (rate != null && !rate.isEmpty()) {
                        by.computeIfAbsent(st.effectKey, k -> new ArrayList<>()).add(rate.get(0).perMinute);
                    }
                }
            }
        }
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        by.forEach((k, v) -> {
            double[] ms = RealMatchReportModel.meanSe(v);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("media", Math.round(ms[0] * 100) / 100.0);
            m.put("erro", Math.round(ms[1] * 100) / 100.0);
            m.put("n", v.size());
            out.put(k, m);
        });
        return out;
    }

    private long folder() {
        // a private folder (never one marked for the public export); the first one only when all are public
        Long id = jdbc.queryForObject("SELECT COALESCE(MIN(CASE WHEN publico = 0 THEN id END), MIN(id)) FROM folder", Long.class);
        return id == null ? 0 : id;
    }

    // ------------------------------------------------------------------ the Arena

    /**
     * The Arena's scenario as the screen loads it: {@link #arena}'s places, each fighter with its match build (written
     * out: a scenario's slot only reads a build) at the match's last minute, so the screen shows and edits it.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> arenaForScreen(long matchId, String key, String mode) {
        ArenaSetup.Scenario sc = arena(matchId, key, mode);
        RealCalibrationService.Ready r = calibration.match(matchId);
        Map<String, Object> out = JSON.convertValue(sc, Map.class);
        List<Map<String, Object>> fighters = (List<Map<String, Object>>) out.get("fighters");
        for (int i = 0; i < fighters.size(); i++) {
            RealCalibrationService.Player p = order(r, key, mode).get(i);
            Map<String, Object> built = build(matchId, p.key);
            fighters.get(i).put("build", JSON.convertValue(built.get("build"), Map.class));
            fighters.get(i).put("minute", (double) Math.round(r.minute));
        }
        return out;
    }

    /** The players of {@link #arena}'s scenario, in its fighters' order. */
    private List<RealCalibrationService.Player> order(RealCalibrationService.Ready r, String key, String mode) {
        if ("duelo".equals(mode)) {
            return List.of(player(r, key), player(r, laneOpponent(r.id, key)));
        }
        return r.players;
    }

    /**
     * The Arena's scenario: "time" = the calibration's 5 x 5 at the end (seed 0, as the calibration's first); "duelo" =
     * the player against its lane opponent (the one the user told, else the estimated lanes'), with the end's items.
     */
    @SuppressWarnings("unchecked")
    public ArenaSetup.Scenario arena(long matchId, String key, String mode) {
        RealCalibrationService.Ready r = calibration.match(matchId);
        if (r.skip != null) {
            throw new IllegalArgumentException("Esta partida não pode ser lutada: " + r.skip);
        }
        RealCalibrationService.Player p = player(r, key);
        List<RealCalibrationService.Player> who = new ArrayList<>(r.players);
        String name = "Partida real " + matchId + " · 5 x 5 (a luta da calibração)";
        if ("duelo".equals(mode)) {
            String opp = laneOpponent(matchId, key);
            if (opp == null) {
                throw new IllegalArgumentException("Sem adversário de rota para " + key + ": informe-o nas anotações.");
            }
            who = List.of(p, player(r, opp));
            name = "Partida real " + matchId + " · " + p.champion + " x " + player(r, opp).champion + " (rota)";
        }
        ArenaSetup.Scenario sc = calibration.scenario(r, 0, RealCalibrationService.END, who, null, null, 0);
        sc.name = name;
        return sc;
    }

    /** Rodada 29, part 4: a player's lane opponent in a (variant) match. */
    String laneOpponentOf(RealCalibrationService.Ready r, String key) {
        return laneOpponent(r.id, key);
    }

    /** A player's estimated lane (Barão, Selva, Meio, Dragão, Suporte). */
    @SuppressWarnings("unchecked")
    String laneOf(long matchId, String key) {
        Map<String, String> lanes = (Map<String, String>) screen.screen(matchId).get("rotas");
        return lanes == null ? null : lanes.get(key);
    }

    /** The simulated match's role of each player, by the estimated lanes. */
    @SuppressWarnings("unchecked")
    Map<String, String> roles(long matchId) {
        Map<String, String> lanes = (Map<String, String>) screen.screen(matchId).get("rotas");
        Map<String, String> out = new LinkedHashMap<>();
        if (lanes != null) {
            lanes.forEach((k, v) -> out.put(k, ROLE.get(v)));
        }
        return out;
    }

    /** A player's lane opponent: for the user, the one the form tells; else the estimated lanes'. */
    @SuppressWarnings("unchecked")
    String laneOpponent(long matchId, String key) {
        Map<String, Object> s = screen.screen(matchId);
        Map<String, Object> told = (Map<String, Object>) s.get("adversario_rota");
        if (told != null && key.equals(told.get("de")) && told.get("jogador") != null) {
            return String.valueOf(told.get("jogador"));
        }
        return RealMatchScreenService.opponentOf(key, (Map<String, String>) s.get("rotas"));
    }

    // ------------------------------------------------------------------ the simulated match

    /**
     * The simulated match's seats: the ten players with their builds (not saved), each side as in the match (a = blue),
     * each in its estimated lane; the limit is the match's length.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> match(long matchId) {
        RealCalibrationService.Ready r = calibration.match(matchId);
        Map<String, String> lanes = (Map<String, String>) screen.screen(matchId).get("rotas");
        List<Map<String, Object>> seats = new ArrayList<>();
        for (RealCalibrationService.Player p : r.players) {
            Map<String, Object> built = build(matchId, p.key);
            Map<String, Object> seat = new LinkedHashMap<>();
            seat.put("jogador", p.key);
            seat.put("team", p.team);
            seat.put("role", lanes == null ? null : ROLE.get(lanes.get(p.key)));
            seat.put("build", built.get("build"));
            seat.put("caminho", built.get("caminho"));
            seat.put("label", p.champion + " · " + p.key + " (partida " + matchId + ")");
            // the simulated match plays every champion with a sheet; C or D (estimated geometry) with a warning
            seat.put("joga", matchService.hasSheet(p.champion));
            seat.put("ficha", matchService.quality(p.champion));
            seats.add(seat);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seats", seats);
        out.put("limit", Math.round(r.minute));
        for (int team = 0; team < 2; team++) {
            final int side = team;
            out.put(team == 0 ? "jogam_azul" : "jogam_vermelho", seats.stream().filter(s -> (Integer) s.get("team") == side && (Boolean) s.get("joga")).count());
        }
        out.put("partida", matchId);
        return out;
    }
}
