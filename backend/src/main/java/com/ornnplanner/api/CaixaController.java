package com.ornnplanner.api;

import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.ArenaSetup;
import com.ornnplanner.arena.SkillLevels;
import com.ornnplanner.arena.Arena;
import com.ornnplanner.nucleo.FightCodec;
import com.ornnplanner.nucleo.Json;
import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the box's export reads (Rodada 37, tools/exportar_caixa.py): the fight core's seeds and a scenario's champions
 * already prepared (build, level, items, runes and the brain the app would pick, the AI weights inside), in the core's
 * own JSON, so the browser fights them with nucleo.wasm. Local only.
 */
@RestController
@RequestMapping("/api/caixa")
@Profile("!" + PublicMode.PROFILE)
public class CaixaController {

    private final ArenaService arena;
    private final SkillLevels levels;
    private final com.ornnplanner.service.PlannerService planner;
    private final com.ornnplanner.repo.ReferenceRepository reference;
    private final Map<String, org.springframework.core.io.Resource> plannerSeeds = new LinkedHashMap<>();
    private final com.ornnplanner.arena.guide.GuideService guides;
    private final com.ornnplanner.seed.ChampionCatalog champions;

    public CaixaController(ArenaService arena, SkillLevels levels, com.ornnplanner.service.PlannerService planner,
                           com.ornnplanner.repo.ReferenceRepository reference,
                           com.ornnplanner.arena.guide.GuideService guides, com.ornnplanner.seed.ChampionCatalog championCatalog,
                           @Value("${planner.seed.runes:classpath:seed/runas_7_3h.yml}") Resource runes,
                           @Value("${planner.seed.spells:classpath:seed/feiticos_7_3h.yml}") Resource spells,
                           @Value("${planner.seed.prices}") Resource prices,
                           @Value("${planner.seed.champions:classpath:seed/campeoes_7_3h.yml}") Resource champions,
                           @Value("${planner.seed.itemEffects:classpath:seed/efeitos_itens_7_3h.yml}") Resource itemEffects,
                           @Value("${planner.seed.shopRules:classpath:seed/regras_loja.yml}") Resource shopRules,
                           @Value("${planner.seed.kits:classpath:seed/kits_7_3h.yml}") Resource kits,
                           @Value("${planner.seed.slows:classpath:seed/lentidao_7_3f.yml}") Resource slows,
                           @Value("${planner.seed.objectives:classpath:seed/objetivos_7_3d.yml}") Resource objectives,
                           @Value("${planner.seed.plans:classpath:seed/planos_7_3h.yml}") Resource plans,
                           @Value("${planner.seed.rift:classpath:seed/mapa_7_3d.yml}") Resource rift,
                           com.ornnplanner.arena.AutoBrain auto, com.ornnplanner.arena.ai.PolicyRepository policies,
                           com.ornnplanner.arena.ComboRepository combos) {
        this.arena = arena;
        this.levels = levels;
        this.planner = planner;
        this.reference = reference;
        this.guides = guides;
        this.champions = championCatalog;
        plannerSeeds.put("runas", runes);
        plannerSeeds.put("feiticos", spells);
        plannerSeeds.put("precos", prices);
        plannerSeeds.put("campeoes", champions);
        plannerSeeds.put("efeitos_itens", itemEffects);
        plannerSeeds.put("regras_loja", shopRules);
        plannerSeeds.put("kits", kits);
        plannerSeeds.put("lentidao", slows);
        plannerSeeds.put("objetivos", objectives);
        // Rodada 38, step 3: the Arena's preparation reads the game plans and the full map's geometry too
        plannerSeeds.put("planos", plans);
        plannerSeeds.put("mapa_rift", rift);
        this.auto = auto;
        this.policies = policies;
        this.combos = combos;
    }

    private com.ornnplanner.arena.draft.DraftService draft;

    @org.springframework.beans.factory.annotation.Autowired
    public void setDraft(com.ornnplanner.arena.draft.DraftService draft) {
        this.draft = draft;
    }

    /**
     * Rodada 38, step 5: what the box's draft reads (the core's {@code DraftCaixa}): the seed, every champion as the draft
     * reads it, the imported meta per elo, the measured tables, the calibration, the profiles' labels and the punishments.
     * Simulations and the public meta only: nothing of a real match.
     */
    @GetMapping(value = "/draft", produces = MediaType.APPLICATION_JSON_VALUE)
    public String draftData() throws com.fasterxml.jackson.core.JsonProcessingException {
        return com.ornnplanner.seed.NucleoJson.mapper().writeValueAsString(draft.boxData());
    }

    private final com.ornnplanner.arena.AutoBrain auto;
    private final com.ornnplanner.arena.ai.PolicyRepository policies;
    private final com.ornnplanner.arena.ComboRepository combos;

