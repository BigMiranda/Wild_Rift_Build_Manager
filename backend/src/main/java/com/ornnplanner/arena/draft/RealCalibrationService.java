package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.progressao.ProgressionModel;
import com.ornnplanner.engine.Model;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.learn.Samples;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.RuneCatalog;
import com.ornnplanner.service.PlannerService;
import com.ornnplanner.arena.ArenaSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Rodada 24, part 3: the simulation against the real matches. Every confirmed match (the ten champions known, the
 * items read, no hidden build left without the real one) is fought as a five against five team fight in the Arena,
 * each player with the items, runes and spells read off its end screens, at the match's length and at a level by its
 * share of the match's experience. The players' shares of their team (damage dealt, damage taken, healing and
 * shields) are set against the Dados screen's, and the fight's winner against the match's ({@link RealCalibrationModel}).
 *
 * <p>A team fight is not a whole match: the comparison says where the simulator follows the real game in who does what
 * inside a team, and how far one fight with the end items stands for the match. Only when it follows does a swap of one
 * item at a time ({@link #impact}) say something of that item in that match.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RealCalibrationService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final int SEEDS = 3;
    static final double DURATION = 40;
    static final double CENTER = 5000;
    static final double DISTANCE = 700;
    /** The level's reference: experience per minute of a player with the match's mean experience. */
    static final double XP_PER_MIN = 700;
    static final List<String> FRONT = List.of("Tanque", "Lutador");

    private final JdbcTemplate jdbc;
    private final ArenaService arena;
    private final LeagueService league;
    private final PlannerService planner;
    private final RuneCatalog runes;
    /** Rodada 25: the split, the ruler's bootstrap and the criteria (calibracao_real_<patch>.yml). */
    private final Map<String, Object> settings;
    private final Set<Long> testMatches = new LinkedHashSet<>();
    /** Rodada 31, part 0: the named held-out sets of the seed (teste, teste2a, teste2b...), in the seed's order. */
    private final Map<String, Set<Long>> namedSets = new LinkedHashMap<>();
    /** The named sets still out of the adjustment (seed `divisao.guardados`; default: the Rodada 25 test). */
    private final Set<String> held = new LinkedHashSet<>();
    /** Matches imported after this id are the "novas": out of every set but "todas" (the next round's test). */
    private long newAfter = Long.MAX_VALUE;
    private final ProgressionService progression;
    /** Rodada 25, part 5: the variant of the fights (variantes.usar in the seed; the report may ask another). */
    private volatile String variant;
    /** A player's final items in the progression model's order, by match, player and items. */
    private final Map<String, List<Long>> orders = new ConcurrentHashMap<>();
    private final String careMeasure;
    private final Map<Long, ImportedMatchService.Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "calibracao-real");
        t.setDaemon(true);
        return t;
    });

    @SuppressWarnings("unchecked")
    public RealCalibrationService(JdbcTemplate jdbc, ArenaService arena, LeagueService league, PlannerService planner, RuneCatalog runes,
                                  ProgressionService progression,
                                  @Value("${planner.seed.calibration:classpath:seed/calibracao_real_7_3h.yml}") Resource settings) {
        this.jdbc = jdbc;
        this.arena = arena;
        this.league = league;
        this.planner = planner;
        this.runes = runes;
        this.progression = progression;
        Map<String, Object> s = Map.of();
        if (settings != null && settings.exists()) {
            try (InputStream in = settings.getInputStream()) {
                Object y = new Yaml().load(in);
                s = y instanceof Map ? (Map<String, Object>) y : Map.of();
            } catch (IOException e) {
                throw new IllegalStateException("Não li " + settings + ": " + e.getMessage(), e);
            }
        }
        this.settings = s;
        this.careMeasure = careMeasureOf();
        Object use = ((Map<String, Object>) s.getOrDefault("variantes", Map.of())).get("usar");
        this.variant = use == null ? "A" : String.valueOf(use);
        Map<String, Object> split = (Map<String, Object>) s.getOrDefault("divisao", Map.of());
        for (Map.Entry<String, Object> e : split.entrySet()) {
            if (e.getKey().startsWith("teste") && e.getValue() instanceof List) {
                Set<Long> ids = new LinkedHashSet<>();
                for (Object id : (List<Object>) e.getValue()) {
                    ids.add(((Number) id).longValue());
                }
                namedSets.put(e.getKey(), ids);
            }
        }
        testMatches.addAll(namedSets.getOrDefault("teste", Set.of()));
        Object guarded = split.get("guardados");
        if (guarded instanceof List) {
            ((List<Object>) guarded).forEach(x -> held.add(String.valueOf(x)));
        } else {
            held.add("teste");
        }
        if (split.get("novas_depois_de") instanceof Number) {
            newAfter = ((Number) split.get("novas_depois_de")).longValue();
        }
    }

    /**
     * The calibration's sets: the adjustment (diagnosis), each named test set of the seed (fought once), the "novas"
     * (imported after the round's split) and all the matches.
     */
    public List<String> sets() {
        List<String> out = new ArrayList<>();
        out.add("ajuste");
        out.addAll(namedSets.keySet());
        if (newAfter != Long.MAX_VALUE) {
            out.add("novas");
        }
        out.add("todas");
        return out;
    }

    /**
     * Whether a match is in the set asked (Rodada 31, part 0): "todas" is every match; "novas" those imported after the
     * split; a named set its ids; "ajuste" the rest, without the sets still held out.
     */
    boolean inSet(long id, String set) {
        if ("todas".equals(set)) {
            return true;
        }
        boolean fresh = id > newAfter;
        if ("novas".equals(set)) {
            return fresh;
        }
        if (fresh) {
            return false;
        }
        if (namedSets.containsKey(set)) {
            return namedSets.get(set).contains(id);
        }
        for (String h : held) {
            if (namedSets.getOrDefault(h, Set.of()).contains(id)) {
                return false;
            }
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private double setting(String block, String key, double fallback) {
        Object v = ((Map<String, Object>) settings.getOrDefault(block, Map.of())).get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : fallback;
    }

    /** One player of a real match, ready to fight. */
    public static class Player {
        public String key;
        public int team;
        public String champion;
        public String cls;
        public List<Long> items = new ArrayList<>();
        public List<String> itemNames = new ArrayList<>();
        public BuildData.RunePage page;
        public List<String> spells = new ArrayList<>();
        public double xpFactor = 1;
        /** Rodada 25: the player's gold and experience in the match (null = not read), the ruler's baselines. */
        public Double gold;
        public Double xp;
        /** dano / sofrido / cura, from the Dados screen. */
        public Map<String, Double> real = new LinkedHashMap<>();
        /**
         * Rodada 25, part 1: the parts of "Total de cura e Escudo" from its tooltip (Autocura, Cura em aliados, Escudo
         * em si, Escudos em aliados; empty when the tooltip was not read).
         */
        public Map<String, Double> realCare = new LinkedHashMap<>();
        /** Rodada 25, part 3: its damage dealt by type (fisico, magico, verdadeiro) and to each enemy (a1..i5), from the tooltip. */
        public Map<String, Double> realTypes = new LinkedHashMap<>();
        public Map<String, Double> realTargets = new LinkedHashMap<>();
        /**
         * Rodada 29, part 2: the order of its final items as the user gave it (partida_detalhe_usuario), and each one's
         * minute when given; null = the estimate (the progression's order, the gold clock).
         */
        public List<Long> path;
        public List<Double> pathMinutes;
        /** usuario | estimativa: which path the fights before the end used. */
        public String pathSource = "estimativa";
        /**
         * What the numbers over its icons say it gathered (tools/leitor/acumulos.py, seed estatisticas_partida.yml ›
         * icones with a `status`): Coração de Aço's health...; the fights give it on top of the item.
         */
        public List<Stacked> stacked = new ArrayList<>();
        /**
         * Rodada 31, part 2: what the game's Item and Rune tabs counted ("itens|name" / "runas|name" -> the numbers in
         * the order of seed estatisticas_partida.yml; tools/leitor/estatisticas.py).
         */
        public Map<String, List<Double>> counted = new LinkedHashMap<>();
    }

    /** A stat an item gathered in the match, read over its icon (the whole amount at the match's end). */
    public static class Stacked {
        public long itemId;
        public String item;
        public String stat;
        public double amount;
        /** The item's modeled effect these stacks are ("item|effect" in the build's item setup), switched off in the fight. */
        public String effectKey;
    }

    /** The ids of the synthetic items that hold the stacks read (one per real item, below the Atlas' range). */
    static final long STACKED_ID = -6_000_000L;

    /** A real match ready to fight, or why it is left out. */
    public static class Ready {
        public long id;
        public String date;
        public boolean won;
        /** The user's player (a1..i5). */
        public String me;
        public double minute;
        public List<Player> players = new ArrayList<>();
        public String skip;
        public List<String> unknown = new ArrayList<>();
        /** The account the match was collected from (null = the main one; Rodada 29). */
        public String account;
        /** A colleague's match: `me` is the colleague, not the user. */
        public boolean friend;
        /**
         * The champions already made for this match's fights: a player holding some items at a minute is the same champion
         * whatever the seed, and the same when another player leaves an item out.
         */
        final Map<List<Object>, com.ornnplanner.arena.ArenaPrep.Made> made = new java.util.concurrent.ConcurrentHashMap<>();
    }

    /** The mean of a match's fights: each player's measures and the user's side's advantage. */
    static class Fought {
        Map<String, Map<String, Double>> measures = new LinkedHashMap<>();
        /** Rodada 25, part 3: player key -> enemy champion -> damage dealt (mean over the seeds). */
        Map<String, Map<String, Double>> dealtTo = new LinkedHashMap<>();
        double advantage;
        int fights;
        /** Rodada 31, part 2: player key -> source -> cura / escudo_concedido / escudo_absorvido / dano (mean over the seeds). */
        Map<String, Map<String, Map<String, Double>>> bySource = new LinkedHashMap<>();
        /** Player key -> seconds it fought (summed over the variant's fights, mean over the seeds). */
        Map<String, Double> seconds = new LinkedHashMap<>();
    }

    // ------------------------------------------------------------------ the matches

    /** Rodada 25, part 1: the Arena's parts of healing and shields, credited to who gave them. */
    static final List<String> CARE_PARTS = List.of("cura_propria", "cura_aliados", "escudo_proprio", "escudo_aliados",
            "escudo_dado_proprio", "escudo_dado_aliados", "cura_desperdicada");
    /** The parts that make the game's "Total de cura e Escudo" (its tooltip: self heal, ally heal, own and ally shields). */
    static final List<String> GIVEN = List.of("cura_propria", "cura_aliados", "escudo_proprio", "escudo_aliados");

    /**
     * What the simulated "cura" is: "dada" (the game's: what the player gave, to itself and to allies; the default since
     * Rodada 25) or "recebida" (Rodada 24's: what reached the player, from anyone).
     */
    @SuppressWarnings("unchecked")
    private String careMeasureOf() {
        Object v = ((Map<String, Object>) settings.getOrDefault("medidas", Map.of())).get("cura");
        return "recebida".equals(v) ? "recebida" : "dada";
    }

    /** Every confirmed match, ready or with the reason it is left out. */
    public List<Ready> matches() {
        Map<String, Long> ids = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        List<Ready> out = new ArrayList<>();
        for (Map<String, Object> m : jdbc.queryForList("SELECT id, data_hora, resultado, meu_lado, meu_indice, graficos, conta, colega FROM partida_importada "
                + "WHERE estado = 'confirmada' ORDER BY data_hora, id")) {
            out.add(ready(m, ids));
        }
        return out;
    }

    public Ready match(long id) {
        Map<String, Long> ids = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        return ready(jdbc.queryForMap("SELECT id, data_hora, resultado, meu_lado, meu_indice, graficos, conta, colega FROM partida_importada WHERE id = ?", id), ids);
    }

    @SuppressWarnings("unchecked")
    Ready ready(Map<String, Object> m, Map<String, Long> itemIds) {
        Ready r = new Ready();
        r.id = ((Number) m.get("id")).longValue();
        r.date = m.get("data_hora") == null ? null : String.valueOf(m.get("data_hora"));
        r.account = m.get("conta") == null ? null : String.valueOf(m.get("conta"));
        r.friend = m.get("colega") != null;
        String mySide = m.get("meu_lado") == null ? "a" : String.valueOf(m.get("meu_lado"));
        r.won = "vitoria".equals(m.get("resultado"));
        r.me = m.get("meu_indice") == null ? null : mySide + m.get("meu_indice");
        if (!"a".equals(mySide)) {
            r.won = !r.won;   // team 0 is always the left side ("a")
        }
        Map<String, Object> charts = read(m.get("graficos"));
        List<Object> points = (List<Object>) ((Map<String, Object>) charts.getOrDefault("ouro", Map.of())).getOrDefault("pontos", List.of());
        r.minute = Math.max(5, Math.min(35, points.size() > 1 ? points.size() - 1 : 18));
        Map<String, Object> notes = read(jdbc.queryForList("SELECT dados FROM partida_anotacao WHERE partida_id = ?", String.class, r.id)
                .stream().findFirst().orElse(null));
        Map<String, Object> builds = (Map<String, Object>) notes.getOrDefault("builds", Map.of());
        Map<String, Object> fixes = (Map<String, Object>) notes.getOrDefault("correcoes", Map.of());
        RuneCatalog.CatalogDto cat = runes.catalog();
        double expSum = 0;
        int expN = 0;
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT lado, n, campeao, medidas FROM partida_importada_jogador WHERE partida_id = ? ORDER BY lado, n", r.id);
        List<Double> exps = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Player p = new Player();
            p.key = row.get("lado") + String.valueOf(row.get("n"));
            p.team = "a".equals(row.get("lado")) ? 0 : 1;
            p.champion = row.get("campeao") == null ? null : String.valueOf(row.get("campeao")).trim();
            if (p.champion == null || p.champion.isEmpty()) {
                r.skip = "falta o campeão de " + p.key;
                return r;
            }
            String known = known(p.champion);
            if (known == null) {
                r.skip = p.champion + " (" + p.key + ") não tem ficha na Arena";
                return r;
            }
            p.champion = known;
            p.cls = league.mainClass(p.champion);
            Map<String, Object> measures = read(row.get("medidas"));
            Map<String, Object> general = (Map<String, Object>) measures.getOrDefault("geral", Map.of());
            for (Map.Entry<String, String> e : RealCalibrationModel.MEASURES.entrySet()) {
                Object v = ((Map<String, Object>) general.getOrDefault(e.getValue(), Map.of())).get("valor");
                if (v instanceof Number) {
                    p.real.put(e.getKey(), ((Number) v).doubleValue());
                }
            }
            Object st = measures.get("estatisticas");
            if (st instanceof Map) {
                for (String tab : List.of("itens", "runas")) {
                    Object list = ((Map<String, Object>) st).get(tab);
                    for (Object o : list instanceof List ? (List<Object>) list : List.of()) {
                        if (!(o instanceof Map) || ((Map<String, Object>) o).get("nome") == null) {
                            continue;
                        }
                        List<Double> nums = new ArrayList<>();
                        Object ns = ((Map<String, Object>) o).get("numeros");
                        for (Object n : ns instanceof List ? (List<Object>) ns : List.of()) {
                            nums.add(n instanceof Number ? ((Number) n).doubleValue() : null);
                        }
                        p.counted.put(tab + "|" + ((Map<String, Object>) o).get("nome"), nums);
                    }
                }
            }
            Object exp = ((Map<String, Object>) ((Map<String, Object>) measures.getOrDefault("exp", Map.of())).getOrDefault("EXP total", Map.of())).get("valor");
            exps.add(exp instanceof Number ? ((Number) exp).doubleValue() : null);
            p.xp = exp instanceof Number ? ((Number) exp).doubleValue() : null;
            Map<String, Object> tips = (Map<String, Object>) ((Map<String, Object>) measures.getOrDefault("dicas", Map.of())).getOrDefault("geral", Map.of());
            Object care = ((Map<String, Object>) tips.getOrDefault("Total de cura e Escudo", Map.of())).get("valores");
            if (care instanceof Map) {
                for (Map.Entry<String, Object> e : ((Map<String, Object>) care).entrySet()) {
                    if (e.getValue() instanceof Number) {
                        p.realCare.put(e.getKey(), ((Number) e.getValue()).doubleValue());
                    }
                }
            }
            Object dealt = ((Map<String, Object>) tips.getOrDefault("Dano causado", Map.of())).get("linhas");
            if (dealt instanceof List) {
                for (Object o : (List<Object>) dealt) {
                    Map<String, Object> line = (Map<String, Object>) o;
                    if (line.get("jogador") != null && line.get("valor") instanceof Number) {
                        p.realTargets.put(String.valueOf(line.get("jogador")), ((Number) line.get("valor")).doubleValue());
                    }
                    if (line.get("dano") instanceof Map) {
                        ((Map<String, Object>) line.get("dano")).forEach((k, v) -> {
                            if (v instanceof Number) {
                                p.realTypes.merge(k, ((Number) v).doubleValue(), Double::sum);
                            }
                        });
                    }
                }
            }
            Object gold = ((Map<String, Object>) general.getOrDefault("Total de ouro", Map.of())).get("valor");
            Object again = ((Map<String, Object>) ((Map<String, Object>) measures.getOrDefault("ouro", Map.of())).getOrDefault("Total de ouro", Map.of())).get("valor");
            p.gold = RealCalibrationModel.wholeReading(gold, again);
            if (exp instanceof Number) {
                expSum += ((Number) exp).doubleValue();
                expN++;
            }
            Map<String, Object> gear = corrected((Map<String, Object>) measures.getOrDefault("equipamento", Map.of()),
                    (Map<String, Object>) fixes.get(p.key));
            List<String> names = new ArrayList<>();
            Map<String, Object> told = (Map<String, Object>) builds.get(p.key);
            if (told != null && told.get("caso") != null) {
                List<Object> real = (List<Object>) told.getOrDefault("itens", List.of());
                for (Object o : real) {
                    if (o != null && !String.valueOf(o).isBlank()) {
                        names.add(String.valueOf(o).trim());
                    }
                }
                if (names.isEmpty()) {
                    r.skip = p.key + " (" + p.champion + ") tem a build escondida ou trocada, sem a build de verdade";
                    return r;
                }
            } else {
                for (Object o : (List<Object>) gear.getOrDefault("itens", List.of())) {
                    if (o instanceof Map && ((Map<String, Object>) o).get("nome") != null) {
                        names.add(String.valueOf(((Map<String, Object>) o).get("nome")));
                    }
                }
            }
            for (String n : names) {
                Long id = itemIds.get(n);
                if (id == null) {
                    r.unknown.add(n);
                } else {
                    p.items.add(id);
                    p.itemNames.add(n);
                }
            }
            if (told == null || told.get("caso") == null) {
                p.stacked = stacked(gear, itemIds);
            }
            userPath(r.id, p, itemIds);
            List<String> runeNames = new ArrayList<>();
            for (Object o : (List<Object>) gear.getOrDefault("runas", List.of())) {
                runeNames.add(o instanceof Map ? (String) ((Map<String, Object>) o).get("nome") : null);
            }
            p.page = RealCalibrationModel.runePage(runeNames, cat.keystones, cat.runes);
            for (Object o : (List<Object>) gear.getOrDefault("feiticos", List.of())) {
                if (o instanceof Map && ((Map<String, Object>) o).get("nome") != null) {
                    p.spells.add(String.valueOf(((Map<String, Object>) o).get("nome")));
                }
            }
            r.players.add(p);
        }
        if (r.players.size() != 10) {
            r.skip = "a partida não tem os 10 jogadores";
            return r;
        }
        if (r.players.stream().allMatch(p -> p.items.isEmpty())) {
            r.skip = "sem os itens lidos (releia as importadas)";
            return r;
        }
        double mean = expN == 0 ? 0 : expSum / expN;
        for (int i = 0; i < r.players.size(); i++) {
            Double e = exps.get(i);
            r.players.get(i).xpFactor = e == null || mean <= 0 ? 1 : Math.max(0.6, Math.min(1.5, e / mean));
        }
        return r;
    }

    /**
     * The stats the items of a loadout gathered, by the numbers read over their icons (`acumulos` of each item) and the
     * seed's catalog of what each number is; an unread number (null) or an item the catalog gives no stat counts nothing.
     */
    @SuppressWarnings("unchecked")
    static List<Stacked> stacked(Map<String, Object> gear, Map<String, Long> itemIds) {
        List<Stacked> out = new ArrayList<>();
        CountedStats cat = CountedStats.load();
        for (Object o : (List<Object>) gear.getOrDefault("itens", List.of())) {
            if (!(o instanceof Map)) {
                continue;
            }
            Map<String, Object> it = (Map<String, Object>) o;
            String name = it.get("nome") == null ? null : String.valueOf(it.get("nome"));
            CountedStats.Label label = name == null ? null : cat.icon(name);
            Long id = name == null ? null : itemIds.get(name);
            if (label == null || label.status == null || id == null || !(it.get("acumulos") instanceof Number)) {
                continue;
            }
            Stacked st = new Stacked();
            st.itemId = id;
            st.item = name;
            st.stat = CountedStats.statCode(label.status);
            st.amount = ((Number) it.get("acumulos")).doubleValue();
            st.effectKey = label.efeito == null ? null : name + "|" + label.efeito;
            out.add(st);
        }
        return out;
    }

    /**
     * The synthetic items of the stacks a player holds in a fight at this share of the match (the amount grows from 0 at
     * the start to the read one at the end, EST), and the build's item setup with those stacks' modeled effects off.
     */
    static List<Model.ItemDef> stackedItems(Player p, List<Long> held, double share, BuildData.Build b) {
        List<Model.ItemDef> out = new ArrayList<>();
        for (Stacked st : p.stacked) {
            if (!held.contains(st.itemId)) {
                continue;
            }
            Model.ItemDef d = new Model.ItemDef();
            d.id = STACKED_ID - st.itemId;
            d.name = "Acúmulos lidos: " + st.item;
            d.group = d.name;
            d.section = "aprimorado";
            d.stats.add(Model.StatLine.flat(st.stat, st.amount * Math.max(0, Math.min(1, share))));
            out.add(d);
            if (st.effectKey != null && b.itemSetup != null && b.itemSetup.rates != null) {
                b.itemSetup.rates.remove(st.effectKey);
            }
        }
        return out;
    }

    /**
     * Rodada 29, part 2: the user's path of this player, when it ends in the items the fight holds (a path the reading
     * left behind, or a hidden build told apart, is not used): its order and minutes replace the estimate.
     */
    @SuppressWarnings("unchecked")
    void userPath(long matchId, Player p, Map<String, Long> itemIds) {
        List<String> rows;
        try {
            rows = jdbc.queryForList("SELECT caminho FROM partida_detalhe_usuario WHERE partida_id = ? AND jogador = ?", String.class, matchId, p.key);
        } catch (RuntimeException e) {
            return;   // no table yet
        }
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Object> path = read(rows.get(0));
        List<Long> order = new ArrayList<>();
        List<Double> minutes = new ArrayList<>();
        for (Object o : (List<Object>) path.getOrDefault("itens", List.of())) {
            Map<String, Object> step = o instanceof Map ? (Map<String, Object>) o : Map.of();
            Long id = itemIds.get(String.valueOf(step.get("nome")));
            if (id == null) {
                continue;
            }
            order.add(id);
            minutes.add(step.get("minuto") instanceof Number ? ((Number) step.get("minuto")).doubleValue() : null);
        }
        List<Long> a = new ArrayList<>(order);
        List<Long> b = new ArrayList<>(p.items);
        a.sort(null);
        b.sort(null);
        if (!a.equals(b) || order.isEmpty()) {
            return;
        }
        p.path = order;
        p.pathMinutes = minutes.stream().allMatch(java.util.Objects::nonNull) ? minutes : null;
        p.pathSource = "usuario";
    }

    /**
     * The loadout read, with what the user corrected on the scoreboard (`correcoes` of the form: a kind's whole list
     * replaces the read one; a blank name is an empty or unknown slot).
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> corrected(Map<String, Object> read, Map<String, Object> fix) {
        if (fix == null || fix.isEmpty()) {
            return read;
        }
        Map<String, Object> out = new LinkedHashMap<>(read);
        for (String kind : List.of("itens", "runas", "feiticos")) {
            if (!(fix.get(kind) instanceof List)) {
                continue;
            }
            List<Object> list = new ArrayList<>();
            for (Object name : (List<Object>) fix.get(kind)) {
                boolean blank = name == null || String.valueOf(name).isBlank();
                if (!blank) {
                    list.add(Map.of("nome", String.valueOf(name).trim()));
                } else if (!"itens".equals(kind)) {
                    list.add(null);   // a rune or spell slot keeps its place
                }
            }
            out.put(kind, list);
        }
        return out;
    }

    /** The champion's name as the Arena knows it (null = no sheet: the fight would leave it out). */
    private String known(String champion) {
        for (String c : league.withSheet()) {
            if (c.equalsIgnoreCase(champion)) {
                return c;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ the fight

    /** The team fight of a real match at its end; `without` leaves one item of one player out (key, item id). */
    ArenaSetup.Scenario scenario(Ready r, int seed, String withoutKey, Long withoutItem) {
        return scenario(r, seed, END, r.players, withoutKey, withoutItem, 0);
    }

    /**
     * One fight of a variant's stage among some of the match's players (all of them, or a lane's); `part` tells the
     * stage's fights apart. At the end the players hold their read items; earlier, {@link #itemsAt} (EST).
     */
    ArenaSetup.Scenario scenario(Ready r, int seed, Stage stage, List<Player> who, String withoutKey, Long withoutItem, int part) {
        boolean end = stage.isEnd();
        double minute = stage.lanes ? Math.min(r.minute, Double.isNaN(stage.minute) ? lanesMinute() : stage.minute)
                : Math.max(1, r.minute * stage.at);
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        if (precautionOff()) {
            sc.precaution = false;
        }
        sc.name = "Partida real " + r.id + " (" + seed + ")" + (end ? "" : " · minuto " + Math.round(minute) + (stage.lanes ? " · rotas" : ""));
        sc.duration = DURATION;
        Random rnd = new Random(r.id * 7919 + seed + (end ? 0 : 1000003L * (part + 1)));
        int[] front = new int[2];
        int[] back = new int[2];
        for (Player p : who) {
            BuildData.Build b = JSON.convertValue(league.base(p.champion), BuildData.Build.class);
            b.id = null;
            b.runePage = p.page;
            if (!p.spells.isEmpty()) {
                b.spells = new ArrayList<>(p.spells);
            }
            b.xpPerMin = XP_PER_MIN * p.xpFactor;
            b.matchEnd = null;
            ArenaSetup.Slot s = new ArenaSetup.Slot();
            s.team = p.team;
            s.build = b;
            s.minute = minute;
            s.brain = "auto";
            List<Long> items = end ? new ArrayList<>(p.items) : itemsAt(r, p, minute / r.minute);
            if (p.key.equals(withoutKey) && withoutItem != null) {
                items.remove(withoutItem);
            }
            s.holdItems = items;
            List<Model.ItemDef> stacks = stackedItems(p, items, end ? 1 : minute / r.minute, b);
            if (!stacks.isEmpty()) {
                s.extraItems = stacks;
            }
            boolean isFront = p.cls != null && FRONT.contains(p.cls);
            int k = isFront ? front[p.team]++ : back[p.team]++;
            double depth = DISTANCE / 2 + (isFront ? 0 : 160) + 50 * (k / 3);
            s.x = CENTER + (p.team == 0 ? -depth : depth) + rnd.nextInt(61) - 30;
            s.y = (k % 3 - 1) * 170.0 + (isFront ? 0 : 85) + rnd.nextInt(81) - 40;
            sc.fighters.add(s);
        }
        return sc;
    }

    /** The mean over the seeds (run in parallel; each fight is deterministic). */
    Fought fight(Ready r, int seeds, String withoutKey, Long withoutItem, ExecutorService pool) throws Exception {
        return fight(r, seeds, 0, withoutKey, withoutItem, pool);
    }

    /** The mean over the seeds from..from+seeds-1 (the ruler's noise fights a second set). */
    Fought fight(Ready r, int seeds, int from, String withoutKey, Long withoutItem, ExecutorService pool) throws Exception {
        List<Stage> stages = stages();
        boolean early = stages.stream().anyMatch(st -> !st.isEnd());
        if (early) {
            for (Player p : r.players) {
                progressionOrder(r, p);   // filled here, not in the pool's threads
            }
        }
        List<List<Player>> laneGroups = stages.stream().anyMatch(st -> st.lanes) ? laneGroups(r) : List.of();
        List<Future<List<Samples.Fight>>> fs = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        for (int s = from; s < from + seeds; s++) {
            final int seed = s;
            for (int i = 0; i < stages.size(); i++) {
                Stage st = stages.get(i);
                List<List<Player>> groups = st.lanes ? laneGroups : List.of(r.players);
                for (int g = 0; g < groups.size(); g++) {
                    List<Player> who = groups.get(g);
                    int part = i * 10 + g;
                    fs.add(pool.submit(() -> {
                        List<Samples.Fight> rows = Collections.synchronizedList(new ArrayList<>());
                        ArenaSetup.Scenario sc = scenario(r, seed, st, who, withoutKey, withoutItem, part);
                        arena.runMeasured(sc, (k, make) -> {
                            ArenaSetup.Slot slot = sc.fighters.get(k);
                            return r.made.computeIfAbsent(List.of(who.get(k).key, slot.minute, slot.holdItems), x -> make.get());
                        }, rows::add);
                        return rows;
                    }));
                    weights.add(st.weight);
                }
            }
        }
        Fought out = new Fought();
        Map<String, Double> present = new LinkedHashMap<>();
        for (int fi = 0; fi < fs.size(); fi++) {
            List<Samples.Fight> rows = fs.get(fi).get();
            double wt = weights.get(fi);
            Map<String, Integer> seen = new LinkedHashMap<>();
            boolean adv = false;
            for (Samples.Fight row : rows) {
                Player p = find(r, row.team, row.champion, seen);
                if (p == null) {
                    continue;
                }
                present.merge(p.key, wt / seeds, Double::sum);
                Map<String, Double> m = out.measures.computeIfAbsent(p.key, k -> new LinkedHashMap<>());
                m.merge("dano", row.measures.getOrDefault("dano_causado", 0.0) * wt / seeds, Double::sum);
                m.merge("sofrido", row.measures.getOrDefault("dano_recebido", 0.0) * wt / seeds, Double::sum);
                double received = row.measures.getOrDefault("curas", 0.0) + row.measures.getOrDefault("escudos", 0.0);
                double given = 0;
                for (String k : CARE_PARTS) {
                    double v = row.measures.getOrDefault(k, 0.0);
                    m.merge(k, v * wt / seeds, Double::sum);
                    if (GIVEN.contains(k)) {
                        given += v;
                    }
                }
                m.merge("cura_recebida", received * wt / seeds, Double::sum);
                m.merge("cura", ("recebida".equals(careMeasure) ? received : given) * wt / seeds, Double::sum);
                m.merge("vivo", (row.survived ? 1.0 : 0.0) * wt / seeds, Double::sum);
                for (String k : TYPES) {
                    m.merge("dano_" + k, row.measures.getOrDefault("dano_" + k, 0.0) * wt / seeds, Double::sum);
                }
                Map<String, Double> to = out.dealtTo.computeIfAbsent(p.key, k -> new LinkedHashMap<>());
                row.dealtTo.forEach((k, v) -> to.merge(k, v * wt / seeds, Double::sum));
                Map<String, Map<String, Double>> src = out.bySource.computeIfAbsent(p.key, k -> new LinkedHashMap<>());
                row.careBySource.forEach((k, v) -> v.forEach((what, x) -> src.computeIfAbsent(k, q -> new LinkedHashMap<>()).merge(what, x * wt / seeds, Double::sum)));
                row.damageBySource.forEach((k, x) -> src.computeIfAbsent(k, q -> new LinkedHashMap<>()).merge("dano", x * wt / seeds, Double::sum));
                out.seconds.merge(p.key, row.measures.getOrDefault("duracao", 0.0) * wt / seeds, Double::sum);
                if (row.team == 0 && !adv) {
                    out.advantage += row.advantage * wt / seeds;
                    adv = true;
                }
            }
            out.fights++;
        }
        // alive: the share of its fights' weight it came out of alive (one fight: as before)
        present.forEach((key, w) -> out.measures.get(key).computeIfPresent("vivo", (k, v) -> w <= 0 || Math.abs(w - 1) < 1e-9 ? v : v / w));
        return out;
    }

    // ------------------------------------------------------------------ the variants (Rodada 25, part 5)

    /** The variants of the fights the calibration may use: see calibracao_real_<patch>.yml, variantes. */
    public static final List<String> VARIANTS = List.of("A", "B", "C", "B_fora", "B_fora_sem");

    /** One stage of a variant: when (a fraction of the match; or the lanes, at minuto_rotas) and its weight in the sum. */
    static final class Stage {
        final double at;
        final boolean lanes;
        final double weight;
        /** Rodada 31, part 4: the lanes' minute (NaN = minuto_rotas). */
        final double minute;

        Stage(double at, boolean lanes, double weight) {
            this(at, lanes, weight, Double.NaN);
        }

        Stage(double at, boolean lanes, double weight, double minute) {
            this.at = at;
            this.lanes = lanes;
            this.weight = weight;
            this.minute = minute;
        }

        /** The team fight at the end of the match: the read items, as before part 5. */
        boolean isEnd() {
            return !lanes && at >= 1 - 1e-9;
        }
    }

    static final Stage END = new Stage(1, false, 1);

    public String variant() {
        return variant;
    }

    /** Uses another variant (the report compares them on the adjustment set). */
    public void useVariant(String v) {
        if (!VARIANTS.contains(v)) {
            throw new IllegalArgumentException("Variante desconhecida: " + v + " (" + VARIANTS + ").");
        }
        variant = v;
    }

    @SuppressWarnings("unchecked")
    List<Stage> stages() {
        Object list = ((Map<String, Object>) settings.getOrDefault("variantes", Map.of())).get(variant);
        if (!(list instanceof List)) {
            return List.of(END);
        }
        List<Stage> out = new ArrayList<>();
        for (Object o : (List<Object>) list) {
            Map<String, Object> m = (Map<String, Object>) o;
            Object at = m.get("momento");
            double w = m.get("peso") instanceof Number ? ((Number) m.get("peso")).doubleValue() : 1;
            double minute = m.get("minuto") instanceof Number ? ((Number) m.get("minuto")).doubleValue() : Double.NaN;
            out.add("rotas".equals(at) ? new Stage(0, true, w, minute) : new Stage(((Number) at).doubleValue(), false, w));
        }
        return out.isEmpty() ? List.of(END) : out;
    }

    private double lanesMinute() {
        return setting("variantes", "minuto_rotas", 5);
    }

    /** Rodada 31, part 4: the variant fights with the precautionary uses of ally shields off (seed `sem_precaucao`). */
    @SuppressWarnings("unchecked")
    boolean precautionOff() {
        Object off = ((Map<String, Object>) settings.getOrDefault("variantes", Map.of())).get("sem_precaucao");
        return off instanceof List && ((List<Object>) off).contains(variant);
    }

    /**
     * EST: the player's items at a fraction of the match. Its final items in the progression model's order
     * ({@link #progressionOrder}), whole items while their cost fits the gold it had by then: its total gold (else the
     * items' cost) spread evenly over the minutes, the progression's linear gold clock.
     */
    List<Long> itemsAt(Ready r, Player p, double fraction) {
        if (p.path != null && p.pathMinutes != null) {
            // Rodada 29: the user's path with its minutes: the items closed by then
            double minute = r.minute * Math.max(0, Math.min(1, fraction));
            List<Long> out = new ArrayList<>();
            for (int i = 0; i < p.path.size(); i++) {
                if (p.pathMinutes.get(i) <= minute + 1e-9) {
                    out.add(p.path.get(i));
                }
            }
            return out;
        }
        List<Long> order = progressionOrder(r, p);
        double total = 0;
        for (Long id : order) {
            total += cost(id);
        }
        double gold = (p.gold != null && p.gold > 0 ? p.gold : total) * Math.max(0, Math.min(1, fraction));
        List<Long> out = new ArrayList<>();
        double spent = 0;
        for (Long id : order) {
            double c = cost(id);
            if (spent + c > gold + 1e-9) {
                break;
            }
            spent += c;
            out.add(id);
        }
        return out;
    }

    /**
     * The player's final items in the order the progression model (Rodada 19) finds likeliest: from nothing, each step
     * the likeliest next item among those left, given what it holds and the enemies; ties keep the read order.
     */
    List<Long> progressionOrder(Ready r, Player p) {
        return p.path != null ? p.path : estimatedOrder(r, p);
    }

    /**
     * The match's own purchase order: the items in the order of their slots on the end screen (the game fills them in
     * the order they were bought), except the boots, which always sit in the last slot whenever they were bought: they
     * go where the progression model's order puts them among the others.
     */
    List<Long> matchOrder(Ready r, Player p) {
        List<Long> estimated = estimatedOrder(r, p);
        return slotOrder(p.items, estimated, id -> {
            ProgressionModel.Item it = progression.model().item(id);
            return it != null && it.boots;
        });
    }

    /** {@link #matchOrder}'s rule, pure: the read order with each boots item moved to its place in the estimate. */
    static List<Long> slotOrder(List<Long> read, List<Long> estimated, java.util.function.Predicate<Long> boots) {
        List<Long> out = new ArrayList<>();
        for (Long id : read) {
            if (!boots.test(id)) {
                out.add(id);
            }
        }
        for (Long id : read) {
            if (boots.test(id)) {
                // how many of the other items the estimate buys before these boots
                int before = 0;
                for (Long e : estimated) {
                    if (e.equals(id)) {
                        break;
                    }
                    if (!boots.test(e)) {
                        before++;
                    }
                }
                out.add(Math.min(before, out.size()), id);
            }
        }
        return out;
    }

    /** The progression model's order alone, whatever the user gave (the suggestion of the path editor). */
    List<Long> estimatedOrder(Ready r, Player p) {
        return orders.computeIfAbsent(r.id + "|" + p.key + "|" + p.items, k -> {
            List<String> enemies = new ArrayList<>();
            for (Player e : r.players) {
                if (e.team != p.team) {
                    enemies.add(e.champion);
                }
            }
            ProgressionModel model = progression.model();
            List<Long> left = new ArrayList<>(p.items);
            List<Long> held = new ArrayList<>();
            while (!left.isEmpty()) {
                Map<Long, Double> next = model.next(progression.context(p.champion, held, List.of(), enemies, null));
                Long best = left.get(0);
                double bp = -1;
                for (Long id : left) {
                    double v = next.getOrDefault(id, 0.0);
                    if (v > bp + 1e-12) {
                        bp = v;
                        best = id;
                    }
                }
                held.add(best);
                left.remove(best);
            }
            return held;
        });
    }

    private double cost(Long id) {
        ProgressionModel.Item it = progression.model().item(id);
        return it == null ? 0 : it.cost;
    }

    /** The lanes, in LaneAssignment's index order: the meta's names. */
    static final List<String> LANES = List.of("Barão", "Selva", "Meio", "Dragão", "Suporte");

    /**
     * The early lane fights of a match: the Baron lane 1 x 1, the middle 1 x 1 and the Dragon lane 2 x 2 (Dragão and
     * Suporte). The reader does not read lanes: each team's are its likeliest assignment by the meta's presence of each
     * champion in each lane (the seed's lanes when the meta has none).
     */
    List<List<Player>> laneGroups(Ready r) {
        Map<String, List<Player>> byLane = new LinkedHashMap<>();
        for (int team = 0; team < 2; team++) {
            List<Player> side = new ArrayList<>();
            List<double[]> ws = new ArrayList<>();
            for (Player p : r.players) {
                if (p.team == team) {
                    side.add(p);
                    ws.add(league.laneWeights(p.champion, LANES));
                }
            }
            LaneAssignment.Result a = LaneAssignment.of(LANES.size(), ws);
            for (int i = 0; i < side.size(); i++) {
                String lane = LANES.get(a.best[i]);
                byLane.computeIfAbsent("Suporte".equals(lane) ? "Dragão" : lane, k -> new ArrayList<>()).add(side.get(i));
            }
        }
        List<List<Player>> out = new ArrayList<>();
        for (String lane : List.of("Barão", "Meio", "Dragão")) {
            List<Player> g = byLane.getOrDefault(lane, List.of());
            if (g.stream().anyMatch(p -> p.team == 0) && g.stream().anyMatch(p -> p.team == 1)) {
                out.add(g);
            }
        }
        return out;
    }

    /** Rodada 29, part 4: a rune page from rune names, as the reading's (the "e se" variants). */
    BuildData.RunePage pageOf(List<String> runeNames) {
        RuneCatalog.CatalogDto cat = runes.catalog();
        return RealCalibrationModel.runePage(runeNames, cat.keystones, cat.runes);
    }

    /** Rodada 29, part 4: one fight row's healing and shields, by the calibration's measure (given or received). */
    double care(Samples.Fight row) {
        if ("recebida".equals(careMeasure)) {
            return row.measures.getOrDefault("curas", 0.0) + row.measures.getOrDefault("escudos", 0.0);
        }
        double given = 0;
        for (String k : GIVEN) {
            given += row.measures.getOrDefault(k, 0.0);
        }
        return given;
    }

    static Player find(Ready r, int team, String champion, Map<String, Integer> seen) {
        int skip = seen.merge(team + "|" + champion, 1, Integer::sum) - 1;
        for (Player p : r.players) {
            if (p.team == team && p.champion.equalsIgnoreCase(champion) && skip-- == 0) {
                return p;
            }
        }
        return null;
    }

    private static ExecutorService pool() {
        int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
        return Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "calibracao-luta");
            t.setDaemon(true);
            return t;
        });
    }

    // ------------------------------------------------------------------ the calibration

    public ImportedMatchService.Job start(int seeds) {
        return start(seeds, "ajuste", false);
    }

    /** A calibration job on a set (ajuste / teste / todas), with the noise's second set of seeds when asked. */
    public ImportedMatchService.Job start(int seeds, String set, boolean noise) {
        String chosen = sets().contains(set) ? set : "ajuste";
        ImportedMatchService.Job j = new ImportedMatchService.Job();
        j.id = ids.incrementAndGet();
        jobs.put(j.id, j);
        runner.submit(() -> {
            try {
                calibrate(Math.max(1, Math.min(8, seeds)), chosen, noise, j);
                j.state = "pronto";
            } catch (Exception e) {
                j.state = "erro";
                j.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
        });
        return j;
    }

    public ImportedMatchService.Job job(long id) {
        return jobs.get(id);
    }

    /** Fights every ready match and keeps the comparison (table calibracao_real). */
    public Map<String, Object> calibrate(int seeds, ImportedMatchService.Job j) throws Exception {
        return calibrate(seeds, "todas", false, j);
    }

    /**
     * Fights the ready matches of a set (Rodada 25: "ajuste" for the diagnosis, "teste" once at the end, "todas") and
     * keeps the comparison with its ruler (the baselines, the intervals and, with `noise`, the simulator against a
     * second set of seeds).
     */
    public Map<String, Object> calibrate(int seeds, String set, boolean noise, ImportedMatchService.Job j) throws Exception {
        List<Ready> all = new ArrayList<>();
        for (Ready r : matches()) {
            if (inSet(r.id, set)) {
                all.add(r);
            }
        }
        List<Ready> ready = new ArrayList<>();
        List<Map<String, Object>> left = new ArrayList<>();
        List<CalibrationRuler.Team> teams = new ArrayList<>();
        for (Ready r : all) {
            if (r.skip == null) {
                ready.add(r);
            } else {
                left.add(Map.of("id", r.id, "data_hora", String.valueOf(r.date), "motivo", r.skip));
            }
        }
        log(j, all.size() + " partidas confirmadas (" + set + "); " + ready.size() + " prontas para a luta.");
        List<RealCalibrationModel.Pair> pairs = new ArrayList<>();
        List<CountedCompare.Case> countedCases = new ArrayList<>();
        List<Object[]> typeRows = new ArrayList<>();
        List<double[]> targetPairs = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        int hits = 0;
        Set<String> unknown = new LinkedHashSet<>();
        ExecutorService pool = pool();
        try {
            for (Ready r : ready) {
                if (j != null && "parado".equals(j.state)) {
                    break;
                }
                Fought f = fight(r, seeds, null, null, pool);
                Fought second = noise ? fight(r, seeds, seeds, null, null, pool) : null;
                r.made.clear();   // the next matches do not use them
                unknown.addAll(r.unknown);
                boolean predictedWin = f.advantage > 0;
                if (predictedWin == r.won) {
                    hits++;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", r.id);
                row.put("data_hora", r.date);
                row.put("minuto", r.minute);
                row.put("venceu", r.won);
                row.put("meu", r.me);
                row.put("vantagem", RealCalibrationModel.round(f.advantage, 3));
                row.put("acertou", predictedWin == r.won);
                List<String> absent = new ArrayList<>();
                for (Player p : r.players) {
                    if (!f.measures.containsKey(p.key)) {
                        absent.add(p.key + " · " + p.champion);
                    }
                }
                if (!absent.isEmpty()) {
                    row.put("fora_da_luta", absent);
                }
                List<Map<String, Object>> players = new ArrayList<>();
                for (int team = 0; team < 2; team++) {
                    List<Player> side = new ArrayList<>();
                    for (Player p : r.players) {
                        if (p.team == team) {
                            side.add(p);
                        }
                    }
                    Map<String, double[]> predicted = new LinkedHashMap<>();
                    Map<String, double[]> real = new LinkedHashMap<>();
                    CalibrationRuler.Team ruled = new CalibrationRuler.Team();
                    ruled.match = r.id;
                    ruled.cls = new String[side.size()];
                    ruled.gold = new Double[side.size()];
                    ruled.xp = new Double[side.size()];
                    ruled.present = new boolean[side.size()];
                    for (int i = 0; i < side.size(); i++) {
                        ruled.cls[i] = side.get(i).cls;
                        ruled.gold[i] = side.get(i).gold;
                        ruled.xp[i] = side.get(i).xp;
                        ruled.present[i] = f.measures.containsKey(side.get(i).key);
                    }
                    for (String m : RealCalibrationModel.MEASURES.keySet()) {
                        double[] a = new double[side.size()];
                        double[] a2 = new double[side.size()];
                        double[] b = new double[side.size()];
                        boolean complete = true;
                        for (int i = 0; i < side.size(); i++) {
                            a[i] = f.measures.getOrDefault(side.get(i).key, Map.of()).getOrDefault(m, 0.0);
                            a2[i] = second == null ? 0 : second.measures.getOrDefault(side.get(i).key, Map.of()).getOrDefault(m, 0.0);
                            Double v = side.get(i).real.get(m);
                            complete &= v != null;
                            b[i] = v == null ? 0 : v;
                        }
                        predicted.put(m, RealCalibrationModel.shares(a));
                        real.put(m, complete ? RealCalibrationModel.shares(b) : null);
                        ruled.sim.put(m, predicted.get(m));
                        ruled.real.put(m, real.get(m));
                        ruled.simB.put(m, second == null ? null : RealCalibrationModel.shares(a2));
                    }
                    teams.add(ruled);
                    // Rodada 31, part 2: the team's totals, real and simulated, for each item's share in its team
                    double[] teamReal = new double[2];
                    double[] teamSim = new double[2];
                    for (Player p : side) {
                        teamReal[0] += p.real.getOrDefault("cura", 0.0);
                        teamReal[1] += p.real.getOrDefault("dano", 0.0);
                        teamSim[0] += f.measures.getOrDefault(p.key, Map.of()).getOrDefault("cura", 0.0);
                        teamSim[1] += f.measures.getOrDefault(p.key, Map.of()).getOrDefault("dano", 0.0);
                    }
                    for (Player p : side) {
                        if (!p.counted.isEmpty() && f.measures.containsKey(p.key)) {
                            CountedCompare.Case c = new CountedCompare.Case();
                            c.match = r.id;
                            c.player = p.key;
                            c.champion = p.champion;
                            c.cls = p.cls;
                            c.minutes = r.minute;
                            c.seconds = f.seconds.getOrDefault(p.key, 0.0);
                            c.counted = p.counted;
                            c.simulated = f.bySource.getOrDefault(p.key, Map.of());
                            c.teamReal = teamReal;
                            c.teamSim = teamSim;
                            c.realCare = p.realCare;
                            countedCases.add(c);
                        }
                    }
                    for (int i = 0; i < side.size(); i++) {
                        Player p = side.get(i);
                        Map<String, Object> pr = new LinkedHashMap<>();
                        pr.put("jogador", p.key);
                        pr.put("campeao", p.champion);
                        pr.put("classe", p.cls);
                        pr.put("itens", p.itemNames);
                        pr.put("caminho", p.pathSource);
                        Map<String, Object> cmp = new LinkedHashMap<>();
                        for (String m : RealCalibrationModel.MEASURES.keySet()) {
                            double pv = predicted.get(m)[i];
                            Double rv = real.get(m) == null ? null : real.get(m)[i];
                            Map<String, Object> c = new LinkedHashMap<>();
                            c.put("previsto", RealCalibrationModel.round(100 * pv, 1));
                            c.put("real", rv == null ? null : RealCalibrationModel.round(100 * rv, 1));
                            cmp.put(m, c);
                            if (rv != null && f.measures.containsKey(p.key)) {
                                pairs.add(new RealCalibrationModel.Pair(m, p.cls, pv, rv));
                            }
                        }
                        pr.put("parcelas", cmp);
                        Map<String, Object> careParts = new LinkedHashMap<>();
                        for (String k : CARE_PARTS) {
                            careParts.put(k, Math.round(f.measures.getOrDefault(p.key, Map.of()).getOrDefault(k, 0.0)));
                        }
                        careParts.put("cura_recebida", Math.round(f.measures.getOrDefault(p.key, Map.of()).getOrDefault("cura_recebida", 0.0)));
                        pr.put("cura_partes", Map.of("simulado", careParts, "real", p.realCare));
                        pr.put("vivo", RealCalibrationModel.round(f.measures.getOrDefault(p.key, Map.of()).getOrDefault("vivo", 0.0), 2));
                        Map<String, Double> simTypes = new LinkedHashMap<>();
                        for (String k : TYPES) {
                            simTypes.put(k, f.measures.getOrDefault(p.key, Map.of()).getOrDefault("dano_" + k, 0.0));
                        }
                        pr.put("tipos", Map.of("simulado", percent(simTypes), "real", percent(p.realTypes)));
                        Map<String, Double> simTargets = new LinkedHashMap<>();
                        for (Player e : r.players) {
                            if (e.team != p.team) {
                                simTargets.put(e.key, f.dealtTo.getOrDefault(p.key, Map.of()).getOrDefault(e.champion, 0.0));
                            }
                        }
                        pr.put("alvos", Map.of("simulado", percent(simTargets), "real", percent(p.realTargets)));
                        if (!p.realTypes.isEmpty() && f.measures.containsKey(p.key)) {
                            typeRows.add(new Object[] {p.champion, percent(simTypes), percent(p.realTypes)});
                        }
                        if (!p.realTargets.isEmpty() && f.measures.containsKey(p.key)) {
                            Map<String, Double> sp = percent(simTargets);
                            Map<String, Double> rp = percent(p.realTargets);
                            for (String e : sp.keySet()) {
                                if (rp.containsKey(e)) {
                                    targetPairs.add(new double[] {sp.get(e), rp.get(e)});
                                }
                            }
                        }
                        players.add(pr);
                    }
                }
                row.put("jogadores", players);
                rows.add(row);
                log(j, "partida " + r.id + " (" + r.date + "): " + (r.won ? "vitória" : "derrota") + ", a luta deu "
                        + (predictedWin ? "vitória" : "derrota") + " (vantagem " + Math.round(100 * f.advantage) + ").");
            }
        } finally {
            pool.shutdownNow();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("criado_em", LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString());
        out.put("conjunto", set);
        out.put("medida_cura", careMeasure);
        out.put("variante", variant);
        out.put("sementes", seeds);
        out.put("partidas", rows.size());
        out.put("vencedor_acerto", rows.isEmpty() ? null : RealCalibrationModel.round((double) hits / rows.size(), 3));
        int wins = (int) rows.stream().filter(x -> Boolean.TRUE.equals(x.get("venceu"))).count();
        out.put("vencedor_base", rows.isEmpty() ? null : RealCalibrationModel.round((double) Math.max(wins, rows.size() - wins) / rows.size(), 3));
        out.put("parcelas", RealCalibrationModel.agreement(pairs));
        Map<String, Object> ruler = CalibrationRuler.ruler(teams, new ArrayList<>(RealCalibrationModel.MEASURES.keySet()),
                (int) setting("regua", "bootstrap", 1000), (long) setting("regua", "semente_bootstrap", 25));
        out.put("regua", ruler);
        out.put("ruido_sementes", noise ? seeds + ".." + (2 * seeds - 1) : null);
        Map<String, Object> criterion = CalibrationRuler.newCriterion(ruler, rows.size(), (int) minMatches(), minRho());
        criterion.put("aplicado", applyNew());
        out.put("criterio_novo", criterion);
        // Rodada 31, part 0: the matches of each account, and the verdict of the main account alone when the others are many
        Map<String, Integer> accounts = new LinkedHashMap<>();
        Set<Long> mainIds = new LinkedHashSet<>();
        for (Ready r : ready) {
            accounts.merge(r.account == null ? "principal" : r.account, 1, Integer::sum);
            if (r.account == null) {
                mainIds.add(r.id);
            }
        }
        out.put("contas", accounts);
        if (!ready.isEmpty() && 1.0 - (double) mainIds.size() / ready.size() > setting("divisao", "outras_contas_acima", 0.33)) {
            List<CalibrationRuler.Team> mainTeams = new ArrayList<>();
            teams.forEach(tm -> {
                if (mainIds.contains(tm.match)) {
                    mainTeams.add(tm);
                }
            });
            Map<String, Object> main = new LinkedHashMap<>();
            main.put("partidas", mainIds.size());
            Map<String, Object> mainRuler = CalibrationRuler.ruler(mainTeams, new ArrayList<>(RealCalibrationModel.MEASURES.keySet()),
                    (int) setting("regua", "bootstrap", 1000), (long) setting("regua", "semente_bootstrap", 25));
            main.put("regua", mainRuler);
            Map<String, Object> mainCrit = CalibrationRuler.newCriterion(mainRuler, mainIds.size(), (int) minMatches(), minRho());
            main.put("acompanha", Boolean.TRUE.equals(mainCrit.get("acompanha")));
            out.put("so_conta_principal", main);
        }
        // Rodada 25, part 6: once applied, "follows" is the new criterion (above the best baseline, by the whole interval)
        out.put("acompanha", applyNew() ? Boolean.TRUE.equals(criterion.get("acompanha")) : follows(out));
        out.put("onde_erra", whereItErrs(ruler, (Map<String, Object>) out.get("parcelas")));
        out.put("tipos_de_dano", damageTypes(typeRows, 10));
        // Rodada 31, part 2: what the game counted for each item and rune against what the Arena counts for it
        out.put("contados", CountedCompare.compare(countedCases, CountedStats.load()));
        out.put("cura_e_escudo_confere", CountedCompare.careCheck(countedCases, CountedStats.load()));
        out.put("fontes_arena", CountedCompare.sources(countedCases, 40));
        out.put("quem_bate_em_quem", whoHitsWhom(targetPairs));
        out.put("itens_desconhecidos", new ArrayList<>(unknown));
        // Rodada 29, part 2: how many players fought with the user's path (the rest, the estimate)
        out.put("caminhos_usuario", ready.stream().mapToLong(x -> x.players.stream().filter(p -> "usuario".equals(p.pathSource)).count()).sum());
        out.put("fora", left);
        out.put("lutas", rows);
        jdbc.update("INSERT INTO calibracao_real (criado_em, partidas, resultado) VALUES (?, ?, ?)", out.get("criado_em"), rows.size(),
                JSON.writeValueAsString(out));
        log(j, "pronto: " + rows.size() + " partidas comparadas.");
        return out;
    }

    /** The damage types of the Arena and of the tooltips. */
    static final List<String> TYPES = List.of("fisico", "magico", "verdadeiro");

    /** Shares in % of a map's values (empty when they add to nothing). */
    static Map<String, Double> percent(Map<String, Double> values) {
        double sum = values.values().stream().mapToDouble(Double::doubleValue).sum();
        Map<String, Double> out = new LinkedHashMap<>();
        if (sum <= 0) {
            return out;
        }
        values.forEach((k, v) -> out.put(k, RealCalibrationModel.round(100 * v / sum, 1)));
        return out;
    }

    /**
     * Rodada 25, part 3: by champion, how far the Arena's split of its damage by type is from the tooltip's: the mean
     * over its appearances of half the summed gaps between the shares (0 = the same split, 100 = nothing in common),
     * with both splits on average; the {@code worst} largest first.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> damageTypes(List<Object[]> rows, int worst) {
        Map<String, double[]> by = new LinkedHashMap<>();
        for (Object[] row : rows) {
            Map<String, Double> sim = (Map<String, Double>) row[1];
            Map<String, Double> real = (Map<String, Double>) row[2];
            if (sim.isEmpty() || real.isEmpty()) {
                continue;
            }
            double[] acc = by.computeIfAbsent((String) row[0], k -> new double[2 + 2 * TYPES.size()]);
            double gap = 0;
            for (int i = 0; i < TYPES.size(); i++) {
                double s = sim.getOrDefault(TYPES.get(i), 0.0);
                double r = real.getOrDefault(TYPES.get(i), 0.0);
                gap += Math.abs(s - r);
                acc[2 + i] += s;
                acc[2 + TYPES.size() + i] += r;
            }
            acc[0] += gap / 2;
            acc[1]++;
        }
        List<Map<String, Object>> list = new ArrayList<>();
        double all = 0;
        int n = 0;
        for (Map.Entry<String, double[]> e : by.entrySet()) {
            double[] acc = e.getValue();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("campeao", e.getKey());
            m.put("vezes", (int) acc[1]);
            m.put("distancia", RealCalibrationModel.round(acc[0] / acc[1], 1));
            Map<String, Double> sim = new LinkedHashMap<>();
            Map<String, Double> real = new LinkedHashMap<>();
            for (int i = 0; i < TYPES.size(); i++) {
                sim.put(TYPES.get(i), RealCalibrationModel.round(acc[2 + i] / acc[1], 1));
                real.put(TYPES.get(i), RealCalibrationModel.round(acc[2 + TYPES.size() + i] / acc[1], 1));
            }
            m.put("simulado", sim);
            m.put("real", real);
            list.add(m);
            all += acc[0];
            n += (int) acc[1];
        }
        list.sort((x, y) -> Double.compare((double) y.get("distancia"), (double) x.get("distancia")));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("distancia_media", n == 0 ? null : RealCalibrationModel.round(all / n, 1));
        out.put("campeoes", by.size());
        out.put("piores", list.subList(0, Math.min(worst, list.size())));
        return out;
    }

    /**
     * Rodada 25, part 3, only recorded: each player's share of its damage on each enemy, the Arena's against the
     * tooltip's (Spearman over every pair, and the pairs).
     */
    static Map<String, Object> whoHitsWhom(List<double[]> pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        double[] a = new double[pairs.size()];
        double[] b = new double[pairs.size()];
        for (int i = 0; i < pairs.size(); i++) {
            a[i] = pairs.get(i)[0];
            b[i] = pairs.get(i)[1];
        }
        out.put("pares", pairs.size());
        Double rho = pairs.size() < 3 ? null : RealCalibrationModel.spearman(a, b);
        out.put("spearman", rho == null ? null : RealCalibrationModel.round(rho, 3));
        return out;
    }

    /**
     * Whether the simulation follows the real game well enough for the item swaps to mean something: 8 matches or
     * more, and the damage shares ranked alike (Spearman 0.5 or more).
     */
    @SuppressWarnings("unchecked")
    static boolean follows(Map<String, Object> out) {
        Object rho = ((Map<String, Object>) ((Map<String, Object>) out.get("parcelas")).get("dano")).get("spearman");
        return ((Number) out.get("partidas")).intValue() >= 8 && rho instanceof Number && ((Number) rho).doubleValue() >= 0.5;
    }

    /** Whether the new criterion of part 0 decides "follows" (acompanha.novo.aplicar, set after the test of part 6). */
    @SuppressWarnings("unchecked")
    boolean applyNew() {
        Object block = ((Map<String, Object>) settings.getOrDefault("acompanha", Map.of())).get("novo");
        return block instanceof Map && Boolean.TRUE.equals(((Map<String, Object>) block).get("aplicar"));
    }

    /**
     * Rodada 25, part 6: where the simulation still errs, per measure that is not above its best baseline by the whole
     * interval: its Spearman, that baseline's, the interval of the difference, and the class with the largest bias.
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> whereItErrs(Map<String, Object> ruler, Map<String, Object> shares) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String m : RealCalibrationModel.MEASURES.keySet()) {
            Map<String, Object> x = (Map<String, Object>) ruler.get(m);
            if (x == null) {
                continue;
            }
            double[] diff = (double[]) x.get("diferenca_ic");
            if (diff != null && diff[0] > 0) {
                continue;
            }
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("medida", m);
            e.put("spearman", ((Map<String, Object>) x.get("simulado")).get("spearman"));
            Object best = x.get("melhor_linha");
            e.put("linha", best);
            e.put("linha_spearman", best == null ? null : ((Map<String, Object>) x.get(String.valueOf(best))).get("spearman"));
            e.put("diferenca_ic", diff);
            Map<String, Object> byClass = (Map<String, Object>) ((Map<String, Object>) shares.getOrDefault(m, Map.of())).getOrDefault("vies_por_classe", Map.of());
            String worst = null;
            double bias = 0;
            for (Map.Entry<String, Object> c : byClass.entrySet()) {
                double v = ((Number) ((Map<String, Object>) c.getValue()).get("vies")).doubleValue();
                if (worst == null || Math.abs(v) > Math.abs(bias)) {
                    worst = c.getKey();
                    bias = v;
                }
            }
            e.put("classe", worst);
            e.put("vies", worst == null ? null : bias);
            out.add(e);
        }
        return out;
    }

    private double minMatches() {
        return setting("acompanha", "partidas_minimas", 8);
    }

    private double minRho() {
        return setting("acompanha", "spearman_minimo", 0.5);
    }

    /** The last calibration (null = none yet) and the number of confirmed matches ready to fight. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> latest() throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> last = jdbc.queryForList("SELECT resultado FROM calibracao_real ORDER BY id DESC LIMIT 1", String.class);
        out.put("ultimo", last.isEmpty() ? null : JSON.readValue(last.get(0), new TypeReference<Map<String, Object>>() { }));
        out.put("historico", jdbc.queryForList("SELECT criado_em, partidas FROM calibracao_real ORDER BY id"));
        // Rodada 25, part 6: the verdict is the last run on a test set (the adjustment set only diagnoses); Rodada 31: one
        // per named test set, the newest run first
        List<Map<String, Object>> verdicts = new ArrayList<>();
        for (String set : namedSets.keySet()) {
            List<String> test = jdbc.queryForList("SELECT resultado FROM calibracao_real WHERE json_extract(resultado, '$.conjunto') = ? "
                    + "ORDER BY id DESC LIMIT 1", String.class, set);
            if (test.isEmpty()) {
                continue;
            }
            Map<String, Object> t = JSON.readValue(test.get(0), new TypeReference<Map<String, Object>>() { });
            Map<String, Object> verdict = new LinkedHashMap<>();
            verdict.put("conjunto", set);
            verdict.put("criado_em", t.get("criado_em"));
            verdict.put("partidas", t.get("partidas"));
            verdict.put("variante", t.get("variante"));
            verdict.put("acompanha", t.get("acompanha"));
            verdict.put("onde_erra", t.get("onde_erra"));
            verdict.put("contas", t.get("contas"));
            Object main = t.get("so_conta_principal");
            if (main instanceof Map) {
                verdict.put("so_conta_principal", Map.of("partidas", ((Map<String, Object>) main).get("partidas"),
                        "acompanha", ((Map<String, Object>) main).get("acompanha")));
            }
            verdicts.add(verdict);
        }
        verdicts.sort((a, b) -> String.valueOf(b.get("criado_em")).compareTo(String.valueOf(a.get("criado_em"))));
        if (!verdicts.isEmpty()) {
            out.put("veredito", verdicts.get(0));
        }
        out.put("vereditos", verdicts);
        Integer confirmed = jdbc.queryForObject("SELECT COUNT(*) FROM partida_importada WHERE estado = 'confirmada'", Integer.class);
        out.put("confirmadas", confirmed);
        out.put("teste", testMatches.size());
        // Rodada 31, part 0: how many confirmed matches each set holds, and of which account
        Map<String, Object> sizes = new LinkedHashMap<>();
        List<Map<String, Object>> all = jdbc.queryForList("SELECT id, conta FROM partida_importada WHERE estado = 'confirmada'");
        for (String set : sets()) {
            Map<String, Integer> accounts = new LinkedHashMap<>();
            for (Map<String, Object> m : all) {
                if (inSet(((Number) m.get("id")).longValue(), set)) {
                    accounts.merge(m.get("conta") == null ? "principal" : String.valueOf(m.get("conta")), 1, Integer::sum);
                }
            }
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("partidas", accounts.values().stream().mapToInt(Integer::intValue).sum());
            x.put("contas", accounts);
            x.put("guardado", held.contains(set));
            sizes.put(set, x);
        }
        out.put("conjuntos", sizes);
        return out;
    }

    /**
     * Each item of one player in one real match: the same team fight without it, against the fight with it (the
     * user's side's advantage, and the player's damage dealt and taken). The calibration says how far to trust it.
     */
    public Map<String, Object> impact(long matchId, String key, int seeds) throws Exception {
        Ready r = match(matchId);
        if (r.skip != null) {
            throw new IllegalArgumentException("Partida fora da calibração: " + r.skip + ".");
        }
        Player p = r.players.stream().filter(x -> x.key.equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Jogador " + key + " não está na partida."));
        int n = Math.max(1, Math.min(8, seeds));
        ExecutorService pool = pool();
        try {
            Fought base = fight(r, n, null, null, pool);
            double sign = p.team == 0 ? 1 : -1;
            List<Map<String, Object>> items = new ArrayList<>();
            for (int i = 0; i < p.items.size(); i++) {
                Fought f = fight(r, n, key, p.items.get(i), pool);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("item", p.itemNames.get(i));
                row.put("vantagem", RealCalibrationModel.round(sign * (base.advantage - f.advantage), 3));
                row.put("dano", Math.round(base.measures.get(key).get("dano") - f.measures.get(key).get("dano")));
                row.put("sofrido", Math.round(base.measures.get(key).get("sofrido") - f.measures.get(key).get("sofrido")));
                items.add(row);
            }
            items.sort((a, b) -> Double.compare(((Number) b.get("vantagem")).doubleValue(), ((Number) a.get("vantagem")).doubleValue()));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("partida", matchId);
            out.put("jogador", key);
            out.put("campeao", p.champion);
            out.put("sementes", n);
            out.put("vantagem", RealCalibrationModel.round(sign * base.advantage, 3));
            out.put("itens", items);
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void log(ImportedMatchService.Job j, String line) {
        if (j != null) {
            j.log.add(line);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> read(Object json) {
        if (json == null) {
            return Map.of();
        }
        if (json instanceof Map) {
            return (Map<String, Object>) json;
        }
        try {
            return JSON.readValue(String.valueOf(json), new TypeReference<Map<String, Object>>() { });
        } catch (IOException e) {
            return Map.of();
        }
    }
}
