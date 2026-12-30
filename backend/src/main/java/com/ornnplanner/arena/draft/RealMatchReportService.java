package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.fight.BuildArchetypes;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Partidas › Relatórios: the user's real matches read together by {@link RealMatchReportModel} (who weighed against
 * whom, the builds against the compositions). The items are the calibration's reading (the user's corrections and
 * "build mudou?" included); the damage is the Dados screen's tooltips. Nothing is stored: each request reads the
 * matches again. Local only, like every real-match screen.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RealMatchReportService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    /** A player's end gold outside these bounds is a misread (no Wild Rift match ends there). */
    static final double MIN_GOLD = 500;
    static final double MAX_GOLD = 60000;
    /** Kills of one enemy past this in one match are a misread. */
    static final double MAX_KILLS = 30;

    private final JdbcTemplate jdbc;
    private final RealCalibrationService calibration;
    private final PlannerService planner;
    private final BuildArchetypes archetypes;
    private final LeagueService league;
    private final RealMatchReportModel.Settings settings = new RealMatchReportModel.Settings();
    private double armorHeavy = 0.6;
    private double mrHeavy = 0.4;
    /** Per account, the measures that matter most there (relatorio_partidas.yml › contas). */
    private final Map<String, List<String>> focus = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    public RealMatchReportService(JdbcTemplate jdbc, RealCalibrationService calibration, PlannerService planner, BuildArchetypes archetypes,
                                  LeagueService league, @Value("${planner.seed.real-report:classpath:seed/relatorio_partidas.yml}") Resource file) {
        this.jdbc = jdbc;
        this.calibration = calibration;
        this.planner = planner;
        this.archetypes = archetypes;
        this.league = league;
        try (InputStream in = file.getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> comp = (Map<String, Object>) root.getOrDefault("composicao", Map.of());
            Map<String, Object> min = (Map<String, Object>) root.getOrDefault("minimo", Map.of());
            Map<String, Object> limit = (Map<String, Object>) root.getOrDefault("limite", Map.of());
            settings.physicalMin = num(comp.get("fisica_min"), settings.physicalMin);
            settings.magicMin = num(comp.get("magica_min"), settings.magicMin);
            settings.resistMinGold = num(root.get("resistencia_min_ouro"), settings.resistMinGold);
            settings.minPair = (int) num(min.get("par"), settings.minPair);
            settings.minArchetype = (int) num(min.get("arquetipo"), settings.minArchetype);
            settings.minItem = (int) num(min.get("item"), settings.minItem);
            settings.pairLimit = (int) num(limit.get("pares"), settings.pairLimit);
            settings.itemLimit = (int) num(limit.get("itens"), settings.itemLimit);
            Map<String, Object> impact = (Map<String, Object>) root.getOrDefault("impacto_itens", Map.of());
            settings.minImpact = (int) num(impact.get("minimo_item"), settings.minImpact);
            settings.minImpactCell = (int) num(impact.get("minimo_situacao"), settings.minImpactCell);
            armorHeavy = num(impact.get("armadura_min"), armorHeavy);
            mrHeavy = num(impact.get("magica_max"), mrHeavy);
            Map<String, Object> lane = (Map<String, Object>) root.getOrDefault("rota", Map.of());
            settings.minDuel = (int) num(lane.get("minimo"), settings.minDuel);
            settings.duelLimit = (int) num(lane.get("limite"), settings.duelLimit);
            Map<String, Object> builds = (Map<String, Object>) root.getOrDefault("builds", Map.of());
            settings.minBuild = (int) num(builds.get("minimo"), settings.minBuild);
            settings.buildLimit = (int) num(builds.get("limite"), settings.buildLimit);
            Map<String, Object> accounts = (Map<String, Object>) root.getOrDefault("contas", Map.of());
            accounts.forEach((k, v) -> {
                Object focus = v instanceof Map ? ((Map<String, Object>) v).get("foco") : null;
                if (focus instanceof List) {
                    List<String> f = new ArrayList<>();
                    ((List<Object>) focus).forEach(x -> f.add(String.valueOf(x)));
                    this.focus.put(k, f);
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
    }

    /** The item impact's split of the enemy's resistance gold (the terciles are filled from the data). */
    RealItemImpactModel.Cuts cuts() {
        RealItemImpactModel.Cuts c = new RealItemImpactModel.Cuts();
        c.armorHeavy = armorHeavy;
        c.mrHeavy = mrHeavy;
        return c;
    }

    /** Each item row of an impact report gets its shop id (the screen's icon). */
    @SuppressWarnings("unchecked")
    Map<String, Object> withIds(Map<String, Object> impact) {
        Map<String, Long> ids = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        for (Map<String, Object> row : (List<Map<String, Object>>) impact.getOrDefault("itens", List.of())) {
            row.put("id", ids.get(String.valueOf(row.get("item"))));
        }
        return impact;
    }

    /** The stage report's item rows named by id, as the stream's page draws them. */
    @SuppressWarnings("unchecked")
    void itemIds(Map<String, Object> report) {
        Map<String, Long> ids = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        for (String k : List.of("itensDano", "itensVitoria")) {
            ((List<Map<String, Object>>) report.get(k)).forEach(r -> r.put("id", ids.get(String.valueOf(r.get("item")))));
        }
    }

    java.util.Set<String> finishedItems() {
        java.util.Set<String> out = new java.util.HashSet<>();
        planner.itemViews().stream().filter(Model.ItemDef::finished).forEach(i -> out.add(i.name));
        return out;
    }

    RealMatchReportModel.Settings settings() {
        return settings;
    }

    private static double num(Object o, double fallback) {
        return o instanceof Number ? ((Number) o).doubleValue() : fallback;
    }

    /** The report over the confirmed matches (all = also those still "a conferir"). */
    public Map<String, Object> report(boolean all) {
        return report(all, null);
    }

    /** As the account: every match, the colleagues' too (in those nobody is "the user"). */
    public static final String EVERYONE = "*";

    /**
     * The report over one account ("principal", another of the user's, or a colleague's, who is then the one it speaks
     * to); null = the user's accounts together; {@link #EVERYONE} = also the colleagues'.
     */
    public Map<String, Object> report(boolean all, String account) {
        List<RealMatchReportModel.Match> matches = matches(all, account);
        keepHolders(all, account, matches);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("partidas", matches.size());
        out.put("todas", all);
        out.put("conta", account);
        out.put("colegas", jdbc.queryForList("SELECT DISTINCT conta FROM partida_importada WHERE resultado IS NOT NULL AND colega = 1 ORDER BY 1", String.class));
        out.put("contas", jdbc.queryForList("SELECT DISTINCT COALESCE(conta, 'principal') FROM partida_importada WHERE resultado IS NOT NULL AND colega IS NULL "
                + "ORDER BY COALESCE(conta, 'principal') <> 'principal', 1", String.class));
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("fisica_min", settings.physicalMin);
        s.put("magica_min", settings.magicMin);
        s.put("resistencia_min_ouro", settings.resistMinGold);
        s.put("minimo_par", settings.minPair);
        s.put("minimo_arquetipo", settings.minArchetype);
        s.put("minimo_item", settings.minItem);
        s.put("minimo_impacto", settings.minImpact);
        s.put("minimo_situacao", settings.minImpactCell);
        s.put("minimo_rota", settings.minDuel);
        s.put("minimo_build", settings.minBuild);
        s.put("foco", focus.getOrDefault(account == null || account.isBlank() ? "juntas" : account.trim(), focus.getOrDefault("juntas", List.of())));
        out.put("ajustes", s);
        Map<String, Integer> comps = new LinkedHashMap<>();
        RealMatchReportModel.COMPS.forEach(c -> comps.put(c, 0));
        for (RealMatchReportModel.Match m : matches) {
            for (RealMatchReportModel.Player p : m.players) {
                String c = p.me ? RealMatchReportModel.comp(m, p, settings) : null;
                if (c != null) {
                    comps.merge(c, 1, Integer::sum);
                }
            }
        }
        out.put("suas_composicoes", comps);
        out.put("pares", RealMatchReportModel.pairs(matches, settings));
        out.put("contra_voce", RealMatchReportModel.againstMe(matches, settings));
        out.put("voce_contra", RealMatchReportModel.byMe(matches, settings));
        out.put("arquetipos", RealMatchReportModel.archetypes(matches, settings));
        out.put("itens", RealMatchReportModel.items(matches, settings));
        out.put("resposta", RealMatchReportModel.response(matches, settings));
        out.put("impacto_itens", withIds(RealItemImpactModel.history(matches, settings, cuts())));
        out.put("rota", RealLaneReportModel.report(matches, settings.minDuel, settings.duelLimit));
        out.put("builds", RealBuildReportModel.report(matches, settings.minBuild, settings.buildLimit));
        out.put("partidas_info", info(matches));
        return out;
    }

    /** Each match of the report in a line for its links: date and time, queue, result, the user's champion. */
    Map<String, Object> info(List<RealMatchReportModel.Match> matches) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (RealMatchReportModel.Match m : matches) {
            Map<String, Object> x = new LinkedHashMap<>();
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT data_hora, tipo, conta, colega FROM partida_importada WHERE id = ?", m.id);
            if (!rows.isEmpty()) {
                x.put("data_hora", rows.get(0).get("data_hora"));
                x.put("tipo", rows.get(0).get("tipo"));
                x.put("conta", rows.get(0).get("conta"));
                x.put("colega", rows.get(0).get("colega"));
            }
            m.players.stream().filter(p -> p.me).findFirst().ifPresent(p -> {
                x.put("campeao", p.champion);
                x.put("venceu", p.won);
            });
            x.put("minutos", Double.isNaN(m.minutes) ? null : Math.round(m.minutes * 10) / 10.0);
            out.put(String.valueOf(m.id), x);
        }
        return out;
    }

    /** Per report (all|account), each item's holders as [match id, player key]: the item sheet reads them. */
    private final Map<String, Map<String, List<Object[]>>> holders = new java.util.concurrent.ConcurrentHashMap<>();

    private static String holdersKey(boolean all, String account) {
        return all + "|" + (account == null || account.isBlank() ? "" : account.trim());
    }

    private void keepHolders(boolean all, String account, List<RealMatchReportModel.Match> matches) {
        Map<String, List<Object[]>> by = new LinkedHashMap<>();
        for (RealMatchReportModel.Match m : matches) {
            for (RealMatchReportModel.Player p : m.players) {
                for (String it : new java.util.LinkedHashSet<>(p.items)) {
                    by.computeIfAbsent(it, k -> new ArrayList<>()).add(new Object[]{m.id, p.key});
                }
            }
        }
        holders.put(holdersKey(all, account), by);
    }

    /** The holders of an item in a report's matches (the last report's, else read again). */
    public List<Object[]> holders(String item, boolean all, String account) {
        Map<String, List<Object[]>> by = holders.get(holdersKey(all, account));
        if (by == null) {
            keepHolders(all, account, matches(all, account));
            by = holders.get(holdersKey(all, account));
        }
        return by.getOrDefault(item, List.of());
    }

    /** The matches with a result, read for the report (a match without its ten champions is left out). */
    public List<RealMatchReportModel.Match> matches(boolean all) {
        return matches(all, null);
    }

    public List<RealMatchReportModel.Match> matches(boolean all, String account) {
        Map<String, Model.ItemDef> byName = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> byName.put(i.name, i));
        Map<String, Double> prices = planner.referenceData().statPrices;
        List<RealMatchReportModel.Match> out = new ArrayList<>();
        boolean everyone = account != null && EVERYONE.equals(account.trim());
        boolean one = account != null && !account.isBlank() && !everyone;
        String sql = "SELECT id FROM partida_importada WHERE resultado IS NOT NULL"
                + (all ? "" : " AND COALESCE(estado, 'confirmada') = 'confirmada'")
                + (one ? " AND COALESCE(conta, 'principal') = ?" : everyone ? "" : " AND colega IS NULL") + " ORDER BY id";
        java.util.Set<Long> friends = everyone
                ? new java.util.HashSet<>(jdbc.queryForList("SELECT id FROM partida_importada WHERE colega = 1", Long.class)) : java.util.Set.of();
        List<Long> ids = one ? jdbc.queryForList(sql, Long.class, account.trim()) : jdbc.queryForList(sql, Long.class);
        for (long id : ids) {
            RealMatchReportModel.Match m = read(id, byName, prices);
            if (m != null) {
                if (friends.contains(id)) {
                    m.players.forEach(p -> p.me = false);
                }
                out.add(m);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private RealMatchReportModel.Match read(long id, Map<String, Model.ItemDef> byName, Map<String, Double> prices) {
        RealCalibrationService.Ready r;
        try {
            r = calibration.match(id);
        } catch (RuntimeException e) {
            return null;
        }
        Map<String, RealCalibrationService.Player> ready = new LinkedHashMap<>();
        if (r.players.size() == 10) {
            r.players.forEach(p -> ready.put(p.key, p));
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT lado, n, campeao, medidas FROM partida_importada_jogador WHERE partida_id = ? ORDER BY lado, n", id);
        if (rows.size() != 10) {
            return null;
        }
        RealMatchReportModel.Match m = new RealMatchReportModel.Match();
        m.id = id;
        m.minutes = r.minute > 0 ? r.minute : Double.NaN;
        Map<RealMatchReportModel.Player, Map<String, Object>> byPlayer = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            RealMatchReportModel.Player p = new RealMatchReportModel.Player();
            p.key = row.get("lado") + String.valueOf(row.get("n"));
            p.team = "a".equals(row.get("lado")) ? 0 : 1;
            p.won = p.team == 0 ? r.won : !r.won;
            p.me = p.key.equals(r.me);
            Map<String, Object> measures = parse(row.get("medidas"));
            RealCalibrationService.Player c = ready.get(p.key);
            if (c != null) {
                p.champion = c.champion;
                p.cls = c.cls;
                p.items.addAll(c.itemNames);
                p.gold = c.gold;
                if (c.page != null) {
                    p.runes.add(c.page.keystone);
                    p.runes.addAll(c.page.primaryRunes);
                    p.runes.add(c.page.secondaryRune);
                    p.runeTree = c.page.primary;
                    p.secondaryTree = c.page.secondary;
                }
                p.spells.addAll(c.spells);
            } else {
                p.champion = row.get("campeao") == null ? null : String.valueOf(row.get("campeao")).trim();
                if (p.champion == null || p.champion.isEmpty()) {
                    return null;
                }
                try {
                    p.cls = league.mainClass(p.champion);
                } catch (RuntimeException e) {
                    p.cls = null;
                }
                Map<String, Object> gear = (Map<String, Object>) measures.getOrDefault("equipamento", Map.of());
                for (Object o : (List<Object>) gear.getOrDefault("itens", List.of())) {
                    if (o instanceof Map && ((Map<String, Object>) o).get("nome") != null) {
                        p.items.add(String.valueOf(((Map<String, Object>) o).get("nome")));
                    }
                }
                for (Object o : (List<Object>) gear.getOrDefault("runas", List.of())) {
                    Object name = o instanceof Map ? ((Map<String, Object>) o).get("nome") : null;
                    p.runes.add(name == null ? null : String.valueOf(name));
                }
                for (Object o : (List<Object>) gear.getOrDefault("feiticos", List.of())) {
                    if (o instanceof Map && ((Map<String, Object>) o).get("nome") != null) {
                        p.spells.add(String.valueOf(((Map<String, Object>) o).get("nome")));
                    }
                }
            }
            if (p.gold == null) {
                p.gold = cellValue(measures, "geral", "Total de ouro");
            }
            if (p.gold != null && (p.gold < MIN_GOLD || p.gold > MAX_GOLD)) {
                // a misread total (the reader's digits), not a match's gold
                p.gold = null;
            }
            List<Model.ItemDef> defs = new ArrayList<>();
            int place = 0;
            for (String name : p.items) {
                Model.ItemDef d = byName.get(name);
                if (d != null) {
                    defs.add(d);
                    p.armorGold += statGold(d, "Armor", prices);
                    p.mrGold += statGold(d, "Magic Resistance", prices);
                    p.healthGold += statGold(d, "Max Health", prices);
                    p.kind.put(name, kindOf(d, prices));
                }
                // the end screen's slots are the purchase order, except the boots (always the last slot)
                p.position.put(name, d != null && d.boots() ? 0 : ++place);
            }
            if (!defs.isEmpty()) {
                p.archetype = archetypes.ofItems(defs).name;
            }
            Map<String, Object> tips = (Map<String, Object>) measures.getOrDefault("dicas", Map.of());
            Map<String, Object> general = (Map<String, Object>) tips.getOrDefault("geral", Map.of());
            lines(general.get("Dano causado"), p.dealtTo, p.dealtTypes);
            lines(general.get("Total de dano sofrido"), p.takenFrom, null);
            byPlayer.put(p, measures);
            Object kills = ((Map<String, Object>) tips.getOrDefault("dano_causado", Map.of())).get("Abates de Campeões");
            lines(kills, p.killsOf, null);
            // the reader flags a tooltip whose rows do not add up to the Dados cell; a kill count past MAX_KILLS is a misread
            p.killsRead = kills instanceof Map && !Boolean.FALSE.equals(((Map<String, Object>) kills).get("confere"))
                    && p.killsOf.values().stream().allMatch(v -> v <= MAX_KILLS);
            if (!p.killsRead) {
                p.killsOf.clear();
            }
            m.players.add(p);
        }
        // before mitigation, without the executions (who executes is known only now)
        Map<String, List<String>> items = new LinkedHashMap<>();
        m.players.forEach(p -> items.put(p.key, PreMitigation.with(p.items, p.champion)));
        java.util.Set<String> executing = PreMitigation.holders(items);
        byPlayer.forEach((p, measures) -> {
            Map<String, Object> tips = (Map<String, Object>) PreMitigation.without(measures, executing).getOrDefault("dicas", Map.of());
            lines(((Map<String, Object>) tips.getOrDefault("dano_sofrido", Map.of())).get(PreMitigation.COLUMN), p.preFrom, null);
        });
        lanes(m, id);
        return m;
    }

    /**
     * Each player's lane and lane opponent, as the match screen estimates them (the meta's presence of each champion in
     * each lane); the user's lane opponent told in the form wins over the estimate, and the two are paired both ways.
     */
    @SuppressWarnings("unchecked")
    private void lanes(RealMatchReportModel.Match m, long id) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RealMatchReportModel.Player p : m.players) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("lado", p.key.substring(0, 1));
            row.put("n", p.key.substring(1));
            row.put("campeao", p.champion);
            rows.add(row);
        }
        Map<String, String> lanes;
        try {
            lanes = RealMatchScreenService.lanes(rows, league);
        } catch (RuntimeException e) {
            return;
        }
        Map<String, RealMatchReportModel.Player> byKey = new LinkedHashMap<>();
        for (RealMatchReportModel.Player p : m.players) {
            byKey.put(p.key, p);
            p.lane = lanes.get(p.key);
            p.laneOpponent = RealMatchScreenService.opponentOf(p.key, lanes);
        }
        List<String> forms = jdbc.queryForList("SELECT dados FROM partida_anotacao WHERE partida_id = ?", String.class, id);
        Map<String, Object> form = forms.isEmpty() ? Map.of() : parse(forms.get(0));
        Object told = form.get("oponente_rota");
        RealMatchReportModel.Player me = m.players.stream().filter(p -> p.me).findFirst().orElse(null);
        if (me != null && told instanceof Map && byKey.get(String.valueOf(((Map<String, Object>) told).get("jogador"))) != null) {
            RealMatchReportModel.Player opp = byKey.get(String.valueOf(((Map<String, Object>) told).get("jogador")));
            if (opp.team != me.team) {
                for (RealMatchReportModel.Player p : m.players) {
                    if (p != me && p != opp && (me.key.equals(p.laneOpponent) || opp.key.equals(p.laneOpponent))) {
                        p.laneOpponent = null;
                    }
                }
                me.laneOpponent = opp.key;
                opp.laneOpponent = me.key;
            }
        }
    }

    /** A cell of the Dados screen (view -> column -> valor), null when not read. */
    @SuppressWarnings("unchecked")
    static Double cellValue(Map<String, Object> measures, String view, String column) {
        Object v = measures.get(view);
        Object c = v instanceof Map ? ((Map<String, Object>) v).get(column) : null;
        Object x = c instanceof Map ? ((Map<String, Object>) c).get("valor") : null;
        return x instanceof Number ? ((Number) x).doubleValue() : null;
    }

    /** The stats that make each kind of item, by the gold they are worth (the kind is the one with the most gold). */
    static final Map<String, List<String>> KINDS = Map.of(
            "dano_fisico", List.of("Attack Damage", "% Critical Rate", "% Attack Speed", "Armor Penetration", "% Armor Penetration", "% Lifesteal"),
            "dano_magico", List.of("Ability Power", "Magic Penetration", "% Magic Penetration"),
            "defesa", List.of("Armor", "Magic Resistance", "Max Health", "% Tenacity", "% Health Regen"));

    /** An item's kind: the group of stats with the most gold among its flat, unconditional lines; "outros" when none. */
    static String kindOf(Model.ItemDef d, Map<String, Double> prices) {
        String best = "outros";
        double most = 0;
        for (String k : List.of("dano_fisico", "dano_magico", "defesa")) {
            double g = 0;
            for (String stat : KINDS.get(k)) {
                g += statGold(d, stat, prices);
            }
            if (g > most) {
                most = g;
                best = k;
            }
        }
        return best;
    }

    /** The gold of one stat's flat, unconditional lines of an item (a range by its middle). */
    static double statGold(Model.ItemDef d, String stat, Map<String, Double> prices) {
        double out = 0;
        for (Model.StatLine l : d.stats) {
            if (stat.equals(l.type) && l.ratio == null && !l.conditional && l.value != null) {
                out += (l.valueMax == null ? l.value : (l.value + l.valueMax) / 2) * prices.getOrDefault(stat, 0.0);
            }
        }
        return out;
    }

    /** A tooltip's lines (player -> value), and its damage by type when asked. */
    @SuppressWarnings("unchecked")
    static void lines(Object tip, Map<String, Double> into, Map<String, Double> types) {
        if (!(tip instanceof Map) || !(((Map<String, Object>) tip).get("linhas") instanceof List)) {
            return;
        }
        for (Object o : (List<Object>) ((Map<String, Object>) tip).get("linhas")) {
            Map<String, Object> line = (Map<String, Object>) o;
            if (line.get("jogador") != null && line.get("valor") instanceof Number) {
                into.merge(String.valueOf(line.get("jogador")), ((Number) line.get("valor")).doubleValue(), Double::sum);
            }
            if (types != null && line.get("dano") instanceof Map) {
                ((Map<String, Object>) line.get("dano")).forEach((k, v) -> {
                    if (v instanceof Number) {
                        types.merge(k, ((Number) v).doubleValue(), Double::sum);
                    }
                });
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parse(Object json) {
        if (json == null) {
            return Map.of();
        }
        try {
            return JSON.readValue(String.valueOf(json), Map.class);
        } catch (IOException e) {
            return Map.of();
        }
    }
}
