package com.ornnplanner.arena.style;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.purpose.PurposeModel;
import com.ornnplanner.arena.purpose.PurposeService;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 28, part 1: a champion's game styles. A style is no new taxonomy: it is the champion's lane × a coherent purpose
 * (Rodada 22) × a posture (the AI style of Rodada 21) × a rune page × a game plan ({@link PlanCatalog}). The candidates
 * combine what is known: the lanes of the seed, the purposes the champion has, the keystones of its saved builds,
 * Discovery kits and real matches (the imported Chinese meta has no rune pages), and the plans each purpose lists in the
 * seed, kept only when the page and the sheet allow them. Up to {@link #MAX} per champion, the likeliest first; the user's
 * hand-made styles come after them (table {@code estilo_jogo}).
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class StyleService {

    public static final int MAX = 6;
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    /** A game style. */
    public static class Style {
        /** Stable key: lane|purpose|plan|keystone (or "usuario:<id>"). */
        public String key;
        public String champion;
        public String lane;
        public String purpose;
        public String purposeName;
        public String posture;
        public String keystone;
        public String secondary;
        public String plan;
        public String planName;
        /** candidato | usuario. */
        public String origin = "candidato";
        /** The prior share among the candidates (0..1): how likely the style is from what is known, before measuring. */
        public double prior;
        /** Where the page came from and how many builds back it (builds, descoberta, partidas_reais, seed). */
        public Map<String, Object> pageSources = new LinkedHashMap<>();
        public List<String> notes = new ArrayList<>();
        public String name;
    }

    private final PlanCatalog plans;
    private final PurposeService purposes;
    private final ChampionProfiles profiles;
    private final ArenaService arena;
    private final BuildRepository builds;
    private final DiscoveryRepository discovery;
    private final JdbcTemplate jdbc;

    public StyleService(PlanCatalog plans, PurposeService purposes, ChampionProfiles profiles, ArenaService arena,
                        BuildRepository builds, DiscoveryRepository discovery, JdbcTemplate jdbc) {
        this.plans = plans;
        this.purposes = purposes;
        this.profiles = profiles;
        this.arena = arena;
        this.builds = builds;
        this.discovery = discovery;
        this.jdbc = jdbc;
    }

    public PlanCatalog plans() {
        return plans;
    }

    /** The purposes' seed (propositos_<patch>.yml). */
    public Map<String, Object> purposeSeed() {
        return purposes.model().seed();
    }

    /** The champion's kit sheet (kits_<patch>.yml), or null. */
    public Map<String, Object> kitOf(String champion) {
        Map<String, Object> all = GamePlan.map(arena.kits().get("campeoes"));
        return all == null ? null : GamePlan.map(all.get(champion));
    }

    /** The champion's styles: the candidates (likeliest first, up to {@link #MAX}) and then the user's. */
    public List<Style> styles(String champion) {
        List<Style> out = new ArrayList<>(candidates(champion));
        out.addAll(userStyles(champion));
        return out;
    }

    /**
     * Rodada 28, part 6: the champion's likeliest style with a keystone (a guide's or a build's page), in the lane when
     * one is given; null when no style has it.
     */
    public Style withKeystone(String champion, String keystone, String lane) {
        if (keystone == null) {
            return null;
        }
        Style any = null;
        for (Style s : candidates(champion)) {
            if (keystone.equals(s.keystone)) {
                if (lane == null || lane.equals(s.lane)) {
                    return s;
                }
                if (any == null) {
                    any = s;
                }
            }
        }
        return any;
    }

    /** Rodada 28, part 6: the match's lane style a plan plays (planos_<patch>.yml › estilo_rota), or null. */
    public String laneStyleOf(String plan) {
        Object v = GamePlan.map(plans.seed().get("estilo_rota")).get(plan);
        return v == null ? null : String.valueOf(v);
    }

    /** A style by its key (a candidate or the user's), or null. */
    public Style find(String champion, String key) {
        for (Style s : styles(champion)) {
            if (s.key.equals(key)) {
                return s;
            }
        }
        return null;
    }

    /** The candidates only. */
    @SuppressWarnings("unchecked")
    public List<Style> candidates(String champion) {
        ChampionProfiles.Profile prof = profiles.of(champion);
        if (prof == null) {
            return List.of();
        }
        Map<String, Object> kit = kitOf(prof.name);
        Map<String, Object> seed = plans.seed();
        Map<String, Object> byPurpose = GamePlan.map(seed.get("por_proposito"));
        Map<String, Object> postures = GamePlan.map(seed.get("postura"));
        Map<String, Double> keystones = new LinkedHashMap<>();
        Map<String, Map<String, Double>> sources = new LinkedHashMap<>();
        Map<String, Double> seconds = new LinkedHashMap<>();
        knownPages(prof.name, keystones, seconds, sources);
        double pages = keystones.values().stream().mapToDouble(Double::doubleValue).sum();
        List<PurposeModel.Fit> fits = purposes.purposesOf(prof.name);
        List<String> lanes = prof.lanes.isEmpty() ? List.of("Meio") : prof.lanes.subList(0, Math.min(2, prof.lanes.size()));
        List<Style> all = new ArrayList<>();
        for (int li = 0; li < lanes.size(); li++) {
            for (int fi = 0; fi < Math.min(3, fits.size()); fi++) {
                PurposeModel.Fit fit = fits.get(fi);
                List<Object> listed = byPurpose == null || !(byPurpose.get(fit.key) instanceof List) ? List.of("troca_longa")
                        : (List<Object>) byPurpose.get(fit.key);
                List<String> planKeys = new ArrayList<>();
                listed.forEach(o -> planKeys.add(String.valueOf(o)));
                GamePlan.map(seed.get("planos")).forEach((k, v) -> {
                    // Rodada 34: a plan only for the guides' exit rules never becomes a candidate style
                    boolean rulesOnly = v instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) v).get("so_em_regras"));
                    if (!planKeys.contains(k) && !rulesOnly) {
                        planKeys.add(k);
                    }
                });
                double outside = GamePlan.num(seed.get("fora_do_proposito"), 0.15);
                for (int pi = 0; pi < planKeys.size(); pi++) {
                    String planKey = planKeys.get(pi);
                    double planWeight = pi < listed.size() ? Math.pow(0.6, pi) : outside;
                    String keystone = pageFor(planKey, kit, keystones);
                    String why = compatible(planKey, kit, keystone, prof);
                    if (why != null) {
                        continue;
                    }
                    Style s = new Style();
                    s.champion = prof.name;
                    s.lane = lanes.get(li);
                    s.purpose = fit.key;
                    s.purposeName = fit.name;
                    s.plan = planKey;
                    s.planName = planName(planKey);
                    s.posture = postures == null ? "padrao" : String.valueOf(postures.getOrDefault(planKey, "padrao"));
                    s.keystone = keystone;
                    s.secondary = top(seconds);
                    double ks = keystone == null ? 0.5 : keystones.getOrDefault(keystone, 0.0) + 0.5;
                    s.prior = (li == 0 ? 1 : 0.4) * Math.pow(0.6, fi) * planWeight * ks / (pages + 0.5 * Math.max(1, keystones.size()));
                    if (pi >= listed.size()) {
                        s.notes.add("o propósito não lista este plano: peso " + outside);
                    }
                    if (keystone != null) {
                        s.pageSources.putAll(sources.getOrDefault(keystone, Map.of()));
                        if (!keystones.containsKey(keystone)) {
                            s.pageSources.put("seed", "a fundamental que abre a janela do plano (nenhuma build conhecida a usa)");
                        }
                    }
                    s.key = s.lane + "|" + s.purpose + "|" + s.plan + "|" + (keystone == null ? "-" : keystone);
                    s.name = s.purposeName + " · " + s.planName + (keystone == null ? "" : " · " + keystone);
                    all.add(s);
                }
            }
        }
        all.sort(Comparator.comparingDouble((Style s) -> -s.prior).thenComparing(s -> s.key));
        // a place for each different way to play (plan x page) first, the likeliest of each; then the rest by prior
        List<Style> out = new ArrayList<>();
        java.util.Set<String> ways = new java.util.HashSet<>();
        for (Style s : all) {
            if (out.size() < MAX && ways.add(s.plan + "|" + s.keystone)) {
                out.add(s);
            }
        }
        for (Style s : all) {
            if (out.size() < MAX && !out.contains(s)) {
                out.add(s);
            }
        }
        out.sort(Comparator.comparingDouble((Style s) -> -s.prior).thenComparing(s -> s.key));
        double sum = out.stream().mapToDouble(s -> s.prior).sum();
        out.forEach(s -> s.prior = sum <= 0 ? 0 : Math.round(1000 * s.prior / sum) / 1000.0);
        return out;
    }

    /** Why a plan does not fit a page and a sheet (null = it fits). */
    @SuppressWarnings("unchecked")
    String compatible(String planKey, Map<String, Object> kit, String keystone, ChampionProfiles.Profile prof) {
        Map<String, Object> plan = GamePlan.map(GamePlan.map(plans.seed().get("planos")).get(planKey));
        if (plan == null) {
            return "plano desconhecido";
        }
        Map<String, Object> need = GamePlan.map(plan.get("compativel"));
        if (need == null || need.isEmpty()) {
            return null;
        }
        String window = plans.windowOf(keystone);
        List<Object> pages = need.get("pagina") instanceof List ? (List<Object>) need.get("pagina") : List.of();
        List<Object> sheet = need.get("ficha") instanceof List ? (List<Object>) need.get("ficha") : List.of();
        if (window != null && pages.contains(window)) {
            return null;
        }
        for (Object f : sheet) {
            String k = String.valueOf(f);
            if ("habilidade_de_cutucada".equals(k)) {
                if (kit != null && GamePlan.pokeSlot(plans.seed(), GamePlan.map(kit.get("habilidades"))) != null) {
                    return null;
                }
            } else if ("explosao".equals(k)) {
                if (prof.burstShare >= GamePlan.num(plans.seed().get("explosao_min"), 0.40)) {
                    return null;
                }
            } else if (kit != null && kit.get(k) != null) {
                return null;
            }
        }
        List<Object> classes = need.get("classe") instanceof List ? (List<Object>) need.get("classe") : List.of();
        List<Object> subs = need.get("subclasse") instanceof List ? (List<Object>) need.get("subclasse") : List.of();
        for (String c : prof.mainClasses) {
            if (classes.contains(c)) {
                return null;
            }
        }
        for (String c : prof.subclasses) {
            if (subs.contains(c)) {
                return null;
            }
        }
        return "a página e a ficha não abrem a janela do plano";
    }

    /** The keystone a plan plays with: one of the known ones with the plan's window, else the most used, else the seed's. */
    String pageFor(String planKey, Map<String, Object> kit, Map<String, Double> known) {
        Map<String, Object> plan = GamePlan.map(GamePlan.map(plans.seed().get("planos")).get(planKey));
        String resource = plan == null ? null : String.valueOf(plan.get("recurso"));
        Map<String, Object> windows = GamePlan.map(plans.seed().get("pagina_por_janela"));
        String window = windows == null || resource == null ? null : (String) windows.get(resource);
        boolean sheetGives = kit != null && (kit.get("recurso_de_troca") != null || kit.get("escudo_passivo") != null)
                && GamePlan.TRADE.equals(resource);
        String best = null;
        double top = -1;
        for (Map.Entry<String, Double> e : known.entrySet()) {
            if (window != null && !window.equals(plans.windowOf(e.getKey()))) {
                continue;
            }
            if (e.getValue() > top) {
                top = e.getValue();
                best = e.getKey();
            }
        }
        if (best != null) {
            return best;
        }
        if (sheetGives && !known.isEmpty()) {
            return top(known);   // the sheet opens the trade window: the champion's usual page plays it
        }
        if (window != null) {
            List<String> with = plans.keystonesWith(window);
            if (!with.isEmpty()) {
                return with.get(0);
            }
        }
        return top(known);
    }

    private String planName(String key) {
        Map<String, Object> p = GamePlan.map(GamePlan.map(plans.seed().get("planos")).get(key));
        return p == null ? key : String.valueOf(p.getOrDefault("nome", key));
    }

    /** The keystones and secondary runes of the champion's saved builds, Discovery kits and real matches. */
    @SuppressWarnings("unchecked")
    void knownPages(String champion, Map<String, Double> keystones, Map<String, Double> seconds, Map<String, Map<String, Double>> sources) {
        String unit = null;
        ChampionProfiles.Profile p = profiles.of(champion);
        if (p != null) {
            unit = p.code;
        }
        for (BuildData.Build s : builds.findBuildSummaries()) {
            if (unit == null || !unit.equals(s.unitCode)) {
                continue;
            }
            BuildData.Build b = builds.findBuild(s.id).orElse(null);
            if (b != null && b.runePage != null) {
                count(keystones, sources, b.runePage.keystone, "builds");
                count(seconds, null, b.runePage.secondaryRune, null);
            }
        }
        for (DiscoveryRepository.DiscoveryRow row : discovery.discoveries(null)) {
            if (!"feito".equals(row.status) || row.result == null || unit == null || !unit.equals(row.unitCode)) {
                continue;
            }
            try {
                Map<String, Object> d = (Map<String, Object>) JSON.readValue(row.result, Map.class).get("discovery");
                List<Object> kits = new ArrayList<>();
                if (d != null && d.get("standard") != null) {
                    kits.add(d.get("standard"));
                }
                if (d != null && d.get("ranked") instanceof List) {
                    kits.addAll((List<Object>) d.get("ranked"));
                }
                for (Object o : kits) {
                    Object page = o instanceof Map ? ((Map<String, Object>) o).get("runePage") : null;
                    if (page instanceof Map) {
                        count(keystones, sources, ((Map<String, Object>) page).get("keystone"), "descoberta");
                        count(seconds, null, ((Map<String, Object>) page).get("secondaryRune"), null);
                    }
                }
            } catch (IOException | RuntimeException e) {
                // a row that does not read gives no page
            }
        }
        try {
            for (Map<String, Object> row : jdbc.queryForList("SELECT medidas FROM partida_importada_jogador WHERE campeao = ?", champion)) {
                Map<String, Object> m = JSON.readValue(String.valueOf(row.get("medidas")), Map.class);
                Map<String, Object> gear = m == null ? null : (Map<String, Object>) m.get("equipamento");
                List<Object> runes = gear == null || !(gear.get("runas") instanceof List) ? List.of() : (List<Object>) gear.get("runas");
                if (!runes.isEmpty() && runes.get(0) instanceof Map) {
                    count(keystones, sources, ((Map<String, Object>) runes.get(0)).get("nome"), "partidas_reais");
                }
            }
        } catch (IOException | RuntimeException e) {
            // no real matches: the other sources stand
        }
    }

    private void count(Map<String, Double> m, Map<String, Map<String, Double>> sources, Object name, String source) {
        if (name == null || String.valueOf(name).isBlank() || "null".equals(String.valueOf(name))) {
            return;
        }
        String k = String.valueOf(name);
        if (sources != null && !plans.isKeystone(k)) {
            return;
        }
        m.merge(k, 1.0, Double::sum);
        if (sources != null) {
            sources.computeIfAbsent(k, x -> new LinkedHashMap<>()).merge(source, 1.0, Double::sum);
        }
    }

    private static String top(Map<String, Double> m) {
        String best = null;
        double top = -1;
        for (Map.Entry<String, Double> e : m.entrySet()) {
            if (e.getValue() > top) {
                top = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ the user's styles

    @SuppressWarnings("unchecked")
    public List<Style> userStyles(String champion) {
        List<Style> out = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT id, campeao, dados FROM estilo_jogo WHERE campeao = ? ORDER BY id", champion)) {
            try {
                Map<String, Object> d = JSON.readValue(String.valueOf(row.get("dados")), Map.class);
                Style s = new Style();
                s.origin = "usuario";
                s.champion = String.valueOf(row.get("campeao"));
                s.key = "usuario:" + row.get("id");
                s.lane = (String) d.get("rota");
                s.purpose = (String) d.get("proposito");
                s.posture = (String) d.getOrDefault("postura", "padrao");
                s.keystone = (String) d.get("essencial");
                s.secondary = (String) d.get("secundaria");
                s.plan = (String) d.get("plano");
                s.planName = s.plan == null ? null : planName(s.plan);
                s.name = d.get("nome") != null ? String.valueOf(d.get("nome")) : "Estilo " + row.get("id");
                out.add(s);
            } catch (IOException e) {
                // skip
            }
        }
        return out;
    }

    public Style saveUserStyle(String champion, Map<String, Object> data) {
        if (profiles.of(champion) == null) {
            throw new IllegalArgumentException("Campeão desconhecido: " + champion + ".");
        }
        Object plan = data.get("plano");
        if (plan != null && !plans.known(String.valueOf(plan))) {
            throw new IllegalArgumentException("Plano de jogo desconhecido: " + plan + ".");
        }
        try {
            jdbc.update("INSERT INTO estilo_jogo (campeao, dados, criado_em) VALUES (?, ?, ?)", profiles.of(champion).name,
                    JSON.writeValueAsString(data), java.time.Instant.now().toString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        long id = jdbc.queryForObject("SELECT MAX(id) FROM estilo_jogo", Long.class);
        return find(profiles.of(champion).name, "usuario:" + id);
    }

    public void deleteUserStyle(long id) {
        jdbc.update("DELETE FROM estilo_jogo WHERE id = ?", id);
    }
}
