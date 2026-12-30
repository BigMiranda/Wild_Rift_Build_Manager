package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.engine.Stats;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The match screen's item detail (the game's ITEM view, with what the app can add): each final item of one player of a
 * real match, its stats at the end of the match (the planner's snapshot with the items read, the player's level by its
 * share of the match's XP), their gold value, and an estimate of what it did in that match from the real numbers the
 * reader took (the damage taken and dealt to champions by type, from the Dados tooltips). Every estimate is EST and
 * says its formula. The game's own ITEM screen line ("Causou 1.020 de Dano Físico") is read apart
 * (tools/leitor/estatisticas.py, kept in the player's `medidas.estatisticas`) and shown beside it, never mixed in.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RealItemValueService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    private final JdbcTemplate jdbc;
    private final PlannerService planner;
    private final RealCalibrationService calibration;
    private final LeagueService league;

    public RealItemValueService(JdbcTemplate jdbc, PlannerService planner, @Lazy RealCalibrationService calibration, @Lazy LeagueService league) {
        this.jdbc = jdbc;
        this.planner = planner;
        this.calibration = calibration;
        this.league = league;
    }

    /** The real damage of one player by type (fisico, magico, verdadeiro), dealt to champions and taken from champions. */
    public static class Damage {
        public Map<String, Double> dealt = new LinkedHashMap<>();
        public Map<String, Double> taken = new LinkedHashMap<>();
        /** The Dados totals (the tooltips list champions only; the totals also count towers, minions and monsters). */
        public Double dealtTotal;
        public Double takenTotal;
        public Double takenBeforeMitigation;
    }

    /** One estimate line: what an item's stat did in the match, in damage, with the formula. */
    public static class Estimate {
        public String stat;
        public String kind;
        public double value;
        public String text;
        public String formula;
    }

    /**
     * The pure part: what an item's flat stats did, given the player's end totals and real damage.
     * <ul>
     * <li>Armor / Magic Resistance: the damage of that type taken would have been {@code T x (100 + A) / (100 + A - a)};
     * the difference is what the item prevented (enemy penetration left out).</li>
     * <li>Max Health: the share of the damage taken that the item's health held ({@code T x h / H}).</li>
     * <li>Attack Damage / Ability Power: at most the item's share of that stat in the damage of its type dealt to
     * champions ({@code D x d / total}); "at most" because not every point of damage scales with the stat.</li>
     * </ul>
     */
    public static List<Estimate> estimate(Map<String, Double> item, Map<String, Double> total, Damage d) {
        List<Estimate> out = new ArrayList<>();
        defense(out, item, total, Stats.ARMOR, d.taken.get("fisico"), "armadura");
        defense(out, item, total, Stats.MAGIC_RESIST, d.taken.get("magico"), "resistencia_magica");
        double h = item.getOrDefault(Stats.MAX_HEALTH, 0.0);
        double hTotal = total.getOrDefault(Stats.MAX_HEALTH, 0.0);
        Double taken = d.takenTotal;
        if (!d.taken.isEmpty()) {
            taken = sum(d.taken);
        }
        if (h > 0 && hTotal > 0 && taken != null && taken > 0) {
            Estimate e = new Estimate();
            e.stat = Stats.MAX_HEALTH;
            e.kind = "vida";
            e.value = taken * h / hTotal;
            e.formula = String.format(java.util.Locale.ROOT, "%.0f × %.0f / %.0f", taken, h, hTotal);
            out.add(e);
        }
        offense(out, item, total, Stats.ATTACK_DAMAGE, d.dealt.get("fisico"), "dano_ataque");
        offense(out, item, total, Stats.ABILITY_POWER, d.dealt.get("magico"), "poder_habilidade");
        return out;
    }

    private static void defense(List<Estimate> out, Map<String, Double> item, Map<String, Double> total, String stat, Double taken, String kind) {
        double a = item.getOrDefault(stat, 0.0);
        double all = total.getOrDefault(stat, 0.0);
        if (a <= 0 || taken == null || taken <= 0) {
            return;
        }
        double without = 100 + all - a;
        Estimate e = new Estimate();
        e.stat = stat;
        e.kind = kind;
        e.value = taken * a / Math.max(1, without);
        e.formula = String.format(java.util.Locale.ROOT, "%.0f × %.0f / (100 + %.0f − %.0f)", taken, a, all, a);
        out.add(e);
    }

    private static void offense(List<Estimate> out, Map<String, Double> item, Map<String, Double> total, String stat, Double dealt, String kind) {
        double a = item.getOrDefault(stat, 0.0);
        double all = total.getOrDefault(stat, 0.0);
        if (a <= 0 || all <= 0 || dealt == null || dealt <= 0) {
            return;
        }
        Estimate e = new Estimate();
        e.stat = stat;
        e.kind = kind;
        e.value = dealt * a / all;
        e.formula = String.format(java.util.Locale.ROOT, "%.0f × %.0f / %.0f", dealt, a, all);
        out.add(e);
    }

    private static double sum(Map<String, Double> m) {
        return m.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    /** The real damage of a player from its stored measures (the Dados tooltips and totals). */
    @SuppressWarnings("unchecked")
    static Damage damageOf(Map<String, Object> medidas) {
        Damage d = new Damage();
        Map<String, Object> tips = (Map<String, Object>) ((Map<String, Object>) medidas.getOrDefault("dicas", Map.of())).getOrDefault("geral", Map.of());
        addLines(d.dealt, tips.get("Dano causado"));
        addLines(d.taken, tips.get("Total de dano sofrido"));
        d.dealtTotal = cell(medidas, "geral", "Dano causado");
        d.takenTotal = cell(medidas, "geral", "Total de dano sofrido");
        d.takenBeforeMitigation = cell(medidas, "dano_sofrido", "Dano pré-mitigação sofrido");
        return d;
    }

    @SuppressWarnings("unchecked")
    private static void addLines(Map<String, Double> into, Object tip) {
        if (!(tip instanceof Map)) {
            return;
        }
        for (Object l : (List<Object>) ((Map<String, Object>) tip).getOrDefault("linhas", List.of())) {
            Map<String, Object> dano = (Map<String, Object>) ((Map<String, Object>) l).get("dano");
            if (dano == null) {
                continue;
            }
            dano.forEach((k, v) -> {
                if (v instanceof Number) {
                    into.merge(k, ((Number) v).doubleValue(), Double::sum);
                }
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static Double cell(Map<String, Object> medidas, String view, String column) {
        Object c = ((Map<String, Object>) medidas.getOrDefault(view, Map.of())).get(column);
        Object v = c instanceof Map ? ((Map<String, Object>) c).get("valor") : null;
        return v instanceof Number ? ((Number) v).doubleValue() : null;
    }

    /** Each final item of a player of a real match, with its end stats, gold value and the estimates. */
    public Map<String, Object> items(long matchId, String key) throws Exception {
        if (key == null || key.length() != 2) {
            throw new IllegalArgumentException("Jogador desconhecido: " + key);
        }
        return items(calibration.match(matchId), matchId, key);
    }

    /**
     * One item over many players of many matches (Partidas › Relatórios, the item's sheet): for each holder ([match id,
     * player key]) the same reading as the match screen's, and their means. The stats' gold against the price says how
     * much of the item the passive must be worth; the damage estimates say what the stats did in those matches.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> across(String name, List<Object[]> holders) throws Exception {
        Map<Long, RealCalibrationService.Ready> ready = new LinkedHashMap<>();
        Map<String, List<Double>> means = new LinkedHashMap<>();
        Map<String, List<Double>> est = new java.util.TreeMap<>();
        List<Map<String, Object>> games = new ArrayList<>();
        List<Object[]> counted = new ArrayList<>();
        List<Object[]> icons = new ArrayList<>();
        List<Double> estimatedSame = new ArrayList<>();
        Object id = null;
        Object cost = null;
        for (Object[] h : holders) {
            long match = ((Number) h[0]).longValue();
            String key = String.valueOf(h[1]);
            RealCalibrationService.Ready r = ready.get(match);
            if (r == null) {
                try {
                    r = calibration.match(match);
                } catch (RuntimeException e) {
                    continue;
                }
                ready.put(match, r);
            }
            Map<String, Object> one;
            try {
                one = items(r, match, key);
            } catch (RuntimeException e) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = (List<Map<String, Object>>) one.get("itens");
            Map<String, Object> row = rows.stream().filter(x -> name.equals(x.get("nome"))).findFirst().orElse(null);
            if (row == null) {
                continue;
            }
            id = row.get("id");
            cost = row.get("custo");
            for (String k : List.of("ouro_status", "eficiencia_ouro", "dano_estimado", "dano_por_mil")) {
                if (row.get(k) instanceof Number) {
                    means.computeIfAbsent(k, x -> new ArrayList<>()).add(((Number) row.get(k)).doubleValue());
                }
            }
            @SuppressWarnings("unchecked")
            List<Estimate> es = (List<Estimate>) row.get("estimativas");
            for (Estimate e : es) {
                est.computeIfAbsent(e.kind, x -> new ArrayList<>()).add(e.value);
            }
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("partida", match);
            g.put("jogador", key);
            g.put("campeao", one.get("campeao"));
            g.put("nivel", one.get("nivel"));
            g.put("eficiencia_ouro", row.get("eficiencia_ouro"));
            g.put("dano_estimado", row.get("dano_estimado"));
            Map<String, Object> entry = countedEntry(match, key, name);
            List<Object> nums = entry != null && entry.get("numeros") instanceof List ? (List<Object>) entry.get("numeros") : null;
            if (entry != null && entry.get("icone") instanceof Number) {
                g.put("icone", entry.get("icone"));
                icons.add(new Object[] {List.of(entry.get("icone")), r.minute});
            }
            if (nums != null) {
                g.put("contou", nums);
                counted.add(new Object[] {nums, r.minute});
                if (row.get("dano_estimado") instanceof Number) {
                    estimatedSame.add(((Number) row.get("dano_estimado")).doubleValue());
                }
            }
            games.add(g);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("item", name);
        out.put("id", id);
        out.put("custo", cost);
        out.put("n", games.size());
        means.forEach((k, v) -> out.put(k, RealMatchReportModel.round(RealMatchReportModel.meanSe(v), 1)));
        Map<String, Object> e = new LinkedHashMap<>();
        est.forEach((k, v) -> {
            double[] ms = RealMatchReportModel.meanSe(v);
            e.put(k, new double[]{Math.round(ms[0]), Math.round(ms[1]), v.size()});
        });
        out.put("estimativas", e);
        // the game's own numbers (the Item tab, tools/leitor/estatisticas.py) beside the estimates, on the matches that have them
        out.put("contou", CountedStats.means(CountedStats.load().of("itens", name), counted, cost instanceof Number ? ((Number) cost).intValue() : null));
        out.put("contou_rotulos", CountedStats.load().of("itens", name));
        // the number over the item's icon (tools/leitor/acumulos.py: Coração de Aço's health gained...)
        CountedStats.Label iconLabel = CountedStats.load().icon(name);
        List<Map<String, Object>> iconMeans = CountedStats.means(iconLabel == null ? List.of() : List.of(iconLabel), icons,
                cost instanceof Number ? ((Number) cost).intValue() : null);
        if (!iconMeans.isEmpty()) {
            out.put("icone", iconMeans.get(0));
        }
        if (!estimatedSame.isEmpty()) {
            out.put("estimado_mesmas", RealMatchReportModel.round(RealMatchReportModel.meanSe(estimatedSame), 1));
        }
        out.put("jogos", games);
        return out;
    }

    /** The Item tab's entry of one item of one player: {nome, numeros, icone (the number over its icon)}; null = none. */
    @SuppressWarnings("unchecked")
    Map<String, Object> countedEntry(long matchId, String key, String name) throws Exception {
        List<String> rows = jdbc.queryForList("SELECT medidas FROM partida_importada_jogador WHERE partida_id = ? AND lado = ? AND n = ?",
                String.class, matchId, key.substring(0, 1), Integer.parseInt(key.substring(1)));
        if (rows.isEmpty() || rows.get(0) == null) {
            return null;
        }
        Map<String, Object> m = JSON.readValue(rows.get(0), new TypeReference<Map<String, Object>>() { });
        Object st = m.get("estatisticas");
        Object items = st instanceof Map ? ((Map<String, Object>) st).get("itens") : null;
        if (!(items instanceof List)) {
            return null;
        }
        for (Object o : (List<Object>) items) {
            if (o instanceof Map && name.equals(((Map<String, Object>) o).get("nome"))) {
                return (Map<String, Object>) o;
            }
        }
        return null;
    }

    private Map<String, Object> items(RealCalibrationService.Ready r, long matchId, String key) throws Exception {
        RealCalibrationService.Player p = r.players.stream().filter(x -> x.key.equals(key)).findFirst().orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("partida", matchId);
        out.put("jogador", key);
        if (p == null || p.champion == null || p.items.isEmpty()) {
            out.put("fora", r.skip != null ? r.skip : "sem campeão ou itens lidos");
            out.put("itens", List.of());
            return out;
        }
        String medidas = jdbc.queryForObject("SELECT medidas FROM partida_importada_jogador WHERE partida_id = ? AND lado = ? AND n = ?",
                String.class, matchId, key.substring(0, 1), Integer.parseInt(key.substring(1)));
        Map<String, List<String>> held = new LinkedHashMap<>();
        r.players.forEach(x -> held.put(x.key, PreMitigation.with(x.itemNames, x.champion)));
        Damage damage = damageOf(medidas == null ? Map.of()
                : PreMitigation.without(JSON.readValue(medidas, new TypeReference<Map<String, Object>>() { }), PreMitigation.holders(held)));

        BuildData.Build b = JSON.convertValue(league.base(p.champion), BuildData.Build.class);
        b.id = null;
        b.runePage = p.page;
        if (!p.spells.isEmpty()) {
            b.spells = new ArrayList<>(p.spells);
        }
        Model.ReferenceData ref = planner.referenceData();
        double xp = RealCalibrationService.XP_PER_MIN * p.xpFactor * r.minute;
        int level = 1;
        for (Map.Entry<Integer, Double> e : ref.xpTable.entrySet()) {
            if (e.getKey() <= 15 && xp + 1e-9 >= e.getValue()) {
                level = Math.max(level, e.getKey());
            }
        }
        Model.MinutePoint end = planner.snapshot(b, p.items, level, r.minute);
        Map<String, Double> prices = planner.priceTable().asMap();

        // the stacks read over an item's icon (Coração de Aço's health): on top of the item and of the total, as in the fights
        Map<String, Double> total = new LinkedHashMap<>(end.total);
        for (RealCalibrationService.Stacked st : p.stacked) {
            if (p.items.contains(st.itemId)) {
                total.merge(st.stat, st.amount, Double::sum);
            }
        }
        out.put("campeao", p.champion);
        out.put("minuto", r.minute);
        out.put("nivel", level);
        out.put("total", total);
        out.put("dano", damage);
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < p.items.size(); i++) {
            long id = p.items.get(i);
            Model.ItemContribution c = end.contributions.stream().filter(x -> !x.rune && !x.implied && x.itemId == id).findFirst().orElse(null);
            Model.ItemDef def = ref.items.get(id);
            Map<String, Double> stats = new LinkedHashMap<>();
            if (c != null) {
                c.flat.forEach((k, v) -> stats.merge(k, v, Double::sum));
                c.passives.forEach((k, v) -> stats.merge(k, v, Double::sum));
            }
            Double stacks = null;
            for (RealCalibrationService.Stacked st : p.stacked) {
                if (st.itemId == id && c != null) {
                    stats.merge(st.stat, st.amount, Double::sum);
                    stacks = st.amount;
                }
            }
            double gold = 0;
            for (Map.Entry<String, Double> e : stats.entrySet()) {
                gold += e.getValue() * prices.getOrDefault(e.getKey(), 0.0);
            }
            List<Estimate> est = estimate(stats, total, damage);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.put("nome", p.itemNames.get(i));
            if (stacks != null) {
                row.put("acumulos", stacks);
            }
            row.put("custo", def == null ? null : def.cost);
            row.put("status", stats);
            row.put("ouro_status", Math.round(gold));
            row.put("eficiencia_ouro", def == null || def.cost <= 0 ? null : Math.round(100.0 * gold / def.cost));
            row.put("estimativas", est);
            double dmg = est.stream().mapToDouble(e -> e.value).sum();
            row.put("dano_estimado", Math.round(dmg));
            row.put("dano_por_mil", def == null || def.cost <= 0 ? null : Math.round(1000.0 * dmg / def.cost));
            items.add(row);
        }
        out.put("itens", items);
        return out;
    }
}
