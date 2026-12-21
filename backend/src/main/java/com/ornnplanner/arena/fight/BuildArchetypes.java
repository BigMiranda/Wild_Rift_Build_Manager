package com.ornnplanner.arena.fight;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.engine.Model.ItemContribution;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.MinutePoint;
import com.ornnplanner.engine.Model.PassivePart;
import com.ornnplanner.engine.Model.StatLine;
import com.ornnplanner.engine.Stats;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The archetype of a build at a minute: what its items' gold went to, by families of stats, plus the kinds of fight
 * effects it holds. Every threshold lives in {@code classificacao_<patch>.yml}; no rule names an item.
 */
@Service
public class BuildArchetypes {

    /** An archetype: its key and name, the family of the tank's stats when it has one, and the shares it was read from. */
    public static class Archetype {
        public String key;
        public String name;
        public String detail;
        public Map<String, Double> shares = new LinkedHashMap<>();
        public Map<String, Integer> effects = new LinkedHashMap<>();
    }

    private final FighterBuilder combat;
    private final PlannerService planner;
    private final CombatCatalog catalog;
    private final Map<String, List<String>> families = new LinkedHashMap<>();
    private final Map<String, List<String>> effectGroups = new LinkedHashMap<>();
    private final List<Map<String, Object>> rules;
    private double requestPenalty = 100;

