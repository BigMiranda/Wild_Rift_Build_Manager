package com.ornnplanner.arena.purpose;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 22, part 1: a build's purpose (what it tries to do), apart from its archetype (what stats it is made of). Pure:
 * the seed ({@code propositos_<patch>.yml}) says which purposes exist, what each needs and who has it, by the numbers of
 * a champion's profile; the coherence of a purchase order with a purpose is each item's efficiency for it (the gold of
 * its stats and effects in the groups the purpose needs, as much as the champion converts them) over the shop's best,
 * the first two items and the boots weighing more. No rule names a champion or an item.
 */
public final class PurposeModel {

    /** A champion as the purposes read it: the profile's classes and numbers. */
    public static class Champion {
        public String name;
        public List<String> classes = new ArrayList<>();
        public List<String> subclasses = new ArrayList<>();
        public List<String> lanes = new ArrayList<>();
        public List<String> roles = new ArrayList<>();
        /** ataques, fisico, magico, explosao, alcance, mobilidade, controle, sustento, vida15, armadura15, rm15. */
        public Map<String, Double> numbers = new LinkedHashMap<>();

        double n(String k) {
            return numbers.getOrDefault(k, 0.0);
        }
    }

    /** An item as the purposes read it. */
    public static class Item {
        public long id;
        public String name;
        public int cost;
        public boolean boots;
        public boolean finished;
        /** Stat code (precos_status.yml) to amount. */
        public Map<String, Double> stats = new LinkedHashMap<>();
        /** Combat effect types (combate_<patch>.yml). */
        public List<String> effects = new ArrayList<>();
    }

    /** A purpose a champion has, and why. */
    public static class Fit {
        public String key;
        public String name;
        public String nameEn;
        /** regra | arquetipo | descoberto */
        public List<String> sources = new ArrayList<>();
        public double pace = 1;
        public Map<String, Double> victory = new LinkedHashMap<>();
    }

    /** One item of an order read against a purpose. */
    public static class ItemReading {
        public long id;
        public String name;
        /** primeiro | segundo | bota | resto */
        public String position;
        public double value;
        public double raw;
        public double efficiency;
        /** 0..1 against the shop's best for this champion and purpose (after the penalty). */
        public double share;
        /** The part of its raw gold in the purpose's response groups. */
        public double responseShare;
        public boolean response;
        /** Gold it adds to the other items and runes (the "swap and recalculate" of Rodada 8), when measured. */
        public Double synergy;
        /** Gold of its stats per group (as the champion converts them), for the detail. */
        public Map<String, Double> groups = new LinkedHashMap<>();
        public List<String> notes = new ArrayList<>();
    }

    /** A build's coherence with a purpose. */
    public static class Coherence {
        public String purpose;
        public String purposeName;
        public double score;
        public boolean coherent;
        public List<ItemReading> items = new ArrayList<>();
        public List<String> flags = new ArrayList<>();
    }

    private final Map<String, Object> seed;

    /** The seed (propositos_<patch>.yml). */
    public Map<String, Object> seed() {
        return seed;
    }
    private final Map<String, Map<String, Object>> purposes;
    private final Map<String, String> groupOf;
    private final Map<String, String> conversion;
    private final Map<String, String> effectGroup;

    @SuppressWarnings("unchecked")
    public PurposeModel(Map<String, Object> seed) {
        this.seed = seed;
        this.purposes = new LinkedHashMap<>((Map<String, Map<String, Object>>) seed.getOrDefault("propositos", Map.of()));
        this.groupOf = strings((Map<String, Object>) seed.getOrDefault("grupos", Map.of()));
        this.conversion = strings((Map<String, Object>) seed.getOrDefault("conversao", Map.of()));
        this.effectGroup = strings((Map<String, Object>) seed.getOrDefault("efeitos", Map.of()));
    }

