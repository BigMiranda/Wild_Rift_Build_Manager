package com.ornnplanner.arena.league;

import com.ornnplanner.arena.ArenaModel;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rodada 30: the reward of a team fight for the player at {@code me} (treino_liga_time_&lt;patch&gt;.yml ›
 * recompensa_time): the team wins, it stays alive, and its part by role, as a share of its team (0..1). Pure.
 * <ul>
 *   <li>vitoria: the team won; viveu: it ended alive;</li>
 *   <li>absorvido: its share of the damage its team took (the front line's work);</li>
 *   <li>controle: the time the enemies spent under control over the fight's length (the team's, not attributed to who
 *     applied it: the fight records the spans, not their author);</li>
 *   <li>dano_vivo: its share of the damage its team dealt, only when it ended alive;</li>
 *   <li>cuidado: its share of the healing and shields its team gave to allies;</li>
 *   <li>carregador_vivo: the team's carry (most Attack Damage + Ability Power at the start) ended alive, when it is not
 *     the player itself (the support's purpose: keep the marksman alive).</li>
 * </ul>
 */
public final class TeamReward {

    private TeamReward() {
    }

    public static Map<String, Double> terms(ArenaModel.Result r, int me, double limit) {
        ArenaModel.FighterStats f = r.fighters.get(me);
        int team = f.team;
        double taken = 0;
        double dealt = 0;
        double care = 0;
        double control = 0;
        int carry = -1;
        double carryPower = -1;
        for (int i = 0; i < r.fighters.size(); i++) {
            ArenaModel.FighterStats x = r.fighters.get(i);
            if (x.team != team) {
                for (double[] s : x.controlSpans) {
                    control += Math.max(0, Math.min(s[1], r.duration) - s[0]);
                }
                continue;
            }
            taken += x.taken;
            dealt += x.dealt;
            care += x.care.healAllies + x.care.shieldGivenAllies;
            double power = x.startStats.getOrDefault("Attack Damage", 0.0) + x.startStats.getOrDefault("Ability Power", 0.0);
            if (power > carryPower + 1e-9) {
                carryPower = power;
                carry = i;
            }
        }
        boolean alive = f.deathTime == null;
        Map<String, Double> t = new LinkedHashMap<>();
        t.put("vitoria", r.winner == team ? 1.0 : 0.0);
        t.put("viveu", alive ? 1.0 : 0.0);
        t.put("absorvido", taken > 0 ? f.taken / taken : 0.0);
        t.put("controle", control / Math.max(1, limit));
        t.put("dano_vivo", alive && dealt > 0 ? f.dealt / dealt : 0.0);
        t.put("cuidado", care > 0 ? (f.care.healAllies + f.care.shieldGivenAllies) / care : 0.0);
        t.put("carregador_vivo", carry >= 0 && carry != me && r.fighters.get(carry).deathTime == null ? 1.0 : 0.0);
        return t;
    }

    /** The weighted sum of the terms (unknown weights count zero). */
    public static double score(ArenaModel.Result r, int me, double limit, Map<String, Double> weights) {
        Map<String, Double> t = terms(r, me, limit);
        double out = 0;
        for (Map.Entry<String, Double> w : weights.entrySet()) {
            out += w.getValue() * t.getOrDefault(w.getKey(), 0.0);
        }
        return out;
    }
}
