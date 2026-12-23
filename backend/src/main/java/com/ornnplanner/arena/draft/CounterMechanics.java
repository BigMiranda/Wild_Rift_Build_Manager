package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.service.PlannerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rodada 20.b, Parte 3: the mechanics that punish ({@code contra_mecanicas_7_3f.yml}): each champion's vulnerabilities
 * (chained short dashes, healing, shields, a frontline without an escape, relying on projectiles...) and punishments
 * (slows in the kit or the likely build, anti-heal, shield reaver, true damage, % health damage, projectile blockers),
 * every one a field of the kit sheet, of the profile or of the likely build's items. The punishment of b over a is the
 * seed's weighted sum of a's vulnerabilities that b's punishments answer (0..1). No rule names a champion: the names
 * only appear in the seed, for the fields the sheets do not have yet.
 */
@Component
public class CounterMechanics {

    private static final Logger log = LoggerFactory.getLogger(CounterMechanics.class);

    /** What a champion has: its vulnerabilities and its punishments (keys of the seed). */
    public static class Traits {
        public Set<String> vulnerabilities = new LinkedHashSet<>();
        public Set<String> punishments = new LinkedHashSet<>();
        /** Rodada 39: what it has for the guides' conditions only (penetration, resistance reduction, damage types). */
        @com.fasterxml.jackson.annotation.JsonIgnore
        public Set<String> attributes = new LinkedHashSet<>();
        /** Rodada 39: where each key above was read from (the examples of a guide's condition). */
        @com.fasterxml.jackson.annotation.JsonIgnore
        public Map<String, List<Evidence>> evidence = new LinkedHashMap<>();
    }

    /** Rodada 39: one place a trait was read from: an ability ("habilidade"), an item of the likely build ("item"), the
     * attack or the kit as a whole ("kit"), the seed's own list ("lista") or the user's correction ("correcao"). */
    public static class Evidence {
        public String onde;
        public String nome;
        public Long itemId;
        public String texto;

        Evidence(String onde, String nome, Long itemId, String texto) {
            this.onde = onde;
            this.nome = nome;
            this.itemId = itemId;
            this.texto = texto;
        }
    }

    /** One vulnerability of the seed: the punishments that answer it and its weight. */
    public static class Vulnerability {
        public String key;
        public String name;
        public String nameEn;
        public List<String> punishedBy = new ArrayList<>();
        public double weight = 0.5;
    }

    /** Why b punishes a: the vulnerability and the punishment that answers it. */
    public static class Why {
        public String vulnerability;
        public String punishment;
        public double weight;
    }

    private final Map<String, Object> seed;
    private final Map<String, Vulnerability> vulnerabilities = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> punishments = new LinkedHashMap<>();
    /** Rodada 39: the seed's `atributos`: key -> its sources (any of them). */
    private final Map<String, List<Map<String, Object>>> attributes = new LinkedHashMap<>();
    private final ChampionProfiles profiles;
    private final com.ornnplanner.seed.ChampionCatalog champions;
    private final Map<String, Object> kits;
    private final CombatCatalog combat;
    private final PlannerService planner;
    private final ProgressionService progression;
    private volatile Map<String, Traits> traits;

