package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.progressao.ProgressionModel;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.learn.Samples;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.arena.ArenaSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Rodada 23, part 2: "Qual a melhor forma de jogar agora?". For an ally of the live game, each option is valued for the
 * TEAM in gold equivalent ({@code situacoes_<patch>.yml}). The fight options (fight, run, stall, farm and leave) are the
 * Arena on the full map from the positions, health, items and spells told, the ally being the league's AI ({@code auto})
 * with the requested style; nothing else changes between them. The other two are counts: dying fast to be back before the
 * next objective, and dying to the tower or minions so a valuable kill is not given. Every sentence has its number.
 */
@Service
public class SituationService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** One player of the live game as the situation reads it. */
    public static class Player {
        public String champion;
        public int team;
        public List<Long> items = new ArrayList<>();
        public Integer level;
        public int kills;
        public int deaths;
        public Double x;
        public Double y;
        public double hp = 1;
        public boolean noFlash;
        public boolean noUlt;
    }

    /** The situation: the ten players (team 0 = the ally's side), the ally, the second, the objectives taken (kind -> last second). */
    public static class Request {
        public List<Player> players = new ArrayList<>();
        public int ally;
        public double second;
        public Map<String, Double> taken = new LinkedHashMap<>();
        public int seeds;
        /** Rodada 27: the ally side's gold minus the enemies' now (null: unknown, read as even). */
        public Double goldDiff;
    }

    public static class Option {
        public String key;
        public String name;
        public double value;
        public boolean applies = true;
        public String why;
        public Map<String, Double> measures = new LinkedHashMap<>();
        /**
         * Rodada 27, part 2: the predicted WPA, the change in the side's win probability the option's gold equivalent
         * makes now (the simulator's w on gold and minute); null when no model was fitted.
         */
        public Double wpa;
    }

    public static class Answer {
        public List<Option> options = new ArrayList<>();
        public String confidence;
        public List<String> notes = new ArrayList<>();
        public int fights;
    }

    private final Map<String, Object> seed;
    private final Map<String, Object> macro;
    private final ArenaService arena;
    private final LeagueService league;
    private final ProgressionService progression;

    @SuppressWarnings("unchecked")
    public SituationService(@Value("${planner.seed.situations:classpath:seed/situacoes_7_3f.yml}") Resource file,
                            @Value("${planner.seed.macro:classpath:seed/macro_7_3h.yml}") Resource macroFile, ArenaService arena,
                            @Lazy LeagueService league, @Lazy ProgressionService progression) {
        try (InputStream in = file.getInputStream(); InputStream m = macroFile.getInputStream()) {
            this.seed = new Yaml().load(in);
            this.macro = new Yaml().load(m);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.arena = arena;
        this.league = league;
        this.progression = progression;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    private double num(Map<String, Object> m, String k, double d) {
        Object o = m.get(k);
        return o instanceof Number ? ((Number) o).doubleValue() : d;
    }

    /** The seconds dead at a level (macro_<patch>.yml › renascer_base + renascer_por_nivel x level). */
    public double respawn(int level) {
        return num(macro, "renascer_base", 6) + num(macro, "renascer_por_nivel", 2.5) * level;
    }

    /** A kill's gold on a champion of this score (the base plus the streak's bounty, estimated by the KDA). */
    public double killGold(Player p) {
        Map<String, Object> v = map(seed.get("valor"));
        int streak = Math.max(0, p.kills - p.deaths - 2);
        return num(v, "abate_base", 300) + Math.min(num(v, "recompensa_max", 500), streak * num(v, "recompensa_por_abate_seguido", 60));
    }

    /** The next objective: {key, seconds until it is up} (the seed's objective times; the taken ones respawn). */
    Object[] nextObjective(Request r, Map<String, Object> rules) {
        Object[] best = null;
        String[] keys = {"dragao", "barao", "arauto"};
        for (String k : keys) {
            double at;
            if ("arauto".equals(k)) {
                if (r.taken.containsKey(k) || r.second >= 690) {
                    continue;
                }
                at = 360;
            } else {
                Map<String, Object> o = map(map(rules.get(k)));
                double appears = val(o.get("aparece"), "barao".equals(k) ? 660 : 360);
                double back = val(o.get("renasce"), "barao".equals(k) ? 210 : 255);
                at = r.taken.containsKey(k) ? r.taken.get(k) + back : appears;
            }
            double in = Math.max(0, at - r.second);
            if (best == null || in < (double) best[1]) {
                best = new Object[] {k, in};
            }
        }
        return best;
    }

    private static double val(Object o, double d) {
        if (o instanceof Number) {
            return ((Number) o).doubleValue();
        }
        if (o instanceof Map && ((Map<?, ?>) o).get("valor") instanceof Number) {
            return ((Number) ((Map<?, ?>) o).get("valor")).doubleValue();
        }
        return d;
    }

    /** The answer for the request's ally (see the class). */
    @SuppressWarnings("unchecked")
    public Answer evaluate(Request r) {
        Answer a = new Answer();
        Player me = r.players.get(r.ally);
        if (me.x == null || me.y == null) {
            throw new IllegalArgumentException("Posicione o aliado no mapa.");
        }
        double minute = Math.max(1, r.second / 60);
        double radius = num(seed, "raio", 2600);
        int seeds = r.seeds > 0 ? r.seeds : (int) num(seed, "sementes", 3);
        Map<String, Object> v = map(seed.get("valor"));
        List<Integer> near = new ArrayList<>();
        for (int i = 0; i < r.players.size(); i++) {
            Player p = r.players.get(i);
            if (p.champion != null && p.x != null && p.y != null && Math.hypot(p.x - me.x, p.y - me.y) <= radius) {
                near.add(i);
            }
        }
        boolean lowInfo = r.players.stream().anyMatch(p -> p.champion != null && (p.x == null || p.items.isEmpty()));
        boolean lowSheet = false;
        Map<String, Object> kits = map(arena.kits().get("campeoes"));
        List<Object> low = (List<Object>) map(seed.get("confianca")).getOrDefault("fichas_baixas", List.of("C", "D"));
        for (int i : near) {
            Object q = map(kits.get(r.players.get(i).champion)).get("qualidade");
            if (q == null || low.contains(String.valueOf(q))) {
                lowSheet = true;
            }
        }
        List<Integer> foes = new ArrayList<>();
        near.forEach(i -> {
            if (r.players.get(i).team != me.team) {
                foes.add(i);
            }
        });
        if (foes.isEmpty()) {
            a.notes.add("Nenhum inimigo a até " + (int) radius + " do aliado: as lutas medem o aliado sozinho.");
        }
        int level = me.level != null ? me.level : levelAt(minute);
        double dead = respawn(level);
        double deathCost = num(v, "segundo_morto", 2.5) * dead;
        double myBounty = killGold(me);
        // the fight options
        double pDeathMax = 0;
        Map<String, Object> options = map(seed.get("opcoes"));
        for (Map.Entry<String, Object> e : options.entrySet()) {
            Map<String, Object> o = map(e.getValue());
            if (o.get("estilo") == null) {
                continue;
            }
            Option op = new Option();
            op.key = e.getKey();
            op.name = String.valueOf(o.getOrDefault("nome", e.getKey()));
            double sum = 0;
            double deaths = 0;
            double kills = 0;
            double held = 0;
            double farmed = 0;
            for (int s = 0; s < seeds; s++) {
                Map<String, Double> m = fight(r, near, String.valueOf(o.get("estilo")), num(o, "duracao", 15), minute, s);

                a.fights++;
                deaths += m.get("morreu");
                kills += m.get("abates_ouro");
                held += m.get("segura");
                farmed += m.get("morreu") > 0 ? 0 : 1;
                sum += m.get("abates_ouro") - m.get("morreu") * (deathCost + myBounty) + m.get("segura") * num(v, "inimigo_preso_por_s", 6)
                        + ("farmar".equals(e.getKey()) && m.get("morreu") == 0 ? num(v, "onda", 180) : 0);
            }
            double pDeath = deaths / seeds;
            pDeathMax = Math.max(pDeathMax, "fugir".equals(e.getKey()) || "lutar".equals(e.getKey()) ? pDeath : 0);
            op.value = sum / seeds;
            op.measures.put("chance_de_morrer", pDeath);
            op.measures.put("ouro_de_abates", kills / seeds);
            op.measures.put("inimigos_x_s", held / seeds);

            op.why = String.format(Locale.ROOT, "%s: morre em %.0f%% das lutas (custa %.0f de ouro: %.0f s morto + o abate de %.0f), abates valem %.0f, segura %.1f inimigos x s",
                    op.name, 100 * pDeath, deathCost + myBounty, dead, myBounty, kills / seeds, held / seeds);
            if ("farmar".equals(e.getKey())) {
                op.why += String.format(Locale.ROOT, ", pega a onda (%.0f) em %.0f%%", num(v, "onda", 180), 100 * farmed / seeds);
            }
            a.options.add(op);
        }
        // die fast: back before the next objective
        Object[] next = nextObjective(r, map(arena.riftRules().map("objetivos")));
        double probable = num(v, "morte_provavel", 0.6);
        Option fast = new Option();
        fast.key = "morrer_rapido";
        fast.name = String.valueOf(map(options.get("morrer_rapido")).getOrDefault("nome", "morrer rápido"));
        if (next != null) {
            String obj = (String) next[0];
            double in = (double) next[1];
            double objValue = num(map(v.get("objetivos")), obj, 600);
            boolean back = dead < in;
            fast.value = (back ? objValue / 5 : -objValue / 5) - myBounty;
            fast.applies = pDeathMax >= probable;
            fast.why = String.format(Locale.ROOT, "morrer agora: renasce aos %s, %s do %s (%s em %.0f s)%s",
                    mmss(r.second + dead), back ? String.format(Locale.ROOT, "%.0f s antes", in - dead) : String.format(Locale.ROOT, "%.0f s depois", dead - in),
                    obj, obj, in, fast.applies ? "" : String.format(Locale.ROOT, "; a morte não é provável (%.0f%% < %.0f%%)", 100 * pDeathMax, 100 * probable));
            fast.measures.put("renasce_em", dead);
            fast.measures.put("objetivo_em", in);
        }
        a.options.add(fast);
        // die to the tower or minions: the kill is not given to whoever would take it
        Option tower = new Option();
        tower.key = "morrer_torre";
        tower.name = String.valueOf(map(options.get("morrer_torre")).getOrDefault("nome", "morrer para a torre ou para tropas"));
        Player killer = null;
        for (int i : foes) {
            Player p = r.players.get(i);
            if (killer == null || p.kills - p.deaths > killer.kills - killer.deaths) {
                killer = p;
            }
        }
        tower.value = -deathCost;
        tower.applies = pDeathMax >= probable;
        tower.why = killer == null ? "sem inimigo perto: não há abate a negar"
                : String.format(Locale.ROOT, "morrer para a torre ou para tropas: não entrega o abate (%.0f de ouro) e a participação ao %s (%d/%d)%s",
                        myBounty, killer.champion, killer.kills, killer.deaths, "; o valor do abate é estimado pelo KDA (sem a recompensa visível)");
        tower.measures.put("abate_negado", myBounty);
        a.options.add(tower);
        winValue(r, a);
        a.options.sort(Comparator.comparing((Option o) -> !o.applies).thenComparingDouble(o -> o.wpa != null ? -o.wpa : -o.value));
        a.confidence = lowSheet || lowInfo ? "baixa" + (lowSheet ? " (fichas de geometria EST)" : "") + (lowInfo ? " (falta posição ou itens)" : "") : "média";
        a.notes.add("\"sem ultimate\" ainda não tira a ultimate da IA nas lutas: só o Flash sai dos feitiços.");
        return a;
    }

    private org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.winprob.WinProbabilityService> winProbability;

    @org.springframework.beans.factory.annotation.Autowired
    void setWinProbability(org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.winprob.WinProbabilityService> w) {
        this.winProbability = w;
    }

    /**
     * Rodada 27, part 2: each option's value as the predicted WPA in place of the gold equivalent: w(gold difference +
     * the option's gold, minute) - w(gold difference, minute), the simulator's w reduced to gold and minute. The order
     * does not change (w grows with gold at a fixed minute); the number now says how much chance of winning it is.
     */
    void winValue(Request r, Answer a) {
        com.ornnplanner.arena.winprob.WinProbabilityService wp = winProbability == null ? null : winProbability.getIfAvailable();
        com.ornnplanner.arena.winprob.WinModel m = wp == null ? null : wp.reducedModel();
        if (m == null) {
            return;
        }
        double minute = r.second / 60;
        double d0 = r.goldDiff == null ? 0 : r.goldDiff;
        double now = m.predict(com.ornnplanner.arena.winprob.WinFeatures.reduced(d0, minute));
        for (Option o : a.options) {
            o.wpa = m.predict(com.ornnplanner.arena.winprob.WinFeatures.reduced(d0 + o.value, minute)) - now;
            o.measures.put("wpa", o.wpa);
        }
        a.notes.add(String.format(Locale.ROOT, "Valor em %% de vitória (WPA previsto): a chance do time agora é %.0f%%%s; o ouro equivalente de cada opção "
                + "mudaria essa chance pelo w do simulador (ouro e minuto). Associação no simulador, não garantia.", now * 100,
                r.goldDiff == null ? " (sem a diferença de ouro, lida como empate)" : ""));
    }

    /** One local fight: the near champions on the full map, the ally with the style; the ally's outcome. */
    Map<String, Double> fight(Request r, List<Integer> near, String style, double duration, double minute, int s) {
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.duration = duration;
        sc.rift = new ArenaModel.RiftOptions();
        sc.rift.minute = minute;
        sc.rift.minions = false;
        sc.rift.towers = true;
        sc.rift.jungle = false;
        sc.rift.plants = false;
        sc.rift.objectives = false;
        sc.rift.vision = false;
        int allyAt = -1;
        List<Player> who = new ArrayList<>();
        for (int i : near) {
            Player p = r.players.get(i);
            ArenaSetup.Slot slot = new ArenaSetup.Slot();
            slot.team = p.team;
            BuildData.Build b = JSON.convertValue(league.base(p.champion), BuildData.Build.class);
            b.id = null;
            if (p.noFlash && b.spells != null) {
                b.spells = new ArrayList<>(b.spells);
                b.spells.remove("Flash");
            }
            slot.build = b;
            slot.minute = minute;
            slot.holdItems = p.items.isEmpty() ? likely(p.champion, minute) : new ArrayList<>(p.items);
            slot.brain = "auto";
            // a spot told inside a wall goes to the nearest free one
            double[] at = arena.riftMap().free(p.x + (s == 0 ? 0 : (s % 2 == 0 ? 40 : -40)), p.y + (s == 0 ? 0 : (s % 3 == 0 ? 40 : -30)));
            slot.x = at[0];
            slot.y = at[1];
            slot.startHealth = Math.max(0.05, Math.min(1, p.hp));
            if (p.noUlt) {
                slot.priority = new ArrayList<>(List.of("3", "1", "2"));
            }
            if (i == r.ally) {
                allyAt = sc.fighters.size();
            }
            sc.fighters.add(slot);
            who.add(p);
        }
        List<Arena.Input> inputs = arena.prepareSlots(sc);
        inputs.get(allyAt).style = style;
        List<Samples.Fight> rows = java.util.Collections.synchronizedList(new ArrayList<>());
        ArenaModel.Result res = arena.runMeasured(inputs, sc, rows::add);
        Player me = r.players.get(r.ally);
        Map<String, Double> out = new LinkedHashMap<>();
        Samples.Fight mine = rows.stream().filter(x -> x.team == me.team && me.champion.equals(x.champion)).findFirst().orElse(null);
        double len = mine == null ? duration : mine.measures.getOrDefault("duracao", duration);
        // death from the result (a fight shorter than 1 s gives no rows: a low ally can fall at once)
        boolean died = allyAt < res.fighters.size() ? res.fighters.get(allyAt).health <= 0 : mine != null && !mine.survived;
        out.put("morreu", died ? 1.0 : 0.0);
        out.put("segura", mine == null ? 0 : mine.measures.getOrDefault("segura", 0.0));
        double gold = 0;
        for (int k = 0; k < res.fighters.size() && k < who.size(); k++) {
            if (who.get(k).team != me.team && res.fighters.get(k).health <= 0) {
                gold += killGold(who.get(k));
            }
        }
        out.put("abates_ouro", gold);
        out.put("duracao", len);

        return out;
    }

    private List<Long> likely(String champion, double minute) {
        try {
            List<ProgressionModel.Sample> s = progression.sample(champion, List.of(), List.of(), List.of(), null, minute, 1, 7);
            return s.isEmpty() ? List.of() : new ArrayList<>(s.get(0).items);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /** A level by the minute when the user told none (EST: ~level 1 + minute x 0.65, up to 15). */
    static int levelAt(double minute) {
        return (int) Math.max(1, Math.min(15, Math.round(1 + minute * 0.65)));
    }

    static String mmss(double s) {
        int t = (int) Math.round(s);
        return String.format(Locale.ROOT, "%d:%02d", t / 60, t % 60);
    }
}
