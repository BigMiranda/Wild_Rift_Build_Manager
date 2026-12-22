package com.ornnplanner.arena.league;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ai.PolicyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Measures again, on the validation bank, the league AIs in use whose matrix was fought with older fight rules
 * ({@link LeagueModel#FIGHT_RULES}). It trains nothing: the new matrix only takes the old one's place where the
 * automatic brain and the hierarchy read the newest. What is done stays, so a stopped job goes on from there.
 */
@Service
public class LeagueRevalidation {

    private static final Logger log = LoggerFactory.getLogger(LeagueRevalidation.class);

    private final LeagueService league;
    private final LeagueHierarchy hierarchy;
    private final PolicyRepository policies;

    private volatile boolean stop;
    private volatile State state = new State();

    public LeagueRevalidation(LeagueService league, LeagueHierarchy hierarchy, PolicyRepository policies) {
        this.league = league;
        this.hierarchy = hierarchy;
        this.policies = policies;
    }

    /** The job: banks (a champion's, or a class's rotation) done and in all; how the AIs stand against the tactical rules. */
    public static class State {
        public volatile boolean running;
        public volatile int done;
        public volatile int total;
        public volatile String current;
        /** Matrices saved, and how many of them put the AI below the tactical rules. */
        public volatile int measured;
        public volatile int below;
        public volatile String error;
    }

    public State state() {
        return state;
    }

    /** What is still of older rules: who plays the bank (a champion, "*|class:X" for a class's rotation) -> the AIs to measure. */
    Map<String, List<PolicyRepository.Record>> stale() {
        Map<Long, PolicyRepository.Record> inUse = new LinkedHashMap<>();
        for (PolicyRepository.Record r : policies.list(null)) {
            PolicyRepository.Record now = inUse.containsKey(r.id) || !"liga".equals(r.objective) ? null : hierarchy.inUse(r.champion);
            if (now != null && "liga".equals(now.objective)) {
                inUse.put(now.id, now);
            }
        }
        Map<String, LeagueService.Saved> newest = new LinkedHashMap<>();
        for (LeagueService.Saved s : league.matrices()) {
            if (s.policyId != null && inUse.containsKey(s.policyId)) {
                newest.putIfAbsent(s.policyId + "|" + s.champion.toLowerCase(), s);
            }
        }
        Map<String, List<PolicyRepository.Record>> out = new TreeMap<>();
        for (LeagueService.Saved s : newest.values()) {
            if (s.matrix == null || s.matrix.rules < LeagueModel.FIGHT_RULES) {
                PolicyRepository.Record r = inUse.get(s.policyId);
                String who = "*".equals(s.champion) ? "*|" + r.champion : s.champion;
                out.computeIfAbsent(who, k -> new ArrayList<>()).add(r);
            }
        }
        return out;
    }

    /** Starts it in its own thread (nothing old = it ends at once); asked again while it runs, only tells how it goes. */
    public synchronized State start(int threads) {
        if (state.running) {
            return state;
        }
        Map<String, List<PolicyRepository.Record>> work = stale();
        State s = new State();
        s.total = work.size();
        state = s;
        stop = false;
        if (work.isEmpty()) {
            return s;
        }
        s.running = true;
        int n = threads > 0 ? threads : Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
        Thread t = new Thread(() -> run(work, n, s), "ias-remedir");
        t.setDaemon(true);
        t.start();
        return s;
    }

    public void stop() {
        stop = true;
    }

    void run(Map<String, List<PolicyRepository.Record>> work, int threads, State s) {
        try {
            for (Map.Entry<String, List<PolicyRepository.Record>> e : work.entrySet()) {
                if (stop) {
                    break;
                }
                boolean rotation = e.getKey().startsWith("*|");
                String owner = rotation ? e.getKey().substring(2) : e.getKey();
                s.current = owner;
                List<String> players = league.players(owner);
                List<Function<Arena.Input, Arena.Input>> brains = new ArrayList<>();
                e.getValue().forEach(r -> brains.add(hierarchy.brain(r)));
                long t0 = System.nanoTime();
                List<LeagueModel.Matrix> l = league.validateMany(brains, league.bank(players), threads, new LeagueService.Progress() {
                    @Override
                    public void done(int fights, int total) {
                    }

                    @Override
                    public boolean cancelled() {
                        return stop;
                    }
                });
                if (stop) {
                    break;   // a bank cut short is not a measure
                }
                double sec = (System.nanoTime() - t0) / 1e9 / l.size();
                for (int i = 0; i < l.size(); i++) {
                    PolicyRepository.Record r = e.getValue().get(i);
                    LeagueModel.Matrix m = l.get(i);
                    league.save(r.id, r.champion, rotation ? "*" : owner, league.bankKey(players), m, sec);
                    s.measured++;
                    if (m.mean < m.tacticalMean) {
                        s.below++;
                    }
                }
                s.done++;
            }
        } catch (RuntimeException ex) {
            log.warn("Remedição das IAs", ex);
            s.error = String.valueOf(ex.getMessage());
        } finally {
            s.running = false;
            s.current = null;
        }
    }
}
