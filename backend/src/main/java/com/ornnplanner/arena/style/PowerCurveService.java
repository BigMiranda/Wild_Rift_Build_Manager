package com.ornnplanner.arena.style;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.ArenaSetup;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.purpose.RealCaseModel;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.seed.NucleoJson;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The fights behind the power timing (seed {@code poder_<patch>.yml}): a champion at several minutes, in its lane and in
 * a team fight where it takes its lane's place in a fixed team. Every champion of a lane fights the same fights (the
 * same opponents, builds and seeds), so that only the champion changes; {@link PowerCurveModel} reads the curve.
 * Measured by hand ({@code PowerCurveReportTest}); the app reads the kept result ({@link PowerCurveCatalog}).
 */
@Service
@Profile("!publico")
public class PowerCurveService {

    private static final ObjectMapper JSON = NucleoJson.mapper();

    private final Map<String, Object> seed;
    private final StyleService styles;
    private final LeagueService league;
    private final ArenaService arena;
    private final ChampionProfiles profiles;
    private final Map<String, StyleService.Style> likeliest = new java.util.concurrent.ConcurrentHashMap<>();

    public PowerCurveService(@Value("${planner.seed.power:classpath:seed/poder_7_3h.yml}") Resource file, StyleService styles,
                             @Lazy LeagueService league, ArenaService arena, ChampionProfiles profiles) {
        try (InputStream in = file.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.styles = styles;
        this.league = league;
        this.arena = arena;
        this.profiles = profiles;
    }

    public Map<String, Object> seed() {
        return seed;
    }

    /** One fight of the curve; {@code shift} = minutes of gold and levels the champion alone has more (or less). */
    public static class Spec {
        public String champion;
        public String lane;
        /** rota | equipe */
        public String type;
        public double minute;
        public double shift;
        public String opponent;
        public int seed;

        public String key() {
            return String.join("|", champion, lane, type, String.valueOf(minute), String.valueOf(shift), opponent, String.valueOf(seed));
        }

        /** What every random choice comes from: the fight, never the champion. */
        long sample() {
            return Math.abs((long) String.join("|", lane, type, String.valueOf(minute), opponent, String.valueOf(seed)).hashCode()) * 7919 + seed;
        }
    }

    /** Every fight of a champion, in its likeliest style's lane. */
    @SuppressWarnings("unchecked")
    public List<Spec> specs(String champion) {
        ChampionProfiles.Profile p = profiles.of(champion);
        if (p == null) {
            throw new IllegalArgumentException("Campeão desconhecido: " + champion + ".");
        }
        String lane = styleOf(p.name).lane;
        Map<String, Object> seeds = map(seed.get("sementes"));
        Map<String, Object> edge = map(seed.get("vantagem"));
        List<Spec> out = new ArrayList<>();
        map(seed.get("minutos")).forEach((type, minutes) -> {
            for (Object m : (List<Object>) minutes) {
                add(out, p.name, lane, type, num(m), 0, (int) num(seeds.get(type)));
            }
        });
        double d = num(edge.get("diferenca"));
        for (double shift : new double[] {-d, d}) {
            add(out, p.name, lane, "equipe", num(edge.get("minuto")), shift, (int) num(edge.get("sementes")));
        }
        return out;
    }

    /** The champion's likeliest style, read once (it goes through the builds and campaigns of the database). */
    private StyleService.Style styleOf(String champion) {
        return likeliest.computeIfAbsent(champion, c -> {
            List<StyleService.Style> all = styles.styles(c);
            if (!all.isEmpty()) {
                return all.get(0);
            }
            StyleService.Style bare = new StyleService.Style();   // no style fits: its first lane, the base page
            List<String> lanes = profiles.of(c).lanes;
            bare.lane = lanes.isEmpty() ? "Meio" : lanes.get(0);
            return bare;
        });
    }

    @SuppressWarnings("unchecked")
    private void add(List<Spec> out, String champion, String lane, String type, double minute, double shift, int seeds) {
        for (Object o : (List<Object>) map(seed.get("oponentes")).get(lane)) {
            for (int i = 0; i < seeds; i++) {
                Spec s = new Spec();
                s.champion = champion;
                s.lane = lane;
                s.type = type;
                s.minute = minute;
                s.shift = shift;
                s.opponent = String.valueOf(o);
                s.seed = i;
                out.add(s);
            }
        }
    }

    /** Runs a fight and measures it (nothing is kept here). */
    public Map<String, Double> fight(Spec sp) {
        StyleService.Style style = styleOf(sp.champion);
        String brain = String.valueOf(seed.getOrDefault("cerebro", "auto"));
        LeagueModel.Bout b = new LeagueModel.Bout();
        b.player = sp.champion;
        b.opponent = sp.opponent;
        b.minute = sp.minute;
        b.seed = sp.seed;
        b.sample = sp.sample();
        String rift = "Suporte".equals(sp.lane) ? "dragao" : RealCaseModel.riftLane(sp.lane);
        boolean lane = "rota".equals(sp.type);
        b.type = lane && rift != null ? "rota" : "aberto";
        b.lane = lane ? rift : null;
        b.duration = num(map(seed.get("duracao")).get(sp.type));
        ArenaSetup.Scenario sc = league.scenario(b, brain);
        ArenaSetup.Slot me = sc.fighters.get(0);
        dress(me, style, brain);
        if (sp.shift != 0) {
            me.minute = sp.minute + sp.shift;
            me.holdItems = league.items(sp.champion, me.minute, List.of(sp.opponent), b.sample * 31 + 1, null);
        }
        if (!lane) {
            team(sc, sp, b, me.x, brain);
        }
        double[] pace = {num(map(seed.get("ritmo")).get("ouro")), num(map(seed.get("ritmo")).get("xp"))};
        for (int i = 0; i < sc.fighters.size(); i++) {
            pace(sc.fighters.get(i), pace, i == 0 ? sp.champion : null);
        }
        ArenaModel.Result r = arena.runQuiet(sc);
        return measure(sc, r, me);
    }

    /**
     * Everyone earns at the same pace, and the build's timeline reaches the fight's minute (a base build without purchases
     * ends at minute 3, and with it the level). The measured champion also gains its passive's stacks at the seed's rate
     * (the fight does not play them).
     */
    private void pace(ArenaSetup.Slot s, double[] pace, String champion) {
        BuildData.Build b = JSON.convertValue(s.build, BuildData.Build.class);
        b.goldPerMin = pace[0];
        b.xpPerMin = pace[1];
        b.matchEnd = Math.ceil(s.minute) + 1;
        map(map(seed.get("acumulos")).get(champion)).forEach((effect, perMinute) -> {
            BuildData.RatePeriod r = new BuildData.RatePeriod();
            r.start = 1;
            r.perMinute = num(perMinute);
            b.championSetup = b.championSetup == null ? new BuildData.ChampionSetup() : b.championSetup;
            b.championSetup.rates.put(effect, new ArrayList<>(List.of(r)));
        });
        s.build = b;
    }

    private static void dress(ArenaSetup.Slot me, StyleService.Style style, String brain) {
        BuildData.Build build = JSON.convertValue(me.build, BuildData.Build.class);
        if (build.runePage == null) {
            build.runePage = new BuildData.RunePage();
        }
        if (style.keystone != null) {
            build.runePage.keystone = style.keystone;
        }
        if (style.secondary != null) {
            build.runePage.secondaryRune = style.secondary;
        }
        me.build = build;
        me.brain = brain;
        me.plan = style.plan;
        me.style = style.posture;
    }

    /** The other eight: each side's champion of every other lane. */
    private void team(ArenaSetup.Scenario sc, Spec sp, LeagueModel.Bout b, double cx, String brain) {
        double dist = num(seed.get("distancia"));
        Map<String, Object> teams = map(seed.get("equipe"));
        List<String> mine = others(map(teams.get("aliados")), sp);
        List<String> theirs = others(map(teams.get("inimigos")), sp);
        for (int side = 0; side < 2; side++) {
            List<String> team = side == 0 ? mine : theirs;
            for (int i = 0; i < team.size(); i++) {
                ArenaSetup.Slot s = league.slot(team.get(i), side, b, side == 0 ? theirs : mine, b.sample * (side == 0 ? 13 : 17) + i, brain);
                s.x = side == 0 ? cx - 80 - 60.0 * i : cx + dist + 80 + 60.0 * i;
                s.y = (i % 2 == 0 ? 1 : -1) * (150.0 + 60 * i);
                sc.fighters.add(s);
            }
        }
    }

    /** A team without the champion's lane; who repeats one of the two in the duel stays (the fight allows twins). */
    private static List<String> others(Map<String, Object> team, Spec sp) {
        List<String> out = new ArrayList<>();
        team.forEach((lane, c) -> {
            if (!lane.equals(sp.lane)) {
                out.add(String.valueOf(c));
            }
        });
        return out;
    }

    private static Map<String, Double> measure(ArenaSetup.Scenario sc, ArenaModel.Result r, ArenaSetup.Slot me) {
        double[] hp = new double[2];
        double[] dealt = new double[2];
        int[] n = new int[2];
        for (ArenaModel.FighterStats x : r.fighters.subList(0, Math.min(sc.fighters.size(), r.fighters.size()))) {
            int side = x.team == 0 ? 0 : 1;
            hp[side] += x.deathTime != null || x.maxHealth <= 0 ? 0 : Math.max(0, Math.min(1, x.health / x.maxHealth));
            dealt[side] += x.dealt;
            n[side]++;
        }
        ArenaModel.FighterStats f = r.fighters.get(0);
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("venceu", r.winner == 0 ? 1.0 : r.winner == 1 ? 0.0 : 0.5);
        m.put("margem", round(hp[0] / Math.max(1, n[0]) - hp[1] / Math.max(1, n[1])));
        m.put("vivo", round((f.deathTime == null ? r.duration : f.deathTime) / Math.max(0.1, r.duration)));
        m.put("dano", round(f.dealt));
        m.put("parte", round(dealt[0] <= 0 ? 0 : f.dealt / dealt[0]));
        m.put("nivel", (double) f.level);
        m.put("itens", (double) (me.holdItems == null ? 0 : me.holdItems.size()));
        return m;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