    private static Map<String, String> strings(Map<String, Object> m) {
        Map<String, String> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, String.valueOf(v)));
        return out;
    }

    public Set<String> keys() {
        return purposes.keySet();
    }

    public double threshold() {
        return num(seed.get("limiar"), 55);
    }

    public double margin() {
        return num(seed.get("margem"), 5);
    }

    /** The share of the search's children spent on natural (coherent) kits. */
    public double naturalShare() {
        return num(seed.get("naturais"), 0.8);
    }

    /** How much a science build must beat the best natural one by. */
    public double scienceMargin() {
        return num(seed.get("margem_ciencia"), 5);
    }

    public String name(String purpose) {
        Map<String, Object> p = purposes.get(purpose);
        return p == null ? purpose : String.valueOf(p.getOrDefault("nome", purpose));
    }

    /** The purpose an archetype suggests (null = none). */
    @SuppressWarnings("unchecked")
    public String ofArchetype(String archetype) {
        Object v = ((Map<String, Object>) seed.getOrDefault("arquetipos", Map.of())).get(archetype);
        return v == null ? null : String.valueOf(v);
    }

    // ------------------------------------------------------------------ who has which purpose

    /**
     * The purposes of a champion: by the seed's rules on its profile, by the archetypes of its builds (saved, meta,
     * guides) and by the purposes the data found it in (Rodada 21.b), in the seed's order.
     */
    @SuppressWarnings("unchecked")
    public List<Fit> purposesOf(Champion c, Collection<String> buildArchetypes, Collection<String> discovered) {
        Map<String, Fit> out = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> e : purposes.entrySet()) {
            for (Object block : (List<Object>) e.getValue().getOrDefault("campeoes", List.of())) {
                if (passes(c, (Map<String, Object>) block)) {
                    fit(out, e.getKey()).sources.add("regra");
                    break;
                }
            }
        }
        for (String a : buildArchetypes == null ? List.<String>of() : buildArchetypes) {
            String p = ofArchetype(a);
            if (p != null && purposes.containsKey(p) && !fit(out, p).sources.contains("arquetipo")) {
                out.get(p).sources.add("arquetipo");
            }
        }
        for (String p : discovered == null ? List.<String>of() : discovered) {
            if (purposes.containsKey(p) && !fit(out, p).sources.contains("descoberto")) {
                out.get(p).sources.add("descoberto");
            }
        }
        List<Fit> list = new ArrayList<>(out.values());
        List<String> order = new ArrayList<>(purposes.keySet());
        list.sort(Comparator.comparingInt((Fit f) -> -f.sources.size()).thenComparingInt(f -> order.indexOf(f.key)));
        return list;
    }

    @SuppressWarnings("unchecked")
    private Fit fit(Map<String, Fit> out, String key) {
        return out.computeIfAbsent(key, k -> {
            Map<String, Object> p = purposes.get(k);
            Fit f = new Fit();
            f.key = k;
            f.name = String.valueOf(p.getOrDefault("nome", k));
            f.nameEn = String.valueOf(p.getOrDefault("nome_en", f.name));
            f.pace = num(p.get("ritmo"), 1);
            ((Map<String, Object>) p.getOrDefault("vitoria", Map.of())).forEach((m, w) -> f.victory.put(m, num(w, 0)));
            return f;
        });
    }

    @SuppressWarnings("unchecked")
    static boolean passes(Champion c, Map<String, Object> block) {
        if (block.containsKey("classes") && !any(c.classes, (List<Object>) block.get("classes"))) {
            return false;
        }
        if (block.containsKey("subclasses") && !any(c.subclasses, (List<Object>) block.get("subclasses"))) {
            return false;
        }
        if (block.containsKey("rotas") && !any(c.lanes, (List<Object>) block.get("rotas"))) {
            return false;
        }
        if (block.containsKey("funcoes") && !any(c.roles, (List<Object>) block.get("funcoes"))) {
            return false;
        }
        for (Map.Entry<String, Object> e : ((Map<String, Object>) block.getOrDefault("min", Map.of())).entrySet()) {
            if (c.n(e.getKey()) < num(e.getValue(), 0)) {
                return false;
            }
        }
        for (Map.Entry<String, Object> e : ((Map<String, Object>) block.getOrDefault("max", Map.of())).entrySet()) {
            if (c.n(e.getKey()) > num(e.getValue(), 0)) {
                return false;
            }
        }
        return true;
    }

    private static boolean any(List<String> have, List<Object> want) {
        for (Object w : want) {
            for (String h : have) {
                if (h != null && h.trim().equalsIgnoreCase(String.valueOf(w).trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ how much a champion converts a group

    /** How much a champion converts a group of stats (0..1), by the seed's {@code conversao}. */
    public double converts(Champion c, String group) {
        if ("dano".equals(group)) {
            return 1;
        }
        String how = conversion.getOrDefault(group, "1");
        double phys = c.n("fisico");
        double mag = c.n("magico");
        if (phys + mag < 1e-9) {
            phys = 0.5;
            mag = 0.5;
        }
        double attacks = c.numbers.containsKey("ataques") ? c.n("ataques") : 0.5;
        switch (how) {
            case "fisico":
                return clamp(phys);
            case "magico":
                return clamp(mag);
            case "ataques":
                return clamp(attacks);
            case "habilidades":
                return clamp(1 - attacks);
            case "ataques_fisicos":
                return clamp(attacks * phys / Math.max(phys, mag));
            case "habilidades_ou_ultimate":
                return Math.max(0.4, clamp(1 - attacks));
            case "sustento":
                return c.n("sustento") > 0 ? 1 : 0.2;
            default:
                return num(how, 1);
        }
    }

    // ------------------------------------------------------------------ an item's worth for a purpose

    /** An item read against a purpose for a champion (its position and the response penalty are set by the caller). */
    @SuppressWarnings("unchecked")
    public ItemReading read(Champion c, String purpose, Item it, Map<String, Double> statPrices) {
        Map<String, Object> p = purposes.get(purpose);
        Map<String, Object> need = p == null ? Map.of() : (Map<String, Object>) p.getOrDefault("precisa", Map.of());
        Set<String> response = new LinkedHashSet<>();
        if (p != null) {
            ((List<Object>) p.getOrDefault("resposta", List.of())).forEach(x -> response.add(String.valueOf(x)));
        }
        ItemReading r = new ItemReading();
        r.id = it.id;
        r.name = it.name;
        double responseGold = 0;
        for (Map.Entry<String, Double> s : it.stats.entrySet()) {
            double gold = s.getValue() * statPrices.getOrDefault(s.getKey(), 0.0);
            String g = groupOf.get(s.getKey());
            r.raw += gold;
            if (g == null) {
                continue;
            }
            double v = gold * converts(c, g) * num(need.get(g), 0);
            r.value += v;
            r.groups.merge(g, gold * converts(c, g), Double::sum);
            if (response.contains(g)) {
                responseGold += gold;
            }
        }
        double effectGold = num(seed.get("efeito_ouro"), 0.25) * it.cost;
        Set<String> seen = new LinkedHashSet<>();
        for (String e : it.effects) {
            String g = effectGroup.get(e);
            if (g == null || !seen.add(g)) {
                continue;
            }
            r.raw += effectGold;
            if ("resposta".equals(g)) {
                responseGold += effectGold;
                r.notes.add("efeito de resposta (" + e + ")");
                continue;
            }
            double w = "dano".equals(g) ? Math.max(num(need.get("dano_fisico"), 0), num(need.get("poder"), 0)) : num(need.get(g), 0);
            double conv = converts(c, g);
            r.value += effectGold * conv * w;
            r.groups.merge("efeito:" + e, effectGold * conv, Double::sum);
            if (conv < 0.3) {
                r.notes.add(String.format(Locale.ROOT, "o efeito %s quase não é usado por este campeão (converte %.0f%%)", e, conv * 100));
            }
        }
        r.efficiency = it.cost <= 0 ? 0 : r.value / it.cost;
        r.responseShare = r.raw <= 0 ? 0 : responseGold / r.raw;
        r.response = r.responseShare >= num(seed.get("resposta_parte"), 0.75);
        return r;
    }

    /** The mean of the best {@code referencia_itens} efficiencies among these items (finished ones, or boots). */
    public double reference(Champion c, String purpose, Collection<Item> shop, boolean boots, Map<String, Double> statPrices) {
        List<Double> eff = new ArrayList<>();
        for (Item it : shop) {
            if (it.boots == boots && (boots || it.finished)) {
                eff.add(read(c, purpose, it, statPrices).efficiency);
            }
        }
        eff.sort(Comparator.reverseOrder());
        int n = Math.min(eff.size(), boots ? 2 : (int) num(seed.get("referencia_itens"), 6));
        double sum = 0;
        for (int i = 0; i < n; i++) {
            sum += eff.get(i);
        }
        return n == 0 ? 0 : sum / n;
    }

    /**
     * The coherence of a purchase order (finished items and boots, in order) with a purpose. {@code context} are the
     * response groups the match asks for (an anti-heal item when the enemies heal...): a 1st or 2nd item of response
     * goes unpenalised only then. {@code synergy}: gold each item adds to the others (null = not measured).
     */
    @SuppressWarnings("unchecked")
    public Coherence coherence(Champion c, String purpose, List<Item> order, Collection<Item> shop, Map<String, Double> statPrices,
                               Set<String> context, Map<Long, Double> synergy) {
        Coherence out = new Coherence();
        out.purpose = purpose;
        out.purposeName = name(purpose);
        Map<String, Object> w = (Map<String, Object>) seed.getOrDefault("pesos_ordem", Map.of());
        double refItems = reference(c, purpose, shop, false, statPrices);
        double refBoots = reference(c, purpose, shop, true, statPrices);
        double peak = num(seed.get("pico_minimo"), 0.55);
        double penalty = num(seed.get("penalidade_resposta"), 0.5);
        Map<String, Object> p = purposes.get(purpose);
        Set<String> response = new LinkedHashSet<>();
        if (p != null) {
            ((List<Object>) p.getOrDefault("resposta", List.of())).forEach(x -> response.add(String.valueOf(x)));
        }
        int finished = 0;
        double sum = 0;
        double weights = 0;
        for (Item it : order) {
            ItemReading r = read(c, purpose, it, statPrices);
            double ref = it.boots ? refBoots : refItems;
            r.share = ref <= 0 ? 0 : Math.min(1, r.efficiency / ref);
            if (synergy != null && synergy.get(it.id) != null && it.cost > 0) {
                r.synergy = synergy.get(it.id);
                r.share = Math.min(1, r.share + Math.max(0, Math.min(0.2, r.synergy / it.cost)));
            }
            double weight;
            if (it.boots) {
                r.position = "bota";
                weight = num(w.get("bota"), 1.5);
            } else {
                finished++;
                r.position = finished == 1 ? "primeiro" : finished == 2 ? "segundo" : "resto";
                weight = num(w.get(finished == 1 ? "primeiro" : finished == 2 ? "segundo" : "resto"), finished <= 2 ? 2 : 1);
                if (finished <= 2) {
                    boolean asked = context != null && r.groups.keySet().stream().anyMatch(g -> response.contains(g) && context.contains(g))
                            || context != null && context.contains("resposta") && r.notes.stream().anyMatch(n -> n.startsWith("efeito de resposta"));
                    if (r.response && !asked) {
                        r.share *= 1 - penalty;
                        String f = String.format(Locale.ROOT, "%dº item de resposta sem contexto que peça: %s", finished, it.name);
                        r.notes.add(f);
                        out.flags.add(f);
                    } else if (r.share < peak) {
                        String f = String.format(Locale.ROOT, "%dº item não entrega o pico do propósito: %s (%.0f%% do melhor)",
                                finished, it.name, r.share * 100);
                        r.notes.add(f);
                        out.flags.add(f);
                    }
                }
            }
            sum += weight * r.share;
            weights += weight;
            out.items.add(r);
        }
        out.score = weights <= 0 ? 0 : 100 * sum / weights;
        out.coherent = out.score >= threshold();
        return out;
    }

    /** The best coherence over the champion's purposes (the purpose the build serves best). */
    public Coherence best(Champion c, List<Fit> fits, List<Item> order, Collection<Item> shop, Map<String, Double> statPrices,
                          Set<String> context, Map<Long, Double> synergy) {
        Coherence best = null;
        for (Fit f : fits) {
            Coherence k = coherence(c, f.key, order, shop, statPrices, context, synergy);
            if (best == null || k.score > best.score) {
                best = k;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ the search

    /** Something ranked by a measured score, with its coherence. */
    public interface Ranked {
        double score();

        boolean coherent();
    }

    /**
     * The search's order with the purpose (part 1): no item is forbidden, but an incoherent build goes ahead of a coherent
     * one only if it beats it by {@code margin} points; the measured scores stay as they are. Stable.
     */
    public static <T extends Ranked> List<T> rank(List<T> ranked, double margin) {
        List<T> out = new ArrayList<>(ranked);
        out.sort(Comparator.comparingDouble((T r) -> -(r.score() - (r.coherent() ? 0 : margin))));
        return out;
    }

    static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    static double num(Object o, double dflt) {
        if (o instanceof Number) {
            return ((Number) o).doubleValue();
        }
        if (o == null) {
            return dflt;
        }
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return dflt;
        }
    }
}
