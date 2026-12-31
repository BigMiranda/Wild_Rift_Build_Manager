package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ornnplanner.seed.RuneBook;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What the live reader sees on the phone ({@code tools/aovivo/seguir.py}, docs/ao-vivo-celular.md) and how it goes into the
 * followed match. Pure. Only what changed from one reading to the next is written: whatever the user corrects by hand
 * stays, until the game itself shows something else there.
 */
public final class LiveReading {

    private LiveReading() {
    }

    /** One reading, whole. "nos" = the user's team, "eles" = the opponents; the rows are the draft's pick order. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Reading {
        /** Which draft of this run of the reader: another number, another match. */
        public int n;
        /** draft | carregamento | partida | fora. */
        public String etapa;
        /** previa | bans | escolhas | preparo. */
        public String fase;
        /** nos | eles: who picks first; null = not seen. */
        public String primeira;
        /** The user's row in the draft. */
        public Integer eu;
        /** The user's lane on the loading screen. */
        public String rota;
        public Map<String, Team> times = new LinkedHashMap<>();
        /** The opponents' champions shown and not confirmed, by row. */
        public List<String> previas = new ArrayList<>();
        /** The allies' ones the opponents see too: only of who picks in the user's team's turn. What only allies see is never told. */
        public List<String> nossas = new ArrayList<>();
        public Map<String, List<Card>> cartas;
        public Clock relogio;
        /** Where the phone's screen is looked at: janela (scrcpy's window on this PC) | cabo (adb). */
        public String fonte;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Team {
        public List<String> bans = new ArrayList<>();
        public List<String> picks = new ArrayList<>();
        public List<String> rotas = new ArrayList<>();
    }

    /** A card of the loading screen. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Card {
        public String campeao;
        public String rota;
        public List<String> feiticos = new ArrayList<>();
        public String fundamental;
        /** The rune page opened: the keystone, three of its tree, one of the other; empty = not read. */
        public List<String> runas = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Clock {
        @JsonProperty("segundos")
        public double seconds;
        /** Wall time (ms) it was read at. */
        @JsonProperty("em")
        public long at;
    }

    /** Writes in the match what {@code now} has and {@code before} had not (null = nothing read yet); true when it changed. */
    public static boolean apply(LiveGameModel.Game g, Reading before, Reading now, RuneBook runes) {
        Reading b = before == null || before.n != now.n ? new Reading() : before;
        boolean changed = false;
        if (now.primeira != null && !now.primeira.equals(b.primeira)) {
            changed |= side(g, "nos".equals(now.primeira) ? LiveGameModel.BLUE : LiveGameModel.RED);
        }
        String ally = g.allySide == null ? LiveGameModel.BLUE : g.allySide;
        if (now.eu != null && !now.eu.equals(b.eu)) {
            changed |= me(g, now.eu);
        }
        for (String t : List.of("nos", "eles")) {
            String side = "nos".equals(t) ? ally : g.enemyOf(ally);
            Team team = now.times.getOrDefault(t, new Team());
            Team old = b.times.getOrDefault(t, new Team());
            for (int i = 0; i < 5; i++) {
                String ban = at(team.bans, i);
                if (ban != null && !ban.equals(at(old.bans, i))) {
                    changed |= ban(g, side, i, ban);
                }
                String pick = at(team.picks, i);
                if (pick != null && !pick.equals(at(old.picks, i))) {
                    changed |= pick(g, side, i, pick);
                }
                String lane = at(team.rotas, i);
                if (lane != null && !lane.equals(at(old.rotas, i))) {
                    LiveGameModel.Player p = g.team(side).players.get(i);
                    changed |= !List.of(lane).equals(p.lanes);
                    p.lanes = new ArrayList<>(List.of(lane));
                }
            }
            if (now.cartas != null) {
                changed |= cards(g, side, now.cartas.get(t), b.cartas == null ? null : b.cartas.get(t), runes);
            }
        }
        if (now.rota != null && !now.rota.equals(b.rota) && now.cartas != null) {
            // the loading screen knows better than the draft's row who the user plays (a trade of champions)
            for (Card c : now.cartas.getOrDefault("nos", List.of())) {
                int i = now.rota.equals(c.rota) ? indexOf(g.team(ally), c.campeao) : -1;
                if (i >= 0) {
                    changed |= me(g, i);
                }
            }
        }
        if (now.etapa != null && !now.etapa.equals(b.etapa) && !"fora".equals(now.etapa) && !now.etapa.equals(g.stage)) {
            g.stage = now.etapa;
            changed = true;
        }
        if (now.relogio != null && (b.relogio == null || b.relogio.at != now.relogio.at)) {
            g.clock = new LiveGameModel.Clock();
            g.clock.seconds = now.relogio.seconds;
            g.clock.setAt = now.relogio.at;
            g.clock.paused = false;
            changed = true;
        }
        return changed;
    }

    /** The match open now can be the one on the phone: nothing told in it yet, or champions in common and none in conflict. */
    public static boolean fits(LiveGameModel.Game g, Reading r) {
        String ally = r.primeira != null ? "nos".equals(r.primeira) ? LiveGameModel.BLUE : LiveGameModel.RED : g.allySide;
        boolean told = false;
        boolean common = false;
        for (String t : List.of("nos", "eles")) {
            LiveGameModel.Team team = g.team("nos".equals(t) ? ally : g.enemyOf(ally));
            Team seen = r.times.getOrDefault(t, new Team());
            for (int i = 0; i < 5; i++) {
                String mine = i < team.players.size() ? team.players.get(i).champion : null;
                String ban = at(team.bans, i);
                told |= mine != null || ban != null && !LiveGameModel.NO_BAN.equals(ban);
                String pick = at(seen.picks, i);
                if (mine != null && pick != null) {
                    if (!mine.equals(pick)) {
                        return false;
                    }
                    common = true;
                }
            }
            for (Card c : r.cartas == null ? List.<Card>of() : r.cartas.getOrDefault(t, List.of())) {
                common |= indexOf(team, c.campeao) >= 0;    // the reader began on the loading screen
            }
        }
        return !told || common;
    }

