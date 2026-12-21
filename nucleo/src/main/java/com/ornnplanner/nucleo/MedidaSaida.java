package com.ornnplanner.nucleo;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.SkillLevel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 36: an exit of a guide measured in the browser against one opponent, at a players' level: the k-th fight of a
 * series is the exit's fighter (side 0, ready: its build at the minute, brain, plan and style) against the opponent
 * (side 1), both at the level, the level's draws seeded by k. One fight a call ({@link #one}), so the caller shows
 * progress and can stop between two; {@link #summary} adds the rows up.
 */
public final class MedidaSaida {
    private MedidaSaida() {
    }

    /** The k-th fight's request. {@code exit}: {entrada, duracao?}; {@code opponent}: an input; {@code level}: a level or null. */
    @SuppressWarnings("unchecked")
    public static Pedido request(Object exit, Object opponent, Object level, int k, Pedido seeds) {
        Map<String, Object> e = (Map<String, Object>) exit;
        Arena.Input mine = FightCodec.decArenaInput(e.get("entrada"));
        Arena.Input theirs = FightCodec.decArenaInput(opponent);
        mine.f.team = 0;
        theirs.f.team = 1;
        SkillLevel lv = FightCodec.decSkillLevel(level);
        if (lv != null) {
            mine.skill = lv.withSeed(1000L * k + 1);
            theirs.skill = lv.withSeed(1000L * k + 2);
        }
        Pedido p = new Pedido();
        p.catalog = seeds == null ? null : seeds.catalog;
        p.map = seeds == null ? null : seeds.map;
        p.inputs = new ArrayList<>(List.of(mine, theirs));
        p.duration = e.get("duracao") == null ? 60 : FightCodecBase.dbl(e.get("duracao"));
        p.frames = false;
        return p;
    }

    /** The k-th fight: who won, the health left of each side (share of max), the length, the fingerprint. */
    public static Map<String, Object> one(Object exit, Object opponent, Object level, int k, Pedido seeds) {
        ArenaModel.Result r = request(exit, opponent, level, k, seeds).run();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("k", k);
        row.put("vencedor", r.winner);
        row.put("venceu", r.winner == 0);
        row.put("vidaSaida", share(r, 0));
        row.put("vidaAdversario", share(r, 1));
        row.put("tempo", r.duration);
        row.put("impressao", Impressao.numbers(r));
        return row;
    }

    private static double share(ArenaModel.Result r, int team) {
        double hp = 0;
        double max = 0;
        for (ArenaModel.FighterStats f : r.fighters) {
            if (f.team == team) {
                hp += Math.max(0, f.health);
                max += f.maxHealth;
            }
        }
        return max <= 0 ? 0 : hp / max;
    }

    /** The series: fights, wins, the win rate and the means of health left and length. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> summary(List<Object> rows) {
        int n = rows.size();
        int wins = 0;
        double mine = 0;
        double theirs = 0;
        double time = 0;
        for (Object o : rows) {
            Map<String, Object> r = (Map<String, Object>) o;
            wins += FightCodecBase.bool(r.get("venceu")) ? 1 : 0;
            mine += FightCodecBase.dbl(r.get("vidaSaida"));
            theirs += FightCodecBase.dbl(r.get("vidaAdversario"));
            time += FightCodecBase.dbl(r.get("tempo"));
        }
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("lutas", n);
        s.put("vitorias", wins);
        s.put("taxa", n == 0 ? 0.0 : (double) wins / n);
        s.put("vidaSaida", n == 0 ? 0.0 : mine / n);
        s.put("vidaAdversario", n == 0 ? 0.0 : theirs / n);
        s.put("tempo", n == 0 ? 0.0 : time / n);
        return s;
    }
}