    @Autowired
    @SuppressWarnings("unchecked")
    public CounterMechanics(@Value("${planner.seed.counter:classpath:seed/contra_mecanicas_7_3f.yml}") Resource file,
                            @Value("${planner.seed.kits:classpath:seed/kits_7_3h.yml}") Resource kitsFile,
                            ChampionProfiles profiles, CombatCatalog combat, PlannerService planner, @Lazy ProgressionService progression,
                            com.ornnplanner.seed.ChampionCatalog champions) {
        try (InputStream in = file.getInputStream(); InputStream k = kitsFile.getInputStream()) {
            this.seed = new Yaml().load(in);
            this.kits = (Map<String, Object>) ((Map<String, Object>) new Yaml().load(k)).getOrDefault("campeoes", Map.of());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.champions = champions;
        this.profiles = profiles;
        this.combat = combat;
        this.planner = planner;
        this.progression = progression;
        read();
    }

    /** For tests: the seed and the traits already known (no sheets, profiles or builds). */
    public CounterMechanics(Map<String, Object> seed, Map<String, Traits> traits) {
        this.seed = seed;
        this.kits = Map.of();
        this.champions = null;
        this.profiles = null;
        this.combat = null;
        this.planner = null;
        this.progression = null;
        read();
        this.traits = traits;
    }

    @SuppressWarnings("unchecked")
    private void read() {
        Map<String, Object> vs = (Map<String, Object>) seed.getOrDefault("vulnerabilidades", Map.of());
        vs.forEach((k, v) -> {
            Map<String, Object> m = (Map<String, Object>) v;
            Vulnerability x = new Vulnerability();
            x.key = k;
            x.name = String.valueOf(m.getOrDefault("nome", k));
            x.nameEn = String.valueOf(m.getOrDefault("nome_en", x.name));
            x.punishedBy.addAll((List<String>) m.getOrDefault("punida_por", List.of()));
            x.weight = num(m.get("peso"), 0.5);
            vulnerabilities.put(k, x);
        });
        ((Map<String, Object>) seed.getOrDefault("punicoes", Map.of())).forEach((k, v) -> punishments.put(k, (Map<String, Object>) v));
        ((Map<String, Object>) seed.getOrDefault("atributos", Map.of())).forEach((k, v) ->
                attributes.put(k, (List<Map<String, Object>>) ((Map<String, Object>) v).get("le")));
    }

    /** The user's corrections over what is read (absent in hand-built ones). */
    private com.ornnplanner.arena.guide.ClassificationService corrections;
    private Map<String, Traits> corrected;
    private Map<String, Traits> correctedOf;
    private long correctedAt = -1;

    @Autowired(required = false)
    void setCorrections(com.ornnplanner.arena.guide.ClassificationService corrections) {
        this.corrections = corrections;
    }

    /** Every key the seed knows: vulnerabilities, punishments and attributes. */
    public Set<String> keys() {
        Set<String> out = new LinkedHashSet<>(vulnerabilities.keySet());
        out.addAll(punishments.keySet());
        out.addAll(attributes.keySet());
        return out;
    }

    /** The traits read, with the user's word over them. */
    private synchronized Map<String, Traits> corrected(Map<String, Traits> read) {
        if (corrections == null || read == null || corrections.all().isEmpty()) {
            return read;
        }
        long now = corrections.version();
        if (corrected != null && correctedOf == read && correctedAt == now) {
            return corrected;
        }
        Map<String, Traits> out = new LinkedHashMap<>(read);
        corrections.all().forEach((name, c) -> {
            Traits t = read.get(name);
            if (t == null || c.tem.isEmpty()) {
                return;
            }
            Traits x = new Traits();
            x.vulnerabilities.addAll(t.vulnerabilities);
            x.punishments.addAll(t.punishments);
            x.attributes.addAll(t.attributes);
            x.evidence.putAll(t.evidence);
            c.tem.forEach((k, has) -> {
                put(x.vulnerabilities, vulnerabilities.containsKey(k), k, has);
                put(x.punishments, punishments.containsKey(k), k, has);
                put(x.attributes, attributes.containsKey(k), k, has);
                if (!has) {
                    x.evidence.remove(k);
                } else if (!t.evidence.containsKey(k)) {
                    x.evidence.put(k, List.of(new Evidence("correcao", null, null, null)));
                }
            });
            out.put(name, x);
        });
        corrected = out;
        correctedOf = read;
        correctedAt = now;
        return out;
    }

    private static void put(Set<String> to, boolean known, String key, boolean has) {
        if (known && has) {
            to.add(key);
        } else {
            to.remove(key);
        }
    }

    /** Rodada 39: the attributes of a champion with these items (its own build, instead of the likely one). */
    @SuppressWarnings("unchecked")
    public Set<String> attributesWith(String champion, Collection<Model.ItemDef> build) {
        Set<String> out = new LinkedHashSet<>();
        ChampionProfiles.Profile p = profiles == null ? null : profiles.of(champion);
        if (p == null) {
            return out;
        }
        Map<String, Object> kit = (Map<String, Object>) kits.get(p.name);
        // what the kit alone gives never changes: only the item sources are read again for each build
        Set<String> own = kitAttributes.computeIfAbsent(p.name, n -> held(p, kit, List.of()));
        attributes.forEach((k, sources) -> {
            if (own.contains(k) || sources.stream().filter(le -> String.valueOf(le.get("campo")).startsWith("build."))
                    .anyMatch(le -> !evidence(le, p, kit, Map.of(), build).isEmpty())) {
                out.add(k);
            }
        });
        com.ornnplanner.arena.guide.ClassificationService.Correction c = corrections == null ? null : corrections.of(p.name);
        if (c != null) {
            c.tem.forEach((k, has) -> put(out, attributes.containsKey(k), k, has));
        }
        return out;
    }

    private final Map<String, Set<String>> kitAttributes = new java.util.concurrent.ConcurrentHashMap<>();

    private Set<String> held(ChampionProfiles.Profile p, Map<String, Object> kit, Collection<Model.ItemDef> build) {
        Set<String> out = new LinkedHashSet<>();
        attributes.forEach((k, sources) -> {
            if (sources.stream().anyMatch(le -> !evidence(le, p, kit, shares(p), build).isEmpty())) {
                out.add(k);
            }
        });
        return out;
    }

    private static Map<String, Double> shares(ChampionProfiles.Profile p) {
        Map<String, Double> f = new LinkedHashMap<>();
        f.put("perfil.fisico", p.physical);
        f.put("perfil.magico", p.magic);
        return f;
    }

    public Map<String, Vulnerability> vulnerabilities() {
        return vulnerabilities;
    }

    /** The seed's punishments by key (name, name_en, how to read). */
    public Map<String, Map<String, Object>> punishments() {
        return punishments;
    }

    /** Every champion's traits (computed once: the sheets, the profiles and the likely builds). */
    public Map<String, Traits> traits() {
        Map<String, Traits> t = traits;
        if (t == null) {
            synchronized (this) {
                if (traits == null) {
                    long t0 = System.nanoTime();
                    traits = compute();
                    log.info("Counter mechanics of {} champions in {} ms", traits.size(), (System.nanoTime() - t0) / 1_000_000);
                }
                t = traits;
            }
        }
        return corrected(t);
    }

    private volatile boolean warming;

    /**
     * The traits if already computed, else null, starting their computation in the background once (the likely builds
     * of every champion take seconds: a draft request does not wait for them, the mechanics come in when ready).
     */
    public Map<String, Traits> traitsIfReady() {
        if (traits == null && !warming) {
            synchronized (this) {
                if (traits == null && !warming) {
                    warming = true;
                    Thread th = new Thread(() -> {
                        try {
                            traits();
                        } catch (RuntimeException e) {
                            log.warn("Counter mechanics failed", e);
                        } finally {
                            warming = false;
                        }
                    }, "contra-mecanicas");
                    th.setDaemon(true);
                    th.start();
                }
            }
        }
        return corrected(traits);
    }

    /** The punishment of b over a (0..1). */
    public double punish(String b, String a) {
        return punish(traits(), b, a);
    }

    /** The punishment of b over a by the given traits (0..1). */
    public double punish(Map<String, Traits> t, String b, String a) {
        double s = 0;
        for (Why w : why(t, b, a)) {
            s += w.weight;
        }
        return Math.min(1, s);
    }

    /** Each vulnerability of a that a punishment of b answers (the strongest punishment per vulnerability). */
    public List<Why> why(String b, String a) {
        return why(traits(), b, a);
    }

    public List<Why> why(Map<String, Traits> t, String b, String a) {
        Traits ta = t.get(a);
        Traits tb = t.get(b);
        List<Why> out = new ArrayList<>();
        if (ta == null || tb == null) {
            return out;
        }
        for (String v : ta.vulnerabilities) {
            Vulnerability x = vulnerabilities.get(v);
            if (x == null) {
                continue;
            }
            for (String p : x.punishedBy) {
                if (tb.punishments.contains(p)) {
                    Why w = new Why();
                    w.vulnerability = v;
                    w.punishment = p;
                    w.weight = x.weight;
                    out.add(w);
                    break;
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ reading the fields

    @SuppressWarnings("unchecked")
    private Map<String, Traits> compute() {
        Map<String, Traits> out = new LinkedHashMap<>();
        List<ChampionProfiles.Profile> all = profiles.all();
        // the frontline: health and resistances at level 15 in the top third (as the draft's composition reads it)
        List<Double> durab = new ArrayList<>();
        for (ChampionProfiles.Profile p : all) {
            durab.add(durability(p));
        }
        durab.sort(Double::compare);
        double front = durab.isEmpty() ? 0 : durab.get((int) Math.floor(durab.size() * 0.7));
        List<Double> health = new ArrayList<>();
        List<Double> resist = new ArrayList<>();
        for (ChampionProfiles.Profile p : all) {
            health.add(p.healthLv15);
            resist.add(p.armorLv15 + p.magicResistLv15);
        }
        health.sort(Double::compare);
        resist.sort(Double::compare);
        double healthBar = health.isEmpty() ? 0 : health.get((int) Math.floor(health.size() * 2 / 3.0));
        double resistBar = resist.isEmpty() ? 0 : resist.get(resist.size() / 2);
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        for (ChampionProfiles.Profile p : all) {
            Map<String, Object> kit = (Map<String, Object>) kits.get(p.name);
            Map<String, Double> fields = new LinkedHashMap<>();
            fields.put("perfil.curas", (double) p.heals);
            fields.put("perfil.escudos", (double) p.shields);
            fields.put("perfil.lentidao", (double) p.control.getOrDefault("lentidao", 0));
            fields.put("perfil.dano_verdadeiro", p.trueDamage);
            fields.put("perfil.linha_sem_fuga", durability(p) >= front && p.mobility == 0 ? 1.0 : 0.0);
            // Rodada 22: much health, little resistance, no shield (punished by damage by % of max health)
            fields.put("perfil.vida_alta_sem_escudo", p.healthLv15 >= healthBar && p.armorLv15 + p.magicResistLv15 <= resistBar
                    && p.shields == 0 ? 1.0 : 0.0);
            fields.put("ficha.dano_pct_vida", (double) healthShareTerms(kit));
            fields.putAll(shares(p));
            Collection<Model.ItemDef> build = likelyBuild(p.name, items);
            Traits t = new Traits();
            for (Vulnerability v : vulnerabilities.values()) {
                Map<String, Object> le = (Map<String, Object>) ((Map<String, Object>) ((Map<String, Object>) seed.get("vulnerabilidades")).get(v.key)).get("le");
                List<Evidence> why = evidence(le, p, kit, fields, build);
                if (!why.isEmpty()) {
                    t.vulnerabilities.add(v.key);
                    t.evidence.put(v.key, why);
                }
            }
            for (Map.Entry<String, Map<String, Object>> e : punishments.entrySet()) {
                List<Evidence> why = evidence((Map<String, Object>) e.getValue().get("le"), p, kit, fields, build);
                if (!why.isEmpty()) {
                    t.punishments.add(e.getKey());
                    t.evidence.put(e.getKey(), why);
                }
            }
            attributes.forEach((k, sources) -> {
                List<Evidence> why = new ArrayList<>();
                sources.forEach(le -> why.addAll(evidence(le, p, kit, fields, build)));
                if (!why.isEmpty()) {
                    t.attributes.add(k);
                    t.evidence.put(k, why);
                }
            });
            out.put(p.name, t);
        }
        return out;
    }

    /**
     * Where a field of the seed holds for a champion: the abilities, the items of the build, or the kit as a whole; empty
     * when it does not hold.
     */
    @SuppressWarnings("unchecked")
    private List<Evidence> evidence(Map<String, Object> le, ChampionProfiles.Profile p, Map<String, Object> kit, Map<String, Double> fields,
                                    Collection<Model.ItemDef> build) {
        List<Evidence> out = new ArrayList<>();
        if (le == null) {
            return out;
        }
        String field = String.valueOf(le.get("campo"));
        switch (field) {
            case "ficha.avancos_curtos":
                if (shortDashes(kit, num(le.get("alcance_max"), 450), num(le.get("recarga_max"), 8)) >= num(le.get("minimo"), 1)) {
                    sheetAbilities(kit).forEach((name, a) -> {
                        if (shortDash(a, num(le.get("alcance_max"), 450), num(le.get("recarga_max"), 8))) {
                            out.add(new Evidence("habilidade", name, null, null));
                        }
                    });
                }
                return out;
            case "ficha.ataque_projetil":
                if (kit != null && kit.get("velocidade_projetil") != null && p.attackRange >= num(le.get("alcance_min"), 450)) {
                    out.add(new Evidence("kit", null, null, "ataque básico com projétil, alcance " + Math.round(p.attackRange)));
                }
                return out;
            case "build.efeito":
                return ofItems(build, d -> combat.effects(d.name).stream().anyMatch(e -> String.valueOf(le.get("tipo")).equals(e.get("tipo"))));
            case "build.campo":
                // Rodada 22: the likely build has an item whose combat effect carries this field (vida_max_alvo...)
                return ofItems(build, d -> combat.effects(d.name).stream().anyMatch(e -> e.containsKey(String.valueOf(le.get("chave")))));
            case "build.texto": {
                Pattern re = Pattern.compile(String.valueOf(le.get("expressao")));
                return ofItems(build, d -> d.passives.stream().anyMatch(x -> x.text != null && re.matcher(x.text).find()));
            }
            case "build.status": {
                List<Object> stats = (List<Object>) le.getOrDefault("status", List.of());
                return ofItems(build, d -> d.stats.stream().anyMatch(l -> stats.contains(l.type)));
            }
            case "habilidade.texto": {
                Pattern re = Pattern.compile(String.valueOf(le.get("expressao")));
                texts(p).forEach((name, text) -> {
                    for (String sentence : text.split("(?<=\\.)\\s+|\\R")) {
                        if (re.matcher(sentence).find()) {
                            out.add(new Evidence("habilidade", name, null, sentence.trim()));
                            break;
                        }
                    }
                });
                return out;
            }
            case "por_campeao":
                if (((List<Object>) le.getOrDefault("campeoes", List.of())).contains(p.name)) {
                    out.add(new Evidence("lista", null, null, null));
                }
                return out;
            default: {
                Double v = fields.get(field);
                if (v == null || v < num(le.get("minimo"), 1)) {
                    return out;
                }
                if ("ficha.dano_pct_vida".equals(field)) {
                    sheetAbilities(kit).forEach((name, a) -> {
                        if (healthShareTerms(a) > 0) {
                            out.add(new Evidence("habilidade", name, null, null));
                        }
                    });
                } else if ("perfil.fisico".equals(field) || "perfil.magico".equals(field) || "perfil.dano_verdadeiro".equals(field)) {
                    out.add(new Evidence("kit", null, null, Math.round(v * 100) + "% do dano do kit"));
                } else if (WORDS.containsKey(field)) {
                    // the profile read it from the texts: the abilities that say it (none found: the kit, as below)
                    Pattern re = Pattern.compile(WORDS.get(field), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                    texts(p).forEach((name, text) -> {
                        for (String sentence : text.split("(?<=\\.)\\s+|\\R")) {
                            if (re.matcher(sentence).find()) {
                                out.add(new Evidence("habilidade", name, null, sentence.trim()));
                                break;
                            }
                        }
                    });
                }
                if (out.isEmpty()) {
                    out.add(new Evidence("kit", null, null, null));
                }
                return out;
            }
        }
    }

    /** The words the texts say each profile field with (only to show the sentence: the profile decides). */
    private static final Map<String, String> WORDS = Map.of("perfil.curas", "\\bcura|(restaur|recuper)[^.;]{0,30}\\bvida", "perfil.escudos", "\\bescudo",
            "perfil.lentidao", "lentidão");

    private static List<Evidence> ofItems(Collection<Model.ItemDef> build, java.util.function.Predicate<Model.ItemDef> has) {
        List<Evidence> out = new ArrayList<>();
        for (Model.ItemDef d : build) {
            if (has.test(d)) {
                out.add(new Evidence("item", d.name, d.id, null));
            }
        }
        return out;
    }

    /** A champion's passive and abilities: name -> text (none without the catalog). */
    @SuppressWarnings("unchecked")
    private Map<String, String> texts(ChampionProfiles.Profile p) {
        Map<String, String> out = new LinkedHashMap<>();
        Map<String, Object> c = champions == null ? null : champions.find(p.code).orElse(null);
        if (c == null) {
            return out;
        }
        List<Object> all = new ArrayList<>();
        all.add(c.get("passiva"));
        all.addAll((List<Object>) c.getOrDefault("habilidades", List.of()));
        for (Object o : all) {
            if (o instanceof Map && ((Map<String, Object>) o).get("texto") != null) {
                out.put(String.valueOf(((Map<String, Object>) o).get("nome")), String.valueOf(((Map<String, Object>) o).get("texto")));
            }
        }
        return out;
    }

    /** The kit sheet's abilities by name. */
    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> sheetAbilities(Map<String, Object> kit) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        if (kit != null && kit.get("habilidades") instanceof Map) {
            ((Map<String, Object>) kit.get("habilidades")).forEach((slot, o) -> {
                if (o instanceof Map) {
                    Object name = ((Map<String, Object>) o).get("nome");
                    out.put(name == null ? "habilidade " + slot : String.valueOf(name), (Map<String, Object>) o);
                }
            });
        }
        return out;
    }

    /** Rodada 39: the ids of a champion's likely build, in order. */
    public List<Long> likelyItems(String champion) {
        List<Long> out = new ArrayList<>();
        likelyBuild(champion, planner.referenceData().items).forEach(d -> out.add(d.id));
        return out;
    }

    /** The champion's likely build: the progression's most likely continuation from nothing (empty when it has none). */
    private Collection<Model.ItemDef> likelyBuild(String champion, Map<Long, Model.ItemDef> items) {
        List<Model.ItemDef> out = new ArrayList<>();
        try {
            ProgressionService.Answer a = progression.answer(champion, List.of(), List.of(), List.of(), null, 1);
            if (!a.continuations.isEmpty()) {
                for (ProgressionService.Step s : a.continuations.get(0).steps) {
                    Model.ItemDef d = items.get(s.itemId);
                    if (d != null) {
                        out.add(d);
                    }
                }
            }
        } catch (RuntimeException e) {
            log.debug("No likely build for {}: {}", champion, e.getMessage());
        }
        return out;
    }

    /**
     * The sheet's chained short dashes: abilities that dash or blink (or jump) at most {@code maxRange} away and chain
     * (cooldown at the last rank up to {@code maxCooldown}, a recast or an attack reset).
     */
    @SuppressWarnings("unchecked")
    static int shortDashes(Map<String, Object> kit, double maxRange, double maxCooldown) {
        if (kit == null || !(kit.get("habilidades") instanceof Map)) {
            return 0;
        }
        int n = 0;
        for (Object o : ((Map<String, Object>) kit.get("habilidades")).values()) {
            if (!(o instanceof Map)) {
                continue;
            }
            if (shortDash((Map<String, Object>) o, maxRange, maxCooldown)) {
                n++;
            }
        }
        return n;
    }

    @SuppressWarnings("unchecked")
    private static boolean shortDash(Map<String, Object> a, double maxRange, double maxCooldown) {
        Object forma = a.get("forma");
        boolean dash = "avanco".equals(forma) || "piscar".equals(forma) || a.get("salta") != null;
        if (!dash || !(a.get("alcance") instanceof Number) || ((Number) a.get("alcance")).doubleValue() > maxRange) {
            return false;
        }
        boolean recast = a.get("reconjurar") instanceof Map && ((Map<String, Object>) a.get("reconjurar")).get("versoes") instanceof List;
        boolean reset = a.get("reinicia_ataque") != null;
        Object cd = a.get("recarga");
        double last = cd instanceof List && !((List<Object>) cd).isEmpty() ? num(((List<Object>) cd).get(((List<Object>) cd).size() - 1), 99)
                : num(cd, 99);
        return recast || reset || last <= maxCooldown;
    }

    private static final Set<String> HEALTH_TERMS = Set.of("vida_max_alvo", "vida_atual_alvo", "vida_perdida_alvo");

    /** How many damage terms of the sheet scale with the target's health. */
    @SuppressWarnings("unchecked")
    static int healthShareTerms(Object node) {
        int n = 0;
        if (node instanceof Map) {
            for (Map.Entry<String, Object> e : ((Map<String, Object>) node).entrySet()) {
                if (HEALTH_TERMS.contains(e.getKey())) {
                    n++;
                } else {
                    n += healthShareTerms(e.getValue());
                }
            }
        } else if (node instanceof List) {
            for (Object o : (List<Object>) node) {
                n += healthShareTerms(o);
            }
        }
        return n;
    }

    private static double durability(ChampionProfiles.Profile p) {
        return Math.max(1, p.healthLv15) * (1 + (p.armorLv15 + p.magicResistLv15) / 200);
    }

    private static double num(Object o, double def) {
        return o instanceof Number ? ((Number) o).doubleValue() : def;
    }
}
