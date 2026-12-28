package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.arena.progressao.RealProgression;
import com.ornnplanner.engine.BuildData;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the user did not tell of a followed match, for the ten at once: the likely lane, the spells and the rune page real
 * players take there, and the rest of the build from what each one already has. The user only has to tell bans and picks;
 * whatever they do tell wins over this. No fight is run: it answers while the draft is being typed.
 */
@Service
public class LikelyService {

    public static class Card {
        public String champion;
        public String lane;
        public List<String> spells = new ArrayList<>();
        public BuildData.RunePage runePage;
        /** The champion's confirmed matches the runes and spells were counted in (0 = a rule or its peers). */
        public int matches;
        /** The likely build whole: what it has (told by the user), then what comes next. */
        public List<Item> items = new ArrayList<>();
        /** The champion's own real builds the next items were read from (0 = champions like it). */
        public int builds;
    }

    public static class Item {
        public long itemId;
        public String name;
        /** The user told it was bought. */
        public boolean bought;
        /** How likely it is to be the next one at that point (null for a bought one). */
        public Double probability;
    }

    private final DraftService draft;
    private final LoadoutService loadouts;
    private final RealProgression progression;

    public LikelyService(DraftService draft, LoadoutService loadouts, @Lazy RealProgression progression) {
        this.draft = draft;
        this.loadouts = loadouts;
        this.progression = progression;
    }

    /** side (azul / vermelho) -> its five cards (null where there is no champion yet). */
    public Map<String, List<Card>> run(LiveGameModel.Game told) {
        LiveGameModel.Game g = draft.resolved(told);
        Map<String, List<Card>> out = new LinkedHashMap<>();
        for (String side : List.of(LiveGameModel.BLUE, LiveGameModel.RED)) {
            List<Card> cards = new ArrayList<>();
            List<String> enemies = g.team(g.enemyOf(side)).champions();
            for (int i = 0; i < g.team(side).players.size(); i++) {
                LiveGameModel.Player p = g.team(side).players.get(i);
                cards.add(p.champion == null || p.champion.isBlank() ? null : card(g, side, i, p, enemies));
            }
            out.put(side, cards);
        }
        return out;
    }

    /**
     * The match with its lanes resolved and, on the cards with no spells or keystone told, the ones real players take: what
     * the fights and the tips read (before, the simulator's own build stood in for them).
     */
    public LiveGameModel.Game filled(LiveGameModel.Game told) {
        LiveGameModel.Game g = draft.resolved(told);
        for (String side : List.of(LiveGameModel.BLUE, LiveGameModel.RED)) {
            for (int i = 0; i < g.team(side).players.size(); i++) {
                LiveGameModel.Player p = g.team(side).players.get(i);
                boolean spells = p.spells != null && p.spells.size() == 2;
                boolean page = p.runes != null && p.runes.keystone != null;
                if (p.champion == null || p.champion.isBlank() || spells && page) {
                    continue;
                }
                LoadoutService.Result l = loadouts.run(g, side, i);
                if (!spells) {
                    p.spells = new ArrayList<>(l.weighted.spells);
                }
                if (!page && l.standardPage != null) {
                    LiveGameModel.Runes r = new LiveGameModel.Runes();
                    r.keystone = l.standardPage.keystone;
                    r.primary = l.standardPage.primary;
                    r.secondary = l.standardPage.secondary;
                    r.primaryRunes = l.standardPage.primaryRunes == null ? new ArrayList<>() : new ArrayList<>(l.standardPage.primaryRunes);
                    r.secondaryRune = l.standardPage.secondaryRune;
                    p.runes = r;
                }
            }
        }
        return g;
    }

    private Card card(LiveGameModel.Game g, String side, int index, LiveGameModel.Player p, List<String> enemies) {
        Card c = new Card();
        c.champion = p.champion;
        c.lane = p.lane;
        LoadoutService.Result l = loadouts.run(g, side, index);
        c.spells = l.weighted.spells;
        c.runePage = l.standardPage;
        c.matches = l.weighted.matches;
        ProgressionService.Answer a = progression.answer(p.champion, p.items, p.components, enemies, "Suporte".equals(p.lane) ? Boolean.TRUE : null, 1);
        for (ProgressionService.Step s : a.held) {
            c.items.add(item(s, true));
        }
        if (!a.continuations.isEmpty()) {
            a.continuations.get(0).steps.forEach(s -> c.items.add(item(s, false)));
        }
        c.builds = a.known.values().stream().mapToInt(Integer::intValue).sum();
        return c;
    }

    private static Item item(ProgressionService.Step s, boolean bought) {
        Item i = new Item();
        i.itemId = s.itemId;
        i.name = s.name;
        i.bought = bought;
        i.probability = bought ? null : s.probability;
        return i;
    }
}
