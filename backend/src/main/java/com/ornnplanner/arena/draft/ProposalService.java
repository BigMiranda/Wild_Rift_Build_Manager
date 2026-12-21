package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.progressao.ProgressionModel;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.arena.purpose.PurposeModel;
import com.ornnplanner.arena.purpose.PurposeService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.seed.RuneCatalog;
import com.ornnplanner.service.PlannerService;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Rodada 29, part 5: proposals of build changes near a real match's build, for one player (the user's by default).
 *
 * <p>The candidates, by kind, all in the match's context (its real enemies, the player's items held):
 * <ul>
 *   <li><b>item</b>: one finished item swapped for what the natural progression (Rodada 19: the Discovery's, saved, meta
 *   and guide builds) buys next holding the others, against these enemies; only the calculator's pool (finished,
 *   upgraded items, no boots);</li>
 *   <li><b>bota</b>: other boots, the same way;</li>
 *   <li><b>ultimos</b>: the last two items replaced by a pair (the first by the progression after the others, the second
 *   after the first), as the Ornn case of Rodada 22;</li>
 *   <li><b>ordem</b>: the same build with the last two items bought in the other order;</li>
 *   <li><b>essencial</b> and <b>secundaria</b>: the keystone and the secondary rune the champion's Discovery kits and
 *   saved builds use most.</li>
 * </ul>
 * Item candidates are read by the purpose (Rodada 22): out of the champion's purpose they only show as "ciência", and only
 * when they beat the best coherent proposal by the science margin (in points of the criterion). Rune and order candidates
 * keep the items, so the purpose does not judge them.
 *
 * <p>Each candidate is the player's variant of part 4 ({@link WhatIfService#variant}), fought in the calibration's team
 * fights (or the lane duel) on the same seeds as the real builds; the ranking is the paired Δ of the side's health left
 * (the duel: the player's), the winner's Δ breaking ties, and the reason is every measure whose interval excludes zero.
 * Rodada 28's answers are not here: that round has not run.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ProposalService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    /** How many candidates of each kind, at most (before the request's cap). */
    static final Map<String, Integer> PER_KIND = new LinkedHashMap<>();

    static {
        PER_KIND.put("ultimos", 3);
        PER_KIND.put("bota", 2);
        PER_KIND.put("item", 4);
        PER_KIND.put("ordem", 1);
        PER_KIND.put("essencial", 2);
        PER_KIND.put("secundaria", 2);
    }

    public static class Request {
        /** The player (null = the user's). */
        public String jogador;
        /** time (the calibration's team fights) | duelo (the lane duel at the minutes). */
        public String modo = "time";
        public int sementes = 3;
        public List<Double> minutos = new ArrayList<>(List.of(6.0, 10.0, 15.0));
        /** Most candidates fought (taken a kind at a time, so every kind is in). */
        public int maximo = 14;
    }

    /** One proposal before it is fought. */
    public static class Candidate {
        public String tipo;
        public String descricao;
        public WhatIfService.Change mudanca;
        /** The progression's probability (items), or the share of the known builds (runes). */
        public double prior;
        /** In the champion's purpose (null = not judged: runes and order keep the items). */
        public Boolean proposito;
        public Double coerencia;
        public String fonte;
    }

    private final JdbcTemplate jdbc;
    private final RealCalibrationService calibration;
    private final WhatIfService whatIf;
    private final ProgressionService progression;
    private final PurposeService purposes;
    private final PlannerService planner;
    private final DiscoveryRepository discovery;
    private final BuildRepository builds;
    private final RuneCatalog runes;
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "propostas");
        t.setDaemon(true);
        return t;
    });
    private final Map<Long, Future<?>> running = new ConcurrentHashMap<>();
    private final Map<Long, AtomicBoolean> cancels = new ConcurrentHashMap<>();

    public ProposalService(JdbcTemplate jdbc, RealCalibrationService calibration, WhatIfService whatIf, ProgressionService progression,
                           PurposeService purposes, PlannerService planner, DiscoveryRepository discovery, BuildRepository builds,
                           RuneCatalog runes) {
        this.jdbc = jdbc;
        this.calibration = calibration;
        this.whatIf = whatIf;
        this.progression = progression;
        this.purposes = purposes;
        this.planner = planner;
        this.discovery = discovery;
        this.builds = builds;
        this.runes = runes;
    }

    // ------------------------------------------------------------------ the candidates

    /** The candidates of a player, a kind at a time, capped by the request. */
    public List<Candidate> candidates(long matchId, Request q) {
        RealCalibrationService.Ready r = calibration.match(matchId);
        RealCalibrationService.Player p = player(r, q.jogador);
        return candidates(r, p, q.maximo);
    }

    List<Candidate> candidates(RealCalibrationService.Ready r, RealCalibrationService.Player p, int max) {
        Map<Long, Model.ItemDef> byId = new LinkedHashMap<>();
        Set<Long> pool = new LinkedHashSet<>();
        for (PlannerService.ItemView i : planner.itemViews()) {
            byId.put(i.id, i);
            if (("aprimorado".equals(i.section) || "evolucao".equals(i.section)) && !i.boots()) {
                pool.add(i.id);   // the calculator's pool: finished, upgraded items, no boots
            }
        }
        List<Long> order = new ArrayList<>(calibration.progressionOrder(r, p));
        List<String> enemies = new ArrayList<>();
        for (RealCalibrationService.Player e : r.players) {
            if (e.team != p.team) {
                enemies.add(e.champion);
            }
        }
        Map<String, List<Candidate>> byKind = new LinkedHashMap<>();
        PER_KIND.keySet().forEach(k -> byKind.put(k, new ArrayList<>()));
        List<Long> items = new ArrayList<>();
        Long boots = null;
        for (Long id : order) {
            if (byId.get(id) != null && byId.get(id).boots()) {
                boots = id;
            } else {
                items.add(id);
            }
        }
        ProgressionModel model = progression.model();
        // one item swapped: the best of each slot first, then the next ones; a new item already proposed for another slot
        // gives way to that slot's next one, so the list is not the same item everywhere
        List<List<Candidate>> perSlot = new ArrayList<>();
        for (Long x : items) {
            List<Long> held = new ArrayList<>(order);
            held.remove(x);
            List<Candidate> slot = new ArrayList<>();
            for (Map.Entry<Long, Double> e : model.next(progression.context(p.champion, held, List.of(), enemies, null)).entrySet()) {
                if (slot.size() >= 4) {
                    break;
                }
                Long y = e.getKey();
                if (!pool.contains(y) || p.items.contains(y)) {
                    continue;
                }
                List<Long> swapped = replace(order, Map.of(x, y));
                slot.add(itemCandidate(p, "item", swapped, byId, e.getValue(),
                        name(byId, y) + " no lugar de " + name(byId, x)));
            }
            perSlot.add(slot);
        }
        Set<String> proposed = new LinkedHashSet<>();
        int[] cursor = new int[perSlot.size()];
        for (int round = 0; round < 4; round++) {
            List<Candidate> level = new ArrayList<>();
            for (int i = 0; i < perSlot.size(); i++) {
                List<Candidate> slot = perSlot.get(i);
                while (cursor[i] < slot.size() && proposed.contains(newItem(slot.get(cursor[i])))) {
                    cursor[i]++;
                }
                if (cursor[i] < slot.size()) {
                    level.add(slot.get(cursor[i]++));
                }
            }
            level.sort(Comparator.comparingDouble((Candidate c) -> -c.prior));
            for (Candidate c : level) {
                if (proposed.add(newItem(c))) {
                    byKind.get("item").add(c);
                }
            }
        }
        // boots
        {
            Map<Long, Double> next = model.next(progression.context(p.champion, items, List.of(), enemies, null));
            for (Map.Entry<Long, Double> e : next.entrySet()) {
                Long y = e.getKey();
                if (byId.get(y) == null || !byId.get(y).boots() || y.equals(boots)) {
                    continue;
                }
                List<Long> swapped = boots == null ? appended(order, y) : replace(order, Map.of(boots, y));
                if (swapped.size() > 6) {
                    break;
                }
                byKind.get("bota").add(itemCandidate(p, "bota", swapped, byId, e.getValue(),
                        boots == null ? name(byId, y) + " (sem bota na leitura)" : name(byId, y) + " no lugar de " + name(byId, boots)));
            }
        }
        // the last two: replaced by a pair, and bought in the other order
        if (items.size() >= 2) {
            Long a = items.get(items.size() - 2);
            Long b = items.get(items.size() - 1);
            List<Long> held = new ArrayList<>(order);
            held.remove(a);
            held.remove(b);
            List<Candidate> pairs = new ArrayList<>();
            Set<Set<Long>> seen = new LinkedHashSet<>();
            int firsts = 0;
            for (Map.Entry<Long, Double> e1 : model.next(progression.context(p.champion, held, List.of(), enemies, null)).entrySet()) {
                Long y1 = e1.getKey();
                if (!pool.contains(y1) || p.items.contains(y1)) {
                    continue;
                }
                if (++firsts > 3) {
                    break;
                }
                List<Long> held2 = new ArrayList<>(held);
                held2.add(y1);
                int seconds = 0;
                for (Map.Entry<Long, Double> e2 : model.next(progression.context(p.champion, held2, List.of(), enemies, null)).entrySet()) {
                    Long y2 = e2.getKey();
                    if (!pool.contains(y2) || p.items.contains(y2) || y2.equals(y1)) {
                        continue;
                    }
                    if (++seconds > 2) {
                        break;
                    }
                    if (!seen.add(Set.of(y1, y2))) {
                        continue;
                    }
                    Map<Long, Long> swap = new LinkedHashMap<>();
                    swap.put(a, y1);
                    swap.put(b, y2);
                    pairs.add(itemCandidate(p, "ultimos", replace(order, swap), byId, e1.getValue() * e2.getValue(),
                            name(byId, y1) + " e " + name(byId, y2) + " no lugar de " + name(byId, a) + " e " + name(byId, b)));
                }
            }
            pairs.sort(Comparator.comparingDouble((Candidate c) -> -c.prior));
            byKind.get("ultimos").addAll(pairs);
            List<Long> swapped = new ArrayList<>(order);
            Collections.swap(swapped, swapped.indexOf(a), swapped.indexOf(b));
            Candidate c = new Candidate();
            c.tipo = "ordem";
            c.mudanca = new WhatIfService.Change();
            c.mudanca.ordem = names(byId, swapped);
            c.prior = 1;
            c.descricao = "a mesma build, com " + name(byId, b) + " antes de " + name(byId, a);
            c.fonte = "a ordem da leitura (" + (p.path != null ? p.pathSource : "estimativa") + ")";
            byKind.get("ordem").add(c);
        }
        // runes: the keystone and the secondary rune of the champion's known builds
        List<String> current = WhatIfService.runeNames(p.page);
        if (current != null && current.size() >= 2 && p.page.keystone != null) {
            Map<String, Double> keystones = new LinkedHashMap<>();
            Map<String, Double> seconds = new LinkedHashMap<>();
            int known = knownRunes(p.champion, keystones, seconds);
            Map<String, RuneCatalog.Rune> catalog = new LinkedHashMap<>();
            runes.catalog().runes.forEach(x -> catalog.put(x.name, x));
            for (Map.Entry<String, Double> e : sorted(keystones)) {
                if (e.getKey().equals(p.page.keystone)) {
                    continue;
                }
                List<String> rs = new ArrayList<>(current);
                rs.set(0, e.getKey());
                byKind.get("essencial").add(runeCandidate("essencial", rs, e.getValue() / known,
                        e.getKey() + " no lugar de " + p.page.keystone, known));
            }
            String sec = p.page.secondaryRune;
            for (Map.Entry<String, Double> e : sorted(seconds)) {
                RuneCatalog.Rune rune = catalog.get(e.getKey());
                if (e.getKey().equals(sec) || rune == null || rune.tree == null || rune.tree.equals(p.page.primary)) {
                    continue;
                }
                List<String> rs = new ArrayList<>(current);
                if (sec != null) {
                    rs.set(rs.size() - 1, e.getKey());
                } else {
                    rs.add(e.getKey());
                }
                byKind.get("secundaria").add(runeCandidate("secundaria", rs, e.getValue() / known,
                        e.getKey() + (sec == null ? " (sem secundária na leitura)" : " no lugar de " + sec), known));
            }
        }
        // a kind at a time, so a small cap still has every kind
        List<Candidate> out = new ArrayList<>();
        for (int i = 0; out.size() < max; i++) {
            boolean any = false;
            for (Map.Entry<String, List<Candidate>> e : byKind.entrySet()) {
                if (i < Math.min(e.getValue().size(), PER_KIND.get(e.getKey())) && out.size() < max) {
                    out.add(e.getValue().get(i));
                    any = true;
                }
            }
            if (!any) {
                break;
            }
        }
        return out;
    }

    /** The item a one-item swap brings in (its description's start). */
    private static String newItem(Candidate c) {
        return c.descricao.substring(0, c.descricao.indexOf(" no lugar de "));
    }

    private Candidate itemCandidate(RealCalibrationService.Player p, String kind, List<Long> order, Map<Long, Model.ItemDef> byId,
                                    double prior, String text) {
        Candidate c = new Candidate();
        c.tipo = kind;
        c.descricao = text;
        c.mudanca = new WhatIfService.Change();
        c.mudanca.itens = names(byId, order);
        c.mudanca.ordem = names(byId, order);
        c.prior = prior;
        c.fonte = "progressão natural (Descoberta, salvas, meta, guias) contra os inimigos da partida";
        PurposeModel.Coherence coh = purposes.coherence(p.champion, order, Set.of());
        if (coh != null) {
            c.proposito = coh.coherent;
            c.coerencia = Math.round(coh.score * 10) / 10.0;
        }
        return c;
    }

    private static Candidate runeCandidate(String kind, List<String> runeNames, double share, String text, int known) {
        Candidate c = new Candidate();
        c.tipo = kind;
        c.descricao = text;
        c.mudanca = new WhatIfService.Change();
        c.mudanca.runas = runeNames;
        c.prior = share;
        c.fonte = "runas das builds conhecidas do campeão (Descoberta e salvas): " + known;
        return c;
    }

    /** The keystones and secondary runes of the champion's Discovery kits and saved builds; returns how many builds. */
    @SuppressWarnings("unchecked")
    int knownRunes(String champion, Map<String, Double> keystones, Map<String, Double> seconds) {
        int n = 0;
        for (DiscoveryRepository.DiscoveryRow row : discovery.discoveries(null)) {
            String champ = row.champion != null ? row.champion : progression.nameOf(row.unitCode);
            if (!"feito".equals(row.status) || row.result == null || !champion.equalsIgnoreCase(champ)) {
                continue;
            }
            Map<String, Object> d;
            try {
                d = (Map<String, Object>) JSON.readValue(row.result, Map.class).get("discovery");
            } catch (IOException e) {
                continue;
            }
            if (d == null) {
                continue;
            }
            List<Object> kits = new ArrayList<>();
            if (d.get("standard") != null) {
                kits.add(d.get("standard"));
            }
            if (d.get("ranked") instanceof List) {
                kits.addAll((List<Object>) d.get("ranked"));
            }
            for (Object o : kits) {
                Object page = o instanceof Map ? ((Map<String, Object>) o).get("runePage") : null;
                if (page instanceof Map) {
                    n++;
                    count(keystones, ((Map<String, Object>) page).get("keystone"));
                    count(seconds, ((Map<String, Object>) page).get("secondaryRune"));
                }
            }
        }
        for (BuildData.Build s : builds.findBuildSummaries()) {
            BuildData.Build b = builds.findBuild(s.id).orElse(null);
            if (b == null || b.unitCode == null || b.runePage == null || !champion.equalsIgnoreCase(progression.nameOf(b.unitCode))) {
                continue;
            }
            n++;
            count(keystones, b.runePage.keystone);
            count(seconds, b.runePage.secondaryRune);
        }
        return Math.max(1, n);
    }

    private static void count(Map<String, Double> m, Object name) {
        if (name != null) {
            m.merge(String.valueOf(name), 1.0, Double::sum);
        }
    }

    private static List<Map.Entry<String, Double>> sorted(Map<String, Double> m) {
        List<Map.Entry<String, Double>> out = new ArrayList<>(m.entrySet());
        out.sort(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
        return out;
    }

    private static List<Long> replace(List<Long> order, Map<Long, Long> swap) {
        List<Long> out = new ArrayList<>();
        for (Long id : order) {
            out.add(swap.getOrDefault(id, id));
        }
        return out;
    }

    private static List<Long> appended(List<Long> order, Long id) {
        List<Long> out = new ArrayList<>(order);
        out.add(id);
        return out;
    }

    private static String name(Map<Long, Model.ItemDef> byId, Long id) {
        Model.ItemDef d = byId.get(id);
        return d == null ? String.valueOf(id) : d.name;
    }

    private static List<String> names(Map<Long, Model.ItemDef> byId, List<Long> ids) {
        List<String> out = new ArrayList<>();
        ids.forEach(id -> out.add(name(byId, id)));
        return out;
    }

    static RealCalibrationService.Player player(RealCalibrationService.Ready r, String key) {
        String k = key != null ? key : r.me;
        return r.players.stream().filter(p -> p.key.equals(k)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Jogador desconhecido: " + k));
    }

    // ------------------------------------------------------------------ the job

    private static void check(Request q) {
        if (q.sementes < 1 || q.sementes > 20) {
            throw new IllegalArgumentException("Sementes: de 1 a 20.");
        }
        if (q.maximo < 1 || q.maximo > 30) {
            throw new IllegalArgumentException("Candidatas: de 1 a 30.");
        }
        if (!List.of("time", "duelo").contains(q.modo)) {
            throw new IllegalArgumentException("Modo das propostas: time ou duelo.");
        }
    }

    private WhatIfService.Request fightOf(Request q, RealCalibrationService.Ready r) {
        WhatIfService.Request w = new WhatIfService.Request();
        w.modo = q.modo;
        w.sementes = q.sementes;
        w.minutos = q.minutos;
        w.jogador = q.jogador != null ? q.jogador : r.me;
        return w;
    }

    private RealCalibrationService.Ready ready(long matchId) {
        RealCalibrationService.Ready r = calibration.match(matchId);
        if (r.skip != null) {
            throw new IllegalArgumentException("Esta partida não pode ser lutada: " + r.skip);
        }
        return r;
    }

    /** The candidates and what fighting them costs, before the job. */
    public Map<String, Object> estimate(long matchId, Request q) {
        check(q);
        RealCalibrationService.Ready r = ready(matchId);
        RealCalibrationService.Player p = player(r, q.jogador);
        List<Candidate> cands = candidates(r, p, q.maximo);
        WhatIfService.Request w = fightOf(q, r);
        long t0 = System.nanoTime();
        whatIf.base(r, w, 0);
        double each = Math.max(0.05, (System.nanoTime() - t0) / 1e9);
        int sims = cands.size() * q.sementes + q.sementes - 1;
        int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jogador", p.key);
        out.put("candidatas", cands);
        out.put("simulacoes", sims);
        out.put("segundos", Math.round(each * sims / Math.min(threads, Math.max(1, sims))));
        return out;
    }

    public Map<String, Object> start(long matchId, Request q) throws IOException {
        check(q);
        RealCalibrationService.Ready r = ready(matchId);
        RealCalibrationService.Player p = player(r, q.jogador);
        q.jogador = p.key;
        List<Candidate> cands = candidates(r, p, q.maximo);
        if (cands.isEmpty()) {
            throw new IllegalArgumentException("Nenhuma candidata para " + p.key + ": a progressão e as builds conhecidas não têm alternativa.");
        }
        String now = now();
        Map<String, Object> pedido = new LinkedHashMap<>(JSON.convertValue(q, Map.class));
        pedido.put("candidatas", cands);
        jdbc.update("INSERT INTO partida_proposta (partida_id, jogador, pedido, estado, feitas, total, parcial, criado_em, atualizado_em) "
                + "VALUES (?, ?, ?, 'rodando', 0, ?, '{}', ?, ?)", matchId, p.key, JSON.writeValueAsString(pedido),
                (cands.size() + 1) * q.sementes, now, now);
        long id = jdbc.queryForObject("SELECT MAX(id) FROM partida_proposta WHERE partida_id = ?", Long.class, matchId);
        submit(id);
        return row(id);
    }

    public Map<String, Object> resume(long id) {
        if (!running.containsKey(id)) {
            jdbc.update("UPDATE partida_proposta SET estado = 'rodando', erro = NULL, atualizado_em = ? WHERE id = ?", now(), id);
            submit(id);
        }
        return row(id);
    }

    public Map<String, Object> cancel(long id) {
        AtomicBoolean c = cancels.get(id);
        if (c != null) {
            c.set(true);
        }
        return row(id);
    }

    private void submit(long id) {
        AtomicBoolean cancel = new AtomicBoolean();
        cancels.put(id, cancel);
        running.put(id, runner.submit(() -> {
            try {
                work(id, cancel);
            } catch (Exception e) {
                jdbc.update("UPDATE partida_proposta SET estado = 'erro', erro = ?, atualizado_em = ? WHERE id = ?",
                        e.getMessage() == null ? e.toString() : e.getMessage(), now(), id);
            } finally {
                running.remove(id);
                cancels.remove(id);
            }
        }));
    }

    /** Fights what is missing (the real builds' runs come from the shared cache), then the result. */
    void work(long id, AtomicBoolean cancel) throws Exception {
        Map<String, Object> row = jdbc.queryForMap("SELECT partida_id, pedido, parcial FROM partida_proposta WHERE id = ?", id);
        long matchId = ((Number) row.get("partida_id")).longValue();
        Map<String, Object> pedido = UserPathService.read(row.get("pedido"));
        Request q = JSON.convertValue(without(pedido, "candidatas"), Request.class);
        List<Candidate> cands = JSON.convertValue(pedido.get("candidatas"), new TypeReference<List<Candidate>>() { });
        Map<String, Map<String, Map<String, Double>>> done = row.get("parcial") == null ? new LinkedHashMap<>()
                : JSON.readValue(String.valueOf(row.get("parcial")), new TypeReference<Map<String, Map<String, Map<String, Double>>>>() { });
        RealCalibrationService.Ready r = ready(matchId);
        WhatIfService.Request w = fightOf(q, r);
        Map<String, RealCalibrationService.Ready> readies = new LinkedHashMap<>();
        readies.put(WhatIfService.REAL, r);
        for (int i = 0; i < cands.size(); i++) {
            RealCalibrationService.Ready v = whatIf.variant(r, Map.of(q.jogador, cands.get(i).mudanca), null);
            readies.put("c" + i, v);
        }
        for (RealCalibrationService.Ready v : readies.values()) {
            for (RealCalibrationService.Player p : v.players) {
                calibration.progressionOrder(v, p);   // filled here, not in the pool's threads
            }
        }
        int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
        ExecutorService pool = Executors.newFixedThreadPool(threads, t -> {
            Thread th = new Thread(t, "propostas-luta");
            th.setDaemon(true);
            return th;
        });
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (Map.Entry<String, RealCalibrationService.Ready> e : readies.entrySet()) {
                for (int s = 0; s < q.sementes; s++) {
                    final int seed = s;
                    final String sc = e.getKey();
                    if (done.containsKey(sc) && done.get(sc).containsKey(String.valueOf(seed))) {
                        continue;
                    }
                    fs.add(pool.submit(() -> {
                        if (cancel.get()) {
                            return null;
                        }
                        Map<String, Double> m = WhatIfService.REAL.equals(sc) ? whatIf.base(r, w, seed) : whatIf.simulate(e.getValue(), w, seed);
                        record(id, done, sc, seed, m);
                        return null;
                    }));
                }
            }
            for (Future<?> f : fs) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        if (cancel.get()) {
            jdbc.update("UPDATE partida_proposta SET estado = 'cancelada', atualizado_em = ? WHERE id = ?", now(), id);
            return;
        }
        Map<String, Object> result = result(r, q, cands, done);
        jdbc.update("UPDATE partida_proposta SET estado = 'pronta', resultado = ?, atualizado_em = ? WHERE id = ?",
                JSON.writeValueAsString(result), now(), id);
    }

    private static Map<String, Object> without(Map<String, Object> m, String key) {
        Map<String, Object> out = new LinkedHashMap<>(m);
        out.remove(key);
        return out;
    }

    private synchronized void record(long id, Map<String, Map<String, Map<String, Double>>> done, String sc, int seed, Map<String, Double> m) {
        done.computeIfAbsent(sc, k -> new TreeMap<>()).put(String.valueOf(seed), m);
        int n = done.values().stream().mapToInt(Map::size).sum();
        try {
            jdbc.update("UPDATE partida_proposta SET parcial = ?, feitas = ?, atualizado_em = ? WHERE id = ?", JSON.writeValueAsString(done), n, now(), id);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ the result

    /** The criterion: the side's health left in the team fights, the player's in the duel. */
    static String criterion(Request q) {
        return "duelo".equals(q.modo) ? q.jogador + ".vida" : "lado.vida";
    }

    /** The measures a reason may cite: the player's and the side's. */
    static boolean cited(String key, String player) {
        return key.startsWith("lado.") || key.startsWith(player + ".");
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> result(RealCalibrationService.Ready r, Request q, List<Candidate> cands,
                               Map<String, Map<String, Map<String, Double>>> done) {
        Map<String, Map<String, Double>> base = done.getOrDefault(WhatIfService.REAL, Map.of());
        String crit = criterion(q);
        List<Map<String, Object>> all = new ArrayList<>();
        for (int i = 0; i < cands.size(); i++) {
            Map<String, Map<String, Double>> runs = done.getOrDefault("c" + i, Map.of());
            Set<String> keys = new java.util.TreeSet<>();
            runs.values().forEach(m -> keys.addAll(m.keySet()));
            Map<String, Object> delta = new LinkedHashMap<>();
            List<Map<String, Object>> reason = new ArrayList<>();
            for (String k : keys) {
                if (!cited(k, q.jogador)) {
                    continue;
                }
                List<Double> d = new ArrayList<>();
                for (Map.Entry<String, Map<String, Double>> e : runs.entrySet()) {
                    Map<String, Double> b = base.get(e.getKey());
                    if (b != null && e.getValue().get(k) != null && b.get(k) != null) {
                        d.add(e.getValue().get(k) - b.get(k));
                    }
                }
                Map<String, Object> s = WhatIfService.summary(d);
                delta.put(k, s);
                List<Double> ic = (List<Double>) s.get("ic");
                if (ic != null && d.size() >= 2 && (ic.get(0) > 0 || ic.get(1) < 0)) {
                    Map<String, Object> why = new LinkedHashMap<>();
                    why.put("medida", k);
                    why.put("media", s.get("media"));
                    why.put("ic", ic);
                    reason.add(why);
                }
            }
            Map<String, Object> c = new LinkedHashMap<>(JSON.convertValue(cands.get(i), Map.class));
            c.put("chave", "c" + i);
            c.put("delta", delta);
            Map<String, Object> main = (Map<String, Object>) delta.getOrDefault(crit, Map.of());
            c.put("criterio", main);
            c.put("motivo", reason);
            all.add(c);
        }
        Comparator<Map<String, Object>> byScore = Comparator.comparingDouble((Map<String, Object> c) -> -mean(c, crit))
                .thenComparingDouble(c -> -mean(c, "lado.vitoria"));
        all.sort(byScore);
        List<Map<String, Object>> natural = new ArrayList<>();
        for (Map<String, Object> c : all) {
            if (!Boolean.FALSE.equals(c.get("proposito"))) {
                natural.add(c);
            }
        }
        double margin = purposes.model().scienceMargin();
        double best = natural.isEmpty() ? 0 : Math.max(0, mean(natural.get(0), crit));
        List<Map<String, Object>> science = new ArrayList<>();
        for (Map<String, Object> c : all) {
            if (Boolean.FALSE.equals(c.get("proposito")) && 100 * mean(c, crit) >= 100 * best + margin) {
                Map<String, Object> s = new LinkedHashMap<>(c);
                s.put("margem", Math.round((100 * (mean(c, crit) - best)) * 10) / 10.0);
                science.add(s);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jogador", q.jogador);
        out.put("modo", q.modo);
        out.put("sementes", q.sementes);
        out.put("criterio", crit);
        out.put("melhores", natural.subList(0, Math.min(3, natural.size())));
        out.put("ciencia", science);
        out.put("margem_ciencia", margin);
        out.put("todas", all);
        out.put("acompanha", whatIf.follows());
        out.put("aviso", "Cada proposta é a build real com uma troca, lutada nas mesmas sementes da build real (Δ pareado). "
                + "Fora do propósito, só entra como ciência, se vencer a melhor coerente por " + Math.round(margin) + " pontos.");
        return out;
    }

    @SuppressWarnings("unchecked")
    private static double mean(Map<String, Object> c, String key) {
        Object d = ((Map<String, Object>) c.getOrDefault("delta", Map.of())).get(key);
        Object m = d instanceof Map ? ((Map<String, Object>) d).get("media") : null;
        return m instanceof Number ? ((Number) m).doubleValue() : Double.NEGATIVE_INFINITY;
    }

    // ------------------------------------------------------------------ the rows

    public Map<String, Object> row(long id) {
        Map<String, Object> r = new LinkedHashMap<>(jdbc.queryForMap("SELECT * FROM partida_proposta WHERE id = ?", id));
        r.put("pedido", UserPathService.read(r.get("pedido")));
        r.put("resultado", UserPathService.read(r.get("resultado")));
        r.remove("parcial");
        if ("rodando".equals(r.get("estado")) && !running.containsKey(id)) {
            r.put("estado", "interrompida");
        }
        return r;
    }

    public List<Map<String, Object>> list(long matchId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long id : jdbc.queryForList("SELECT id FROM partida_proposta WHERE partida_id = ? ORDER BY id DESC", Long.class, matchId)) {
            Map<String, Object> r = row(id);
            r.remove("resultado");
            out.add(r);
        }
        return out;
    }

    public void delete(long id) {
        cancel(id);
        jdbc.update("DELETE FROM partida_proposta WHERE id = ?", id);
    }

    private static String now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
