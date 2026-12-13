package com.ornnplanner.seed;

import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.PassiveText;
import com.ornnplanner.engine.Model.RefScope;
import com.ornnplanner.engine.Model.StatLine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Runes and summoner spells transcribed from the game ({@code seed/runas_<patch>.yml}, {@code seed/feiticos_<patch>.yml}),
 * kept in memory: they are reference data, not edited in the app. A chosen rune becomes an {@link ItemDef} the engine
 * treats as held from the start (no cost, no inventory slot), with its option (enemies nearby, stacks...) applied.
 */
@Component
public class RuneCatalog {

    /** Rune option chosen per build (enemies nearby, stacks...). */
    public static class Option {
        public String name;
        public int min;
        public int max;
        public int defaultValue;
        /**
         * The option changes with the match's minute (Inabalável: enemies nearby): default steps {start, value}, each
         * until the next; the build may give its own. Null = one value for the whole match.
         */
        public List<Step> periods;
        /**
         * Each step also carries seconds between one count and the next (Arcanista do Axioma: takedowns after each
         * ultimate, so many seconds apart): the field's name and its default. Null = steps of the value only.
         */
        public String gapName;
        public Double gapDefault;
    }

    /** From a game minute on (until the next step), an option's value. */
    public static class Step {
        public double start;
        public int value;
        /** Seconds between one count and the next (options with {@code gapName}); null = the option's default. */
        public Double gap;
    }

    /**
     * Rune that grows with the player's actions over the match: the build gives a rate (activations / stacks per
     * minute), like gold/min and XP/min. Each one is worth {@code perStack} of {@code stat}, up to {@code maxStacks}
     * (null = no limit); {@code bonusRatio} of {@code bonusRef} is added once {@code bonusStacks} are reached. Without a
     * stat the stacks only count in the fights ({@code fight} says what they add there: Colheita Sombria's souls).
     */
    public static class Rate {
        public String name;
        public String stat;
        public double perStack;
        public Integer maxStacks;
        /** The stacks' line counts only with the rune's conditional effects on (Húbris: 30s after a kill). */
        public boolean conditional;
        /** What each stack adds in the fights, for a rune whose stacks give no stat (e.g. "Dano da Colheita Sombria"). */
        public String fight;
        /** Name of the matching value in the game's end-of-match rune report (to convert from it). */
        public String report;
        public Integer bonusStacks;
        public Double bonusRatio;
        public String bonusRef;
        transient RefScope bonusScope;
    }

    public static class Rune {
        public String name;
        /** Tree of the rune; null for keystones (any keystone goes with any tree). */
        public String tree;
        /** 0 = keystone, 1..3 = row of its tree. */
        public int row;
        public String tags;
        public String text;
        public String marker;
        public String icon;
        public String iconGrey;
        public Option option;
        /** Some of its effects only count in some situations (the build can switch them off). */
        public boolean hasConditional;
        /** Its effects enter the stat calculation. */
        public boolean modeled;
        /** Scales without limit: the build gives a rate per minute. */
        public Rate rate;
        /** Earns gold: the build gives how much and when. */
        public boolean extraGold;
        /**
         * Rodada 28: the window this keystone opens for a game plan: troca (a trade resource, the plan "trocar e recuar"
         * waits for it) or cutucada (a poke resource, "cutucar na janela"); null = none.
         */
        public String window;
        transient List<Map<String, Object>> statusRaw = new ArrayList<>();
        transient List<Map<String, Object>> effectsRaw = new ArrayList<>();
    }

    public static class Tree {
        public String name;
        public String summary;
        public String icon;
        public String iconGrey;
    }

    public static class Spell {
        public String name;
        public String icon;
        public String maps;
        public Integer cooldown;
        public String text;
    }

    public static class CatalogDto {
        public String patch;
        public List<Tree> trees = new ArrayList<>();
        public List<Rune> keystones = new ArrayList<>();
        public List<Rune> runes = new ArrayList<>();
        public List<Spell> spells = new ArrayList<>();
    }

    private final CatalogDto dto = new CatalogDto();
    private final Map<String, Rune> byName = new LinkedHashMap<>();
    private final Map<String, String> statCodes = new HashMap<>();