    @SuppressWarnings("unchecked")
    public BuildArchetypes(FighterBuilder combat, PlannerService planner, CombatCatalog catalog,
                           @Value("${planner.seed.classification:classpath:seed/classificacao_7_3d.yml}") Resource file) {
        this.combat = combat;
        this.planner = planner;
        this.catalog = catalog;
        try (InputStream in = file.getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            ((Map<String, List<String>>) root.get("familias")).forEach((k, v) -> families.put(k, new ArrayList<>(v)));
            ((Map<String, List<String>>) root.get("efeitos")).forEach((k, v) -> effectGroups.put(k, new ArrayList<>(v)));
            rules = (List<Map<String, Object>>) root.get("arquetipos");
            Object p = root.get("penalidade_arquetipo_pedido");
            if (p instanceof Number) {
                requestPenalty = ((Number) p).doubleValue();
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
    }

    /** The build at a minute (null = its end of match, else its last purchase). */
    public Archetype of(BuildData.Build build, Double minute) {
        FighterBuilder.Combatant c = new FighterBuilder.Combatant();
        c.build = build;
        c.minute = minute;
        MinutePoint p = combat.plannerPoint(c);
        Map<String, Double> gold = new LinkedHashMap<>();
        Map<String, Double> byStat = new LinkedHashMap<>();
        Map<String, Double> prices = planner.referenceData().statPrices;
        Set<String> seen = new LinkedHashSet<>();
        Map<String, Integer> effects = new LinkedHashMap<>();
        effectGroups.keySet().forEach(g -> effects.put(g, 0));
        for (ItemContribution ic : p.contributions) {
            if (ic.rune) {
                continue;
            }
            ic.flat.forEach((stat, v) -> add(stat, v, prices, gold, byStat));
            for (PassivePart part : ic.passiveParts) {
                add(part.stat, part.amount, prices, gold, byStat);
            }
            if (seen.add(ic.itemName)) {
                count(ic.itemName, planner.referenceData().items.get(ic.itemId), effects);
            }
        }
        double all = gold.values().stream().mapToDouble(Double::doubleValue).sum();
        Archetype out = new Archetype();
        families.keySet().forEach(f -> out.shares.put(f, all > 0 ? gold.getOrDefault(f, 0.0) / all : 0));
        out.effects = effects;
        for (Map<String, Object> r : rules) {
            if (passes(r, out)) {
                out.key = String.valueOf(r.get("chave"));
                out.name = String.valueOf(r.get("nome"));
                if (r.get("detalhe") != null) {
                    out.detail = detail(byStat, prices);
                }
                break;
            }
        }
        return out;
    }

    /** Counts an item in each group it passes a test of. */
    private void count(String name, ItemDef item, Map<String, Integer> effects) {
        List<Map<String, Object>> fight = catalog.effects(name);
        effectGroups.forEach((group, tests) -> {
            if (tests.stream().anyMatch(t -> matches(t, item, fight))) {
                effects.merge(group, 1, Integer::sum);
            }
        });
    }

    /** One test of an item (the header of {@code efeitos} in the seed lists them): its fight effects, stats or shop tab. */
    private static boolean matches(String test, ItemDef item, List<Map<String, Object>> fight) {
        int cut = test.indexOf(' ');
        String kind = cut < 0 ? test : test.substring(0, cut);
        String rest = cut < 0 ? "" : test.substring(cut + 1).trim();
        switch (kind) {
            case "mana_cresce":
                return item != null && item.stats.stream().anyMatch(l -> rest.equals(l.type))
                        && item.stats.stream().anyMatch(l -> Stats.MAX_MANA.equals(l.refType)
                                || Stats.MAX_MANA.equals(l.type) && l.conditional);
            case "so_aba":
                return finished(item) && List.of(rest).equals(item.tabs);
            case "status":
                return finished(item) && item.stats.stream().anyMatch(l -> rest.equals(l.type));
            default:
                boolean with = rest.startsWith("com ");
                String field = rest.isEmpty() ? null : rest.substring(4);
                return fight.stream().anyMatch(e -> kind.equals(String.valueOf(e.get("tipo")))
                        && (field == null || e.containsKey(field) == with));
        }
    }

    /** A finished item (or an evolution), not a component nor a starter. */
    private static boolean finished(ItemDef item) {
        return item != null && ("aprimorado".equals(item.section) || "evolucao".equals(item.section));
    }

    private void add(String stat, double value, Map<String, Double> prices, Map<String, Double> gold, Map<String, Double> byStat) {
        double price = prices.getOrDefault(stat, 0.0);
        if (value <= 0 || price <= 0) {
            return;
        }
        byStat.merge(stat, value * price, Double::sum);
        families.forEach((family, stats) -> {
            if (stats.contains(stat)) {
                gold.merge(family, value * price, Double::sum);
            }
        });
    }

    /** Points per unit of distance a build loses when an archetype is asked for (the Discovery's ranking). */
    public double requestPenalty() {
        return requestPenalty;
    }

    /** The archetypes in rule order: key -> name (the first rule that passes is a build's). */
    public Map<String, String> names() {
        Map<String, String> out = new LinkedHashMap<>();
        rules.forEach(r -> out.put(String.valueOf(r.get("chave")), String.valueOf(r.get("nome"))));
        return out;
    }

    /**
     * The archetype of a set of shop items alone (no build, no level): their flat stats at level 1 (the middle of a
     * range) by gold, and their fight effects. The Atlas's guide reads its assembled builds with it.
     */
    public Archetype ofItems(List<ItemDef> items) {
        Map<String, Double> gold = new LinkedHashMap<>();
        Map<String, Double> byStat = new LinkedHashMap<>();
        Map<String, Double> prices = planner.referenceData().statPrices;
        Map<String, Integer> effects = new LinkedHashMap<>();
        effectGroups.keySet().forEach(g -> effects.put(g, 0));
        Set<String> seen = new LinkedHashSet<>();
        for (ItemDef it : items) {
            if (it == null || !seen.add(it.name)) {
                continue;
            }
            for (StatLine l : it.stats) {
                if (l.ratio == null && !l.conditional && l.value != null) {
                    add(l.type, l.valueMax == null ? l.value : (l.value + l.valueMax) / 2, prices, gold, byStat);
                }
            }
            count(it.name, it, effects);
        }
        double all = gold.values().stream().mapToDouble(Double::doubleValue).sum();
        Archetype out = new Archetype();
        families.keySet().forEach(f -> out.shares.put(f, all > 0 ? gold.getOrDefault(f, 0.0) / all : 0));
        out.effects = effects;
        for (Map<String, Object> r : rules) {
            if (passes(r, out)) {
                out.key = String.valueOf(r.get("chave"));
                out.name = String.valueOf(r.get("nome"));
                break;
            }
        }
        return out;
    }

    /**
     * How far a build is from an archetype (0 = it is that archetype): what each of the target rule's conditions still
     * misses, as a part of its threshold, plus how deep the build is inside each rule ahead of it (a rule that passes
     * first wins, so a tank's build is no fighter). With several rules, the nearest one. An unknown key is 0.
     */
    public double distance(Archetype a, String target) {
        if (a == null) {
            return 0;
        }
        double best = Double.MAX_VALUE;
        double ahead = 0;
        for (Map<String, Object> r : rules) {
            if (target != null && target.equals(String.valueOf(r.get("chave")))) {
                double d = ahead;
                for (Object c : conditions(r)) {
                    d += miss(String.valueOf(c), a);
                }
                best = Math.min(best, d);
            } else if (passes(r, a)) {
                double inside = Double.MAX_VALUE;
                for (Object c : conditions(r)) {
                    inside = Math.min(inside, inside(String.valueOf(c), a));
                }
                ahead += inside == Double.MAX_VALUE ? 1 : 0.05 + inside;
            }
        }
        return best == Double.MAX_VALUE ? 0 : best;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> conditions(Map<String, Object> rule) {
        return (List<Object>) rule.getOrDefault("se", List.of());
    }

    private static boolean isCount(String key) {
        return key.startsWith("efeito.");
    }

    /** A side of a condition: a number, a group's count or a family's share. */
    private static double side(String key, Archetype a) {
        if (isCount(key)) {
            return a.effects.getOrDefault(key.substring(7), 0);
        }
        return Character.isDigit(key.charAt(0)) ? Double.parseDouble(key) : a.shares.getOrDefault(key, 0.0);
    }

    /** The size a gap of a condition is read against: its threshold (one item at least, for a count). */
    private static double scale(String key, double threshold) {
        return Math.max(Math.abs(threshold), isCount(key) ? 1 : 0.05);
    }

    /** What a condition misses, as a part of its threshold (0 when it passes; a strict count misses one item more). */
    private static double miss(String cond, Archetype a) {
        String[] x = cond.trim().split("\\s+");
        double l = side(x[0], a);
        double r = side(x[2], a);
        double step = isCount(x[0]) && x[1].length() == 1 ? 1 : 0;
        return Math.max(0, (x[1].startsWith(">") ? r - l : l - r) + step) / scale(x[0], r);
    }

    /** How far a passing condition is past its threshold, as a part of it. */
    private static double inside(String cond, Archetype a) {
        String[] x = cond.trim().split("\\s+");
        double l = side(x[0], a);
        double r = side(x[2], a);
        return (x[1].startsWith(">") ? l - r : r - l) / scale(x[0], r);
    }

    /** What a tank's gold went to most: armor, magic resist or health. */
    private static String detail(Map<String, Double> byStat, Map<String, Double> prices) {
        double armor = byStat.getOrDefault(Stats.ARMOR, 0.0);
        double mr = byStat.getOrDefault(Stats.MAGIC_RESIST, 0.0);
        double hp = byStat.getOrDefault(Stats.MAX_HEALTH, 0.0);
        return hp >= armor && hp >= mr ? "Vida" : armor >= mr ? "Armadura" : "RM";
    }

    private static boolean passes(Map<String, Object> rule, Archetype a) {
        for (Object c : conditions(rule)) {
            String[] x = String.valueOf(c).trim().split("\\s+");
            double left = side(x[0], a);
            double right = side(x[2], a);
            boolean ok = ">=".equals(x[1]) ? left >= right : ">".equals(x[1]) ? left > right : "<".equals(x[1]) ? left < right : left <= right;
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
