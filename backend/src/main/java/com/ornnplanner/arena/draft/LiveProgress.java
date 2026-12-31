package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.ornnplanner.engine.Model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * How the match goes, as the live reader sees it (docs/ao-vivo-celular.md): the user's gold in hand now and then and each
 * purchase, their kills and the teams', and the scoreboard and the shop each time the user opened them. Pure. Kept in
 * {@code Game.progress} = {pontos: [{t, ouro, gastou, kda, abates}], compras: [{t, oque: comprou | vendeu, itens}], loja: [{t, itens}], acumulos: [{t, item, valor, certo}] ({@link Stacks}), quadros: [{t, nos, eles: [{campeao,
 * nivel, kda, ouro, itens}], fim: true in the match's last one}], venceu}, with t in the match's seconds and items by id; the cards take what is newest, and
 * what the user corrected in one stays until the game shows something else there.
 */
public final class LiveProgress {

    private LiveProgress() {
    }

    /** Puts one note of the reader in the match; false = nothing in it. {@code shop} finds an item by its name. */
    public static boolean apply(LiveGameModel.Game g, JsonNode n, Function<String, Model.ItemDef> shop) {
        Map<String, Object> p = g.progress == null ? new LinkedHashMap<>() : new LinkedHashMap<>(g.progress);
        int t = n.path("t").asInt();
        boolean any = false;
        Map<String, Object> point = new LinkedHashMap<>(Map.of("t", t));
        for (String k : List.of("ouro", "gastou")) {
            if (n.path(k).isInt()) {
                point.put(k, n.path(k).asInt());
            }
        }
        for (String k : List.of("kda", "abates")) {
            if (n.path(k).isArray()) {
                point.put(k, ints(n.path(k)));
            }
        }
        if (point.size() > 1) {
            add(p, "pontos", point);
            any = true;
        }
        LiveGameModel.Player me = me(g);
        if (me != null && n.path("kda").isArray()) {
            score(me, ints(n.path("kda")));
        }
        JsonNode bought = n.path("compra");
        if (bought.isObject()) {
            List<Long> which = ids(items(bought.path("itens"), shop));
            if ("desfez".equals(bought.path("oque").asText())) {
                undo(p, which);
            } else {
                Map<String, Object> one = new LinkedHashMap<>(Map.of("t", t));
                one.put("oque", bought.path("oque").asText());
                one.put("itens", which);
                add(p, "compras", one);
            }
            any = true;
        }
        if (n.path("loja").isArray()) {
            List<Model.ItemDef> held = items(n.path("loja"), shop);
            List<Long> ids = ids(held);
            if (me != null && !ids.equals(lastItems(p, me.champion))) {
                hold(me, held);
            }
            Map<String, Object> bag = new LinkedHashMap<>(Map.of("t", t));
            bag.put("campeao", me == null ? null : me.champion);
            bag.put("itens", ids);
            add(p, "loja", bag);
            any = true;
        }
        if (n.path("acumulos").path("lido").asText().matches("\\d{1,4}")) {
            any |= gathered(p, me, t, n.path("acumulos"), shop);
        }
        if (n.path("quadro").isObject()) {
            Map<String, Object> board = new LinkedHashMap<>(Map.of("t", t));
            String ally = g.allySide == null ? LiveGameModel.BLUE : g.allySide;
            for (String team : List.of("nos", "eles")) {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (JsonNode r : n.path("quadro").path(team)) {
                    rows.add(row(g.team("nos".equals(team) ? ally : g.enemyOf(ally)), r, p, shop));
                }
                board.put(team, rows);
            }
            if (n.path("quadro").path("fim").asBoolean()) {
                board.put("fim", true);
            }
            add(p, "quadros", board);
            any = true;
        }
        if (n.path("venceu").isBoolean()) {
            p.put("venceu", n.path("venceu").asBoolean());
            any = true;
        }
        g.progress = any ? p : g.progress;
        return any;
    }

    /** What an item gathered, when it changed and can be true. */
    private static boolean gathered(Map<String, Object> p, LiveGameModel.Player me, int t, JsonNode n, Function<String, Model.ItemDef> shop) {
        Model.ItemDef item = shop.apply(n.path("item").asText());
        if (item == null) {
            return false;
        }
        Map<?, ?> last = maps(p.get("acumulos")).stream().filter(x -> ((Number) x.get("item")).longValue() == item.id).reduce((a, b) -> b).orElse(null);
        Stacks.Reading known = last == null ? null : new Stacks.Reading(((Number) last.get("valor")).intValue(), Boolean.TRUE.equals(last.get("certo")));
        Stacks.Reading now = Stacks.live(n.path("lido").asText(), t, known, last == null ? 0 : ((Number) last.get("t")).intValue());
        if (now == null || known != null && known.value == now.value && known.sure == now.sure) {
            return false;
        }
        Map<String, Object> one = new LinkedHashMap<>(Map.of("t", t));
        one.put("item", item.id);
        one.put("valor", now.value);
        one.put("certo", now.sure);
        add(p, "acumulos", one);
        if (known == null && me != null && !me.items.contains(item.id)) {
            me.items = new ArrayList<>(me.items);
            me.items.add(item.id);       // bought out of sight, and there it is
        }
        return true;
    }

    /** An undone purchase never was. */
    private static void undo(Map<String, Object> p, List<Long> items) {
        List<Map<?, ?>> all = maps(p.get("compras"));
        for (int i = all.size() - 1; i >= 0; i--) {
            if ("comprou".equals(all.get(i).get("oque")) && longs(all.get(i).get("itens")).equals(items)) {
                all.remove(i);
                p.put("compras", all);
                return;
            }
        }
    }

    private static Map<String, Object> row(LiveGameModel.Team team, JsonNode r, Map<String, Object> p, Function<String, Model.ItemDef> shop) {
        String champion = r.path("campeao").asText(null);
        List<Model.ItemDef> held = items(r.path("itens"), shop);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeao", champion);
        out.put("nivel", r.path("nivel").isInt() ? r.path("nivel").asInt() : null);
        out.put("kda", r.path("kda").isArray() ? ints(r.path("kda")) : null);
        out.put("ouro", r.path("ouro").isInt() ? r.path("ouro").asInt() : null);
        out.put("itens", ids(held));
        for (LiveGameModel.Player x : team.players) {
            if (champion != null && champion.equals(x.champion)) {
                x.level = r.path("nivel").isInt() ? Integer.valueOf(r.path("nivel").asInt()) : x.level;
                x.gold = r.path("ouro").isInt() ? Double.valueOf(r.path("ouro").asInt()) : x.gold;
                if (r.path("kda").isArray()) {
                    score(x, ints(r.path("kda")));
                }
                if (!ids(held).equals(lastItems(p, champion))) {
                    hold(x, held);
                }
            }
        }
        return out;
    }

    private static void score(LiveGameModel.Player x, List<Integer> kda) {
        if (kda.size() == 3) {
            x.kills = kda.get(0);
            x.deaths = kda.get(1);
            x.assists = kda.get(2);
        }
    }

    /** The items a player holds now; the ones they had keep their place, which is the order they were bought in. */
    private static void hold(LiveGameModel.Player x, List<Model.ItemDef> held) {
        List<Long> done = new ArrayList<>();
        List<Long> parts = new ArrayList<>();
        held.forEach(i -> (i.finished() || i.boots() ? done : parts).add(i.id));
        List<Long> next = new ArrayList<>(x.items);
        next.retainAll(done);
        for (Long id : done) {
            if (!next.contains(id)) {
                next.add(id);
            }
        }
        x.items = next;
        x.components = parts;
    }

    /** What the reader last saw this champion hold, in the shop or in a scoreboard; null = nothing yet. */
    private static List<?> lastItems(Map<String, Object> p, String champion) {
        int at = -1;
        List<?> found = null;
        for (Map<?, ?> b : maps(p.get("loja"))) {
            if (champion != null && champion.equals(b.get("campeao"))) {
                at = ((Number) b.get("t")).intValue();
                found = longs(b.get("itens"));
            }
        }
        for (Map<?, ?> b : maps(p.get("quadros"))) {
            for (String team : List.of("nos", "eles")) {
                for (Map<?, ?> r : maps(b.get(team))) {
                    if (champion != null && champion.equals(r.get("campeao")) && ((Number) b.get("t")).intValue() >= at) {
                        found = longs(r.get("itens"));
                    }
                }
            }
        }
        return found;
    }

    private static LiveGameModel.Player me(LiveGameModel.Game g) {
        Object i = g.plan == null ? null : g.plan.get("me");
        String ally = g.allySide == null ? LiveGameModel.BLUE : g.allySide;
        return i instanceof Number && ((Number) i).intValue() < g.team(ally).players.size() ? g.team(ally).players.get(((Number) i).intValue()) : null;
    }

    private static void add(Map<String, Object> p, String key, Object value) {
        List<Object> list = new ArrayList<>(p.get(key) instanceof List ? (List<?>) p.get(key) : List.of());
        list.add(value);
        p.put(key, list);
    }

    private static List<Model.ItemDef> items(JsonNode names, Function<String, Model.ItemDef> shop) {
        List<Model.ItemDef> out = new ArrayList<>();
        for (JsonNode n : names) {
            Model.ItemDef i = n.isTextual() ? shop.apply(n.asText()) : null;
            if (i != null) {
                out.add(i);
            }
        }
        return out;
    }

    private static List<Long> ids(List<Model.ItemDef> items) {
        List<Long> out = new ArrayList<>();
        items.forEach(i -> out.add(i.id));
        return out;
    }

    private static List<Integer> ints(JsonNode n) {
        List<Integer> out = new ArrayList<>();
        n.forEach(x -> out.add(x.asInt()));
        return out;
    }

    private static List<Long> longs(Object list) {
        List<Long> out = new ArrayList<>();
        ((List<?>) list).forEach(x -> out.add(((Number) x).longValue()));
        return out;
    }

    private static List<Map<?, ?>> maps(Object list) {
        List<Map<?, ?>> out = new ArrayList<>();
        for (Object o : list instanceof List ? (List<?>) list : List.of()) {
            out.add((Map<?, ?>) o);
        }
        return out;
    }
}
