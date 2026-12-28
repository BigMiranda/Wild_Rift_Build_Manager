package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.guide.ChampionExamples;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 20, Parte 3: the draft's lists for a followed match: for the next pick of each side, the 5 most likely enemy
 * picks (prediction) and the 5 best for the ally (recommendation), the bans (the 5 that threaten the ally most) and the
 * tree of scenarios (beam 5, a branch expanded on demand), from {@link DraftModel} over the profiles, the imported meta
 * and the measured tables.
 */
@Service
public class DraftService {

    private final DraftCatalog catalog;
    private final ChampionProfiles profiles;
    private final MetaStats meta;
    private final DraftTablesService tables;
    private final CounterMechanics mechanics;

    /** Rodada 38: the rule is the core's; the app gives it its profiles, meta, tables and mechanics. */
    private final DraftPrep prep;

    public DraftService(DraftCatalog catalog, ChampionProfiles profiles, MetaStats meta, DraftTablesService tables, CounterMechanics mechanics,
                        ObjectProvider<ChampionExamples> examples) {
        this.catalog = catalog;
        this.profiles = profiles;
        this.meta = meta;
        this.tables = tables;
        this.mechanics = mechanics;
        this.prep = new DraftPrep(catalog) {
            @Override
            protected List<DraftModel.Champ> baseChamps() {
                return DraftService.champs(DraftService.this.profiles);
            }

            @Override
            protected RealLanes realLanes(String champion) {
                ChampionExamples e = examples.getIfAvailable();
                return e == null ? null : e.lanes(champion);
            }

            @Override
            protected Map<String, Map<String, DraftModel.Meta>> meta(String elo) {
                return DraftService.this.meta.of(elo);
            }

            @Override
            protected Double advantage(String a, String b, String lane) {
                return DraftService.this.tables.advantage(a, b, lane);
            }

            @Override
            protected DraftModel.Punish punish() {
                return DraftService.this.punish();
            }

            @Override
            protected Map<String, List<String>> profileLabels() {
                return DraftService.this.profileLabels();
            }

            @Override
            protected Map<String, Double> calibration() {
                return DraftService.this.tables.calibration();
            }

            @Override
            protected Map<String, Double> calibrationInfo() {
                return DraftService.this.tables.calibrationInfo();
            }

            @Override
            protected Map<String, Object> metaInfo() {
                return DraftService.this.meta.info();
            }

            @Override
            protected int measuredRows() {
                return DraftService.this.tables.status().rows;
            }
        };
    }

    /** What the draft reads of every champion (the profiles: classes, damage, toughness, control, range, sustain). */
    public static List<DraftModel.Champ> champs(ChampionProfiles profiles) {
        List<ChampionProfiles.Profile> all = profiles.all();
        List<Double> durab = new ArrayList<>();
        for (ChampionProfiles.Profile p : all) {
            durab.add(durability(p));
        }
        durab.sort(Double::compare);
        double front = durab.isEmpty() ? 0 : durab.get((int) Math.floor(durab.size() * 0.7));
        List<DraftModel.Champ> out = new ArrayList<>();
        for (ChampionProfiles.Profile p : all) {
            DraftModel.Champ c = new DraftModel.Champ();
            c.name = p.name;
            c.lanes = new ArrayList<>(p.lanes);
            c.subclasses = new ArrayList<>(p.subclasses);
            c.classes = new ArrayList<>(p.mainClasses);
            c.physical = p.physical + p.trueDamage / 2;
            c.magic = p.magic + p.trueDamage / 2;
            c.frontline = durability(p) >= front;
            int strong = 0;
            for (Map.Entry<String, Integer> e : p.control.entrySet()) {
                if (!"lentidao".equals(e.getKey())) {
                    strong += e.getValue();
                }
            }
            c.control = strong > 0;
            c.initiation = c.control && p.mobility > 0;
            c.longRange = p.attackRange >= 500;
            c.healShield = p.heals + p.shields > 0;
            boolean early = p.mainClasses.contains("Lutador") || p.mainClasses.contains("Assassino");
            boolean late = p.mainClasses.contains("Atirador") || p.mainClasses.contains("Mago");
            c.early = early && !late ? 1 : late && !early ? -1 : 0;
            c.logPower = Math.log(Math.max(1, p.attackDps + p.abilityDps) * durability(p));
            out.add(c);
        }
        return out;
    }

    /**
     * Rodada 20.b: the champions with their lane chances: the meta's presence share in each lane (the seed's lanes the
     * meta does not show get a small weight), else the seed's order; the possible lanes are the seed's plus the meta's
     * above the seed's minimum share.
     */
    public static List<DraftModel.Champ> champs(ChampionProfiles profiles, Map<String, Map<String, DraftModel.Meta>> meta, DraftModel.Weights w,
                                                double minShare, double unseenSeedLane) {
        return DraftPrep.withLanes(champs(profiles), meta, w, minShare, unseenSeedLane);
    }

    /** Rodada 20.b: each champion's possible lanes (the seed's plus the meta's above the minimum), for the screen's prefill. */
    public Map<String, List<String>> possibleLanes(String elo) {
        return prep.possibleLanes(elo);
    }

    double minShare() {
        return prep.minShare();
    }

    double unseenSeedLane() {
        return prep.unseenSeedLane();
    }

    /** The screen shows "?" when no lane of a pick passes this. */
    public double unsureBelow() {
        return prep.unsureBelow();
    }

    private static double durability(ChampionProfiles.Profile p) {
        return Math.max(1, p.healthLv15) * (1 + (p.armorLv15 + p.magicResistLv15) / 200);
    }

    DraftModel.Weights weights() {
        return prep.weights();
    }