    @SuppressWarnings("unchecked")
    public RuneCatalog(@Value("${planner.seed.runes:classpath:seed/runas_7_3h.yml}") Resource runesFile,
                       @Value("${planner.seed.spells:classpath:seed/feiticos_7_3h.yml}") Resource spellsFile,
                       @Value("${planner.seed.prices}") Resource pricesFile) {
        Map<String, Map<String, Object>> prices = read(pricesFile);
        prices.forEach((code, v) -> {
            if (v.get("loja") != null) {
                statCodes.put(String.valueOf(v.get("loja")), code);
            }
        });

        Map<String, Object> root = read(runesFile);
        dto.patch = String.valueOf(root.get("patch"));
        ((Map<String, Map<String, Object>>) root.get("arvores")).forEach((name, v) -> {
            Tree t = new Tree();
            t.name = name;
            t.summary = str(v.get("resumo"));
            t.icon = str(v.get("icone"));
            t.iconGrey = grey(t.icon);
            dto.trees.add(t);
        });
        ((Map<String, Map<String, Object>>) root.get("fundamentais")).forEach((name, v) ->
                dto.keystones.add(rune(name, null, 0, v)));
        ((Map<String, Map<String, Object>>) root.get("runas")).forEach((name, v) ->
                dto.runes.add(rune(name, str(v.get("arvore")), ((Number) v.get("linha")).intValue(), v)));

        Map<String, Object> spells = read(spellsFile);
        ((Map<String, Map<String, Object>>) spells.get("feiticos")).forEach((name, v) -> {
            Spell s = new Spell();
            s.name = name;
            s.icon = str(v.get("icone"));
            s.maps = str(v.get("mapas"));
            s.cooldown = v.get("recarga") == null ? null : ((Number) v.get("recarga")).intValue();
            s.text = str(v.get("texto"));
            dto.spells.add(s);
        });
    }

    @SuppressWarnings("unchecked")
    private Rune rune(String name, String tree, int row, Map<String, Object> v) {
        Rune r = new Rune();
        r.name = name;
        r.tree = tree;
        r.row = row;
        r.tags = str(v.get("tags"));
        r.window = v.get("janela") == null ? null : str(v.get("janela"));
        r.text = str(v.get("texto"));
        r.marker = str(v.get("marcador"));
        r.icon = slug(name) + ".png";
        r.iconGrey = grey(r.icon);
        Map<String, Object> o = (Map<String, Object>) v.get("opcao");
        if (o != null) {
            r.option = new Option();
            r.option.name = str(o.get("nome"));
            r.option.min = ((Number) o.get("min")).intValue();
            r.option.max = ((Number) o.get("max")).intValue();
            r.option.defaultValue = ((Number) o.get("padrao")).intValue();
            Map<String, Object> gap = (Map<String, Object>) o.get("intervalo");
            if (gap != null) {
                r.option.gapName = str(gap.get("nome"));
                r.option.gapDefault = num(gap.get("padrao"));
            }
            List<Map<String, Object>> steps = (List<Map<String, Object>>) o.get("por_tempo");
            if (steps != null) {
                r.option.periods = new ArrayList<>();
                for (Map<String, Object> s : steps) {
                    Step p = new Step();
                    p.start = num(s.get("inicio"));
                    p.value = ((Number) s.get("valor")).intValue();
                    p.gap = s.get("intervalo") == null ? null : num(s.get("intervalo"));
                    r.option.periods.add(p);
                }
            }
        }
        r.statusRaw = (List<Map<String, Object>>) v.getOrDefault("status", List.of());
        r.effectsRaw = (List<Map<String, Object>>) v.getOrDefault("efeitos", List.of());
        Map<String, Object> rate = (Map<String, Object>) v.get("por_minuto");
        if (rate != null) {
            r.rate = new Rate();
            r.rate.name = str(rate.get("nome"));
            r.rate.stat = rate.get("tipo") == null ? null : code(str(rate.get("tipo")));
            r.rate.perStack = num(rate.get("valor"));
            r.rate.report = str(rate.get("relatorio"));
            r.rate.maxStacks = rate.get("maximo") == null ? null : ((Number) rate.get("maximo")).intValue();
            r.rate.conditional = Boolean.TRUE.equals(rate.get("condicional"));
            r.rate.fight = str(rate.get("luta"));
            Map<String, Object> bonus = (Map<String, Object>) rate.get("bonus");
            if (bonus != null) {
                r.rate.bonusStacks = ((Number) bonus.get("acumulos")).intValue();
                r.rate.bonusRatio = num(bonus.get("ratio"));
                r.rate.bonusRef = code(str(bonus.get("ref")));
                r.rate.bonusScope = "bonus".equals(bonus.get("escopo")) ? RefScope.BONUS : RefScope.TOTAL;
            }
        }
        r.extraGold = Boolean.TRUE.equals(v.get("ouro_extra"));
        r.modeled = !r.statusRaw.isEmpty() || !r.effectsRaw.isEmpty() || r.rate != null || r.extraGold;
        r.hasConditional = r.effectsRaw.stream().anyMatch(e -> Boolean.TRUE.equals(e.get("condicional")))
                || r.rate != null && r.rate.conditional;
        byName.put(name, r);
        return r;
    }

    public CatalogDto catalog() {
        return dto;
    }

    public Optional<Rune> find(String name) {
        return Optional.ofNullable(byName.get(name));
    }