    private static boolean side(LiveGameModel.Game g, String ally) {
        if (ally.equals(g.allySide)) {
            return false;
        }
        LiveGameModel.Team t = g.blue;    // what was already told stays with its team
        g.blue = g.red;
        g.red = t;
        g.allySide = ally;
        return true;
    }

    private static boolean me(LiveGameModel.Game g, int i) {
        Map<String, Object> plan = g.plan == null ? new LinkedHashMap<>(Map.of("nodes", List.of(), "choice", Map.of(), "auto", true)) : new LinkedHashMap<>(g.plan);
        if (plan.get("me") instanceof Number && ((Number) plan.get("me")).intValue() == i) {
            return false;
        }
        plan.put("me", i);
        g.plan = plan;
        return true;
    }

    private static boolean ban(LiveGameModel.Game g, String side, int i, String name) {
        List<String> bans = g.team(side).bans;
        while (bans.size() <= i) {
            bans.add(null);
        }
        if (name.equals(bans.get(i))) {
            return false;
        }
        bans.set(i, name);
        last(g, side, "ban", name);
        return true;
    }

    private static boolean pick(LiveGameModel.Game g, String side, int i, String name) {
        List<LiveGameModel.Player> players = g.team(side).players;
        if (name.equals(players.get(i).champion)) {
            return false;
        }
        int other = indexOf(g.team(side), name);
        if (other >= 0) {       // two players traded: each keeps the champion now in their row
            players.get(other).champion = players.get(i).champion;
        }
        players.get(i).champion = name;
        if (other < 0) {
            last(g, side, "pick", name);
        }
        return true;
    }

    private static void last(LiveGameModel.Game g, String side, String kind, String champion) {
        g.lastPick = new LinkedHashMap<>();
        g.lastPick.put("side", side);
        g.lastPick.put("kind", kind);
        g.lastPick.put("champion", champion);
    }

    private static boolean cards(LiveGameModel.Game g, String side, List<Card> now, List<Card> before, RuneBook runes) {
        boolean changed = false;
        LiveGameModel.Team team = g.team(side);
        for (int k = 0; now != null && k < now.size(); k++) {
            Card c = now.get(k);
            Card old = before == null || k >= before.size() ? new Card() : before.get(k);
            if (c.campeao == null) {
                continue;
            }
            int i = indexOf(team, c.campeao);
            if (i < 0) {        // a pick the draft did not show: the free card, else the one no loading card has
                i = free(team, now);
                if (i < 0) {
                    continue;
                }
                team.players.get(i).champion = c.campeao;
                changed = true;
            }
            LiveGameModel.Player p = team.players.get(i);
            boolean first = !Objects.equals(old.campeao, c.campeao);
            if (first && c.rota != null && !c.rota.equals(p.lane)) {
                p.lane = c.rota;
                changed = true;
            }
            if ((first || !Objects.equals(old.feiticos, c.feiticos)) && at(c.feiticos, 0) != null && at(c.feiticos, 1) != null
                    && !c.feiticos.equals(p.spells)) {
                p.spells = new ArrayList<>(c.feiticos);
                changed = true;
            }
            if (c.runas.size() == 5 ? first || !c.runas.equals(old.runas) : c.fundamental != null && (first || !c.fundamental.equals(old.fundamental))) {
                p.runes = page(c, runes);
                changed = true;
            }
        }
        return changed;
    }

    private static LiveGameModel.Runes page(Card c, RuneBook book) {
        LiveGameModel.Runes r = new LiveGameModel.Runes();
        r.keystone = c.fundamental;
        if (c.runas.size() == 5) {
            r.keystone = c.runas.get(0);
            r.primaryRunes = new ArrayList<>(c.runas.subList(1, 4));
            r.secondaryRune = c.runas.get(4);
            r.primary = book.find(c.runas.get(1)).map(x -> x.tree).orElse(null);
            r.secondary = book.find(c.runas.get(4)).map(x -> x.tree).orElse(null);
        }
        return r;
    }

    private static int free(LiveGameModel.Team team, List<Card> cards) {
        for (int i = 0; i < team.players.size(); i++) {
            if (team.players.get(i).champion == null) {
                return i;
            }
        }
        for (int i = 0; i < team.players.size(); i++) {
            String name = team.players.get(i).champion;
            if (cards.stream().noneMatch(c -> name.equals(c.campeao)) && cards.stream().allMatch(c -> c.campeao != null)) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOf(LiveGameModel.Team team, String champion) {
        for (int i = 0; champion != null && i < team.players.size(); i++) {
            if (champion.equals(team.players.get(i).champion)) {
                return i;
            }
        }
        return -1;
    }

    private static String at(List<String> list, int i) {
        return list == null || i >= list.size() ? null : list.get(i);
    }

    /** Five open places (a reading with nothing seen). */
    static List<String> open() {
        return new ArrayList<>(Arrays.asList(null, null, null, null, null));
    }
}