    /**
     * Rodada 38, step 3: the brains the box's Arena plays. {@code automatico}: per champion with a sheet, what "auto"
     * picks with no scenario of its own ({@code AutoBrain.general}: lane and team fight); {@code ias}: those AIs and the
     * latest accepted of each owner, each as the core's brain tree (built over the default priority, which the browser
     * swaps for the fighter's own) with its owner, version and level; {@code combos}: each champion's active combos
     * ({@code todos}) and the found ones ({@code descobertos}), as the levels read them.
     */
    @GetMapping(value = "/cerebros", produces = MediaType.APPLICATION_JSON_VALUE)
    @SuppressWarnings("unchecked")
    public String brains() {
        Map<String, Object> automatic = new LinkedHashMap<>();
        java.util.Set<Long> ids = new java.util.LinkedHashSet<>();
        Map<String, Object> sheets = (Map<String, Object>) arena.kits().get("campeoes");
        Map<String, Object> all = new LinkedHashMap<>();
        Map<String, Object> found = new LinkedHashMap<>();
        for (String name : sheets.keySet()) {
            Map<String, Object> pair = new LinkedHashMap<>();
            for (boolean team : new boolean[] {false, true}) {
                com.ornnplanner.arena.BrainChoice c = auto.general(name, team);
                pair.put(team ? "equipe" : "rota", FightCodec.encBrainChoice(c));
                if (c.policyId != null) {
                    ids.add(c.policyId);
                }
            }
            automatic.put(name, pair);
            List<Object> a = new ArrayList<>();
            combos.forPolicy(name, null).forEach(x -> a.add(FightCodec.encArenaModelCombo(x)));
            all.put(name, a);
            List<Object> f = new ArrayList<>();
            combos.forPolicy(name, List.of("descoberto")).forEach(x -> f.add(FightCodec.encArenaModelCombo(x)));
            found.put(name, f);
        }
        java.util.Set<String> owners = new java.util.LinkedHashSet<>();
        for (com.ornnplanner.arena.ai.PolicyRepository.Record r : policies.list(null)) {   // newest first per owner and objective
            if (r.accepted && r.compatible() && owners.add(r.champion + "|" + r.objective)) {
                ids.add(r.id);
            }
        }
        Map<String, Object> ais = new LinkedHashMap<>();
        List<String> priority = new Arena.Input().priority;
        for (Long id : ids) {
            policies.find(id).filter(com.ornnplanner.arena.ai.PolicyRepository.Record::compatible).ifPresent(r -> {
                com.ornnplanner.arena.ai.Policy p = r.policy(priority);
                if (com.ornnplanner.arena.ArenaTraining.LEVEL_HINTS.equals(r.level) && r.guidelines != null && !r.guidelines.isEmpty()) {
                    p = new com.ornnplanner.arena.ai.GuidedPolicy((com.ornnplanner.arena.ai.NeuralPolicy) p, r.guidelines);
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("dono", r.champion);
                m.put("versao", r.version);
                m.put("nivel", r.level);
                m.put("politica", com.ornnplanner.nucleo.FightCodecBase.encPolicy(p));
                ais.put(String.valueOf(id), m);
            });
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("automatico", automatic);
        out.put("luta_em_equipe", auto.teamRule());
        out.put("ias", ais);
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("todos", all);
        c.put("descobertos", found);
        out.put("combos", c);
        return Json.write(out, true);
    }

    /**
     * Rodada 38: the planner's data for the browser ({@code nucleoPlanejador}): the seeds it reads, the shop's items,
     * the Living Forge, the XP table, the gold prices and the units, as the app holds them now.
     */
    @GetMapping(value = "/planejador", produces = MediaType.APPLICATION_JSON_VALUE)
    public String plannerTree() {
        Map<String, Object> seeds = new LinkedHashMap<>();
        plannerSeeds.forEach((k, r) -> seeds.put(k, com.ornnplanner.seed.SeedYaml.load(r)));
        seeds.put("retratos", new LinkedHashMap<String, Object>(com.ornnplanner.seed.ChampionCatalog.icons()));
        Map<String, com.ornnplanner.engine.Model.UnitProfile> units = new LinkedHashMap<>();
        reference.findUnits().forEach(u -> units.put(u.code, u));
        return Json.write(com.ornnplanner.nucleo.Planejador.tree(seeds, planner.referenceData(), units), true);
    }

    /**
     * Rodada 38: every champion as a guide reads it in a match (class, subclasses, damage type, mechanics and its threat
     * profile in the lane, already read), so the box answers a guide's conditions in the browser
     * ({@code guideShape.answers}, the same rule as {@code GuideService.answers}).
     */
    @GetMapping("/inimigos")
    public List<com.ornnplanner.arena.guide.Guide.Enemy> enemies() {
        java.util.function.Function<String, List<String>> reader = guides.profileReader();
        List<com.ornnplanner.arena.guide.Guide.Enemy> out = new ArrayList<>();
        for (Map<String, Object> c : champions.summaries()) {
            String name = String.valueOf(c.get("nome"));
            com.ornnplanner.arena.guide.Guide.Enemy e = guides.enemyOfChampion(name);
            e.profile = reader == null ? List.of() : new ArrayList<>(reader.apply(name));
            out.add(e);
        }
        return out;
    }

    /** {catalogo, mapa} (what nucleoSementes takes) and {niveis}: the players' levels, each as the core reads it. */
    @GetMapping(value = "/sementes", produces = MediaType.APPLICATION_JSON_VALUE)
    public String seeds() {
        Map<String, Object> out = new LinkedHashMap<>(arena.coreSeeds());
        Map<String, Object> byKey = new LinkedHashMap<>();
        for (String k : levels.keys()) {
            byKey.put(k, FightCodec.encSkillLevel(levels.get(k)));
        }
        out.put("niveis", byKey);
        return Json.write(out, true);
    }

    @PostMapping(value = "/entradas", produces = MediaType.APPLICATION_JSON_VALUE)
    public String inputs(@RequestBody ArenaSetup.Scenario scenario) {
        List<Object> out = new ArrayList<>();
        for (Arena.Input in : arena.prepareSlots(scenario)) {
            out.add(FightCodec.encArenaInput(in));
        }
        return Json.write(out, true);
    }
}