    /**
     * The rune as an engine item: its stats and effects with the option applied ({@code valor + valor_por_opcao x opcao},
     * {@code ratio + ratio_por_opcao x opcao}; lines with {@code opcao_min} only count from that option on).
     */
    public Optional<ItemDef> toItem(String name, Integer option, long id) {
        return toItem(name, option, id, null);
    }

    /**
     * Same, plus the activation / stack rate of a rune that scales without limit, in periods ({start minute,
     * activations per minute}, each until the next one): a line growing by {@code activations x perStack}, and its bonus
     * from the minute the stacks are reached.
     */
    public Optional<ItemDef> toItem(String name, Integer option, long id, List<double[]> periods) {
        return toItem(name, option, id, periods, null);
    }

    /**
     * Same, plus the option by the match's minute ({start minute, value}, each until the next) for a rune whose option
     * changes over the match: the build's steps, else the rune's default ones when no fixed option is given.
     */
    public Optional<ItemDef> toItem(String name, Integer option, long id, List<double[]> periods, List<double[]> optionSteps) {
        return toItem(name, option, id, periods, optionSteps, false);
    }

    /**
     * Same, for a ranged champion when {@code ranged}: lines with {@code valor_distancia} (and {@code
     * valor_distancia_nv15}) take those values instead (Ímpeto Gradual: 40–60% speed melee, 20–35% ranged).
     */
    public Optional<ItemDef> toItem(String name, Integer option, long id, List<double[]> periods, List<double[]> optionSteps,
                                    boolean ranged) {
        Rune r = byName.get(name);
        if (r == null) {
            return Optional.empty();
        }
        int opt = option != null ? option : r.option != null ? r.option.defaultValue : 0;
        if (r.option != null) {
            opt = Math.max(r.option.min, Math.min(r.option.max, opt));
        }
        List<double[]> optSteps = optionSteps(r, option, optionSteps);
        ItemDef item = new ItemDef();
        item.id = id;
        item.name = r.name;
        item.section = "runa";
        item.category = "Runa";
        item.passives.add(new PassiveText(r.name, r.text));
        for (Map<String, Object> s : r.statusRaw) {
            item.stats.add(StatLine.flat(code(str(s.get("tipo"))), num(s.get("valor"))));
        }
        for (Map<String, Object> e : r.effectsRaw) {
            if (e.get("opcao_min") != null && opt < ((Number) e.get("opcao_min")).intValue()) {
                continue;
            }
            StatLine l = new StatLine();
            l.type = code(str(e.get("tipo")));
            l.passive = e.get("passiva") != null ? str(e.get("passiva")) : r.name;
            l.conditional = Boolean.TRUE.equals(e.get("condicional"));
            if (e.get("nivel_min") != null) {
                l.minLevel = ((Number) e.get("nivel_min")).intValue();
            }
            Map<String, Object> steps = (Map<String, Object>) e.get("por_tempo");
            if (e.get("corte_por_participacao") != null) {
                // a cut of the ultimate's cooldown left per takedown: the engine turns the option's steps (takedowns
                // after each ultimate, seconds apart) into a % of the ultimate's cooldown at each moment
                l.takedownCut = num(e.get("corte_por_participacao"));
                l.takedownSteps = new ArrayList<>();
                double gap = r.option != null && r.option.gapDefault != null ? r.option.gapDefault : 0;
                if (optSteps != null) {
                    for (double[] s : optSteps) {
                        l.takedownSteps.add(new double[] {s[0], s[1], s.length > 2 && !Double.isNaN(s[2]) ? s[2] : gap});
                    }
                } else {
                    l.takedownSteps.add(new double[] {0, opt, gap});
                }
            } else if (steps != null) {
                l.value = 0.0;
                l.stepStart = num(steps.get("inicio"));
                l.stepEvery = num(steps.get("a_cada"));
                l.stepValues = new ArrayList<>();
                for (Object x : (List<Object>) steps.get("valores")) {
                    l.stepValues.add(num(x));
                }
            } else if (e.get("ratio") != null) {
                l.ratio = num(e.get("ratio")) + orZero(e.get("ratio_por_opcao")) * opt;
                if (optSteps != null && e.get("ratio_por_opcao") != null) {
                    l.ratioSteps = new ArrayList<>();
                    for (double[] s : optSteps) {
                        l.ratioSteps.add(new double[] {s[0], num(e.get("ratio")) + num(e.get("ratio_por_opcao")) * s[1]});
                    }
                }
                l.refType = code(str(e.get("ref")));
                l.refScope = "bonus".equals(e.get("escopo")) ? RefScope.BONUS
                        : "base".equals(e.get("escopo")) ? RefScope.BASE : RefScope.TOTAL;
                l.refFinal = "final".equals(e.get("escopo"));
            } else {
                boolean far = ranged && e.get("valor_distancia") != null;
                double base = num(e.get(far ? "valor_distancia" : "valor"));
                double per = orZero(e.get("valor_por_opcao"));
                l.value = base + per * opt;
                Object top = e.get(far ? "valor_distancia_nv15" : "valor_nv15");
                if (top != null) {
                    l.valueMax = num(top) + per * opt;
                }
            }
            item.stats.add(l);
        }
        List<double[]> stacks = new ArrayList<>();
        if (periods != null) {
            for (double[] p : periods) {
                if (p != null && p.length >= 2 && p[0] >= 0 && p[1] >= 0) {
                    stacks.add(new double[] {p[0], p[1]});
                }
            }
            stacks.sort(java.util.Comparator.comparingDouble(p -> p[0]));
        }
        if (r.rate != null && r.rate.stat != null && stacks.stream().anyMatch(p -> p[1] > 0)) {
            StatLine l = new StatLine();
            l.type = r.rate.stat;
            l.passive = r.name;
            l.value = 0.0;
            l.conditional = r.rate.conditional;
            l.perMinute = new ArrayList<>();
            for (double[] p : stacks) {
                l.perMinute.add(new double[] {p[0], p[1] * r.rate.perStack});
            }
            if (r.rate.maxStacks != null) {
                l.perMinuteMax = r.rate.maxStacks * r.rate.perStack;
            }
            item.stats.add(l);
            Double reached = r.rate.bonusStacks == null ? null : StatLine.minuteReaching(stacks, r.rate.bonusStacks);
            if (reached != null) {
                StatLine b = StatLine.percent(r.rate.stat, r.name, r.rate.bonusRatio, r.rate.bonusRef, r.rate.bonusScope);
                b.minMinute = reached;
                item.stats.add(b);
            }
        }
        return Optional.of(item);
    }