    /**
     * The board of a game: the picks (with their possible lanes and the lane fixed on the loading screen), the
     * predictions fixed on empty cards, what each side cannot pick (the core's {@link DraftPrep#board}).
     */
    public DraftModel.Board board(LiveGameModel.Game g) {
        return prep.board(g);
    }

    /** The model of a request: profiles, the meta of the game's elo, the tables (the core's {@link DraftPrep#model}). */
    DraftModel model(LiveGameModel.Game g, DraftModel.Board board, DraftModel.Weights w) {
        return prep.model(g, board, w);
    }

    private org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.ThreatProfileService> threats;

    /** Rodada 28, part 7: the threat profiles (local only; absent, the counter-pick reads no profile). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setThreats(org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.ThreatProfileService> threats) {
        this.threats = threats;
    }

    /** Rodada 28, part 7: every profiled champion's lane labels (empty without profiles or with a zero weight). */
    Map<String, List<String>> profileLabels() {
        return profileLabels(false);
    }

    /** {@code wait}: computes the tags now when the warm-up has not ended (the box's export waits for them). */
    Map<String, List<String>> profileLabels(boolean wait) {
        com.ornnplanner.arena.style.ThreatProfileService ts = threats == null ? null : threats.getIfAvailable();
        if (ts == null) {
            return Map.of();
        }
        Map<String, com.ornnplanner.arena.style.ThreatProfileService.Tag> ready = ts.tagsIfReady();
        if (ready == null && wait) {
            ready = ts.tags(List.of());
        }
        if (ready == null) {
            return Map.of();
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        ready.forEach((name, tag) -> {
            List<String> keys = new ArrayList<>();
            if (tag.lanes != null) {
                tag.lanes.labels.forEach(l -> keys.add(l.key));
            }
            out.put(name, keys);
        });
        return out;
    }

    /** Rodada 20.b, Parte 3: the mechanics that punish (contra_mecanicas_7_3f.yml), as the model reads them. */
    DraftModel.Punish punish() {
        // computed once in the background: until then the counter-pick risk reads only the measured matchup
        Map<String, CounterMechanics.Traits> t = mechanics.traitsIfReady();
        if (t == null) {
            return null;
        }
        return new DraftModel.Punish() {
            @Override
            public double of(String b, String a) {
                return mechanics.punish(t, b, a);
            }

            @Override
            public String why(String b, String a) {
                List<CounterMechanics.Why> w = mechanics.why(t, b, a);
                return w.isEmpty() ? null : w.get(0).vulnerability;
            }
        };
    }

    /** Rodada 20.b, Parte 3: the mechanics' table for the screen (vulnerabilities, punishments, each champion's traits). */
    public Map<String, Object> mechanicsInfo() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("vulnerabilidades", mechanics.vulnerabilities());
        Map<String, Object> ps = new LinkedHashMap<>();
        mechanics.punishments().forEach((k, v) -> ps.put(k, Map.of("nome", v.getOrDefault("nome", k), "nome_en", v.getOrDefault("nome_en", k))));
        out.put("punicoes", ps);
        out.put("campeoes", mechanics.traits());
        return out;
    }

    /**
     * Rodada 20.b: a copy of the game where every picked (or predicted) card has a lane: the fixed one, else the one of
     * the most likely whole assignment of its team. The per-player panels (first encounter, likely builds, tips) read
     * lanes from it, so a pick in an unexpected lane only moves the distribution.
     */
    public LiveGameModel.Game resolved(LiveGameModel.Game g) {
        return prep.resolveInPlace(LiveGameRepository.read(LiveGameRepository.write(g)));
    }

    /** The picks in the order of the game's format (sides only). */
    List<String> pickOrder(LiveGameModel.Game g) {
        return prep.pickOrder(g);
    }

    /**
     * The lists for a game, after the branch {@code path} (hypothetical picks, in order): the core's
     * {@link DraftPrep#suggest} over the app's profiles, meta and measured tables.
     */
    public DraftPrep.Suggestions suggest(LiveGameModel.Game g, List<DraftModel.Pick> path) {
        return prep.suggest(g, path);
    }

    /** Rodada 38: what the box's draft needs to run the same lists in the browser ({@code GET /api/caixa/draft}). */
    public Map<String, Object> boxData() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("semente", catalog.seed());
        out.put("campeoes", champs(profiles));
        Map<String, Object> elos = new LinkedHashMap<>();
        Object list = meta.info().get("elos");
        if (list instanceof List) {
            for (Object e : (List<?>) list) {
                elos.put(String.valueOf(e), meta.of(String.valueOf(e)));
            }
        }
        out.put("meta", elos);
        out.put("meta_info", meta.info());
        out.put("tabelas", tables.tableCopy());
        out.put("calibracao", tables.calibration());
        out.put("calibracao_info", tables.calibrationInfo());
        out.put("linhas_medidas", tables.status().rows);
        out.put("perfis", profileLabels(true));
        mechanics.traits();   // computed now (the app's requests read them once the background warm-up ends)
        DraftModel.Punish p = punish();
        Map<String, Object> punishments = new LinkedHashMap<>();
        if (p != null) {
            List<String> names = new ArrayList<>();
            champs(profiles).forEach(c -> names.add(c.name));
            for (String b : names) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (String a : names) {
                    double v = p.of(b, a);
                    if (v != 0) {
                        row.put(a, List.of(v, p.why(b, a) == null ? "" : p.why(b, a)));
                    }
                }
                if (!row.isEmpty()) {
                    punishments.put(b, row);
                }
            }
        }
        out.put("punicoes", p == null ? null : punishments);
        return out;
    }
}