    /** The option's steps by minute, sorted: the build's, else (no fixed option given) the rune's defaults; null = fixed. */
    private static List<double[]> optionSteps(Rune r, Integer option, List<double[]> given) {
        if (r.option == null) {
            return null;
        }
        List<double[]> out = new ArrayList<>();
        if (given != null && !given.isEmpty()) {
            for (double[] s : given) {
                if (s != null && s.length >= 2 && s[0] >= 0) {
                    out.add(new double[] {s[0], Math.max(r.option.min, Math.min(r.option.max, Math.round(s[1]))),
                            s.length > 2 ? s[2] : Double.NaN});
                }
            }
        } else if (option == null && r.option.periods != null) {
            for (Step s : r.option.periods) {
                out.add(new double[] {s.start, s.value, s.gap == null ? Double.NaN : s.gap});
            }
        }
        if (out.isEmpty()) {
            return null;
        }
        out.sort(java.util.Comparator.comparingDouble(s -> s[0]));
        return out;
    }

    /**
     * Stacks a rune has gathered at a minute from the build's periods ({start minute, stacks per minute}), within its
     * limit: what its fight effect reads (Colheita Sombria's souls, Cometa Arcano's hits, Húbris' kills). 0 without a rate.
     */
    public double stacksAt(String name, List<double[]> periods, double minute) {
        Rune r = byName.get(name);
        if (r == null || r.rate == null || periods == null || periods.isEmpty()) {
            return 0;
        }
        List<double[]> sorted = new ArrayList<>();
        for (double[] p : periods) {
            if (p != null && p.length >= 2 && p[0] >= 0 && p[1] >= 0) {
                sorted.add(new double[] {p[0], p[1]});
            }
        }
        sorted.sort(java.util.Comparator.comparingDouble(p -> p[0]));
        double total = StatLine.accumulated(sorted, minute);
        return r.rate.maxStacks == null ? total : Math.min(r.rate.maxStacks, total);
    }

    /** The stat codes a rune's conditional lines give (its effects and its conditional stack rate). */
    public java.util.Set<String> conditionalStats(String name) {
        Rune r = byName.get(name);
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (r == null) {
            return out;
        }
        for (Map<String, Object> e : r.effectsRaw) {
            if (Boolean.TRUE.equals(e.get("condicional"))) {
                out.add(code(str(e.get("tipo"))));
            }
        }
        if (r.rate != null && r.rate.conditional && r.rate.stat != null) {
            out.add(r.rate.stat);
        }
        return out;
    }

    private String code(String shopName) {
        return statCodes.getOrDefault(shopName, shopName);
    }

    static String slug(String name) {
        String s = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "").toLowerCase();
        return s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    private static String grey(String icon) {
        return icon == null ? null : icon.replace(".png", "-cinza.png");
    }

    private static double orZero(Object o) {
        return o == null ? 0 : num(o);
    }

    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : Double.parseDouble(String.valueOf(o));
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static <T> T read(Resource r) {
        try (InputStream in = r.getInputStream()) {
            return new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + r, e);
        }
    }
}
