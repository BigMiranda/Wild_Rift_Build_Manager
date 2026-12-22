package com.ornnplanner.inbox;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.seed.NucleoJson;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A guide sent by a stranger, read as data (pure): only the fields of a guide are taken, within limits, with items and
 * champion of the catalog. Whatever speaks for this app (notes, measures, "public", who made it, builds of its database)
 * is left out or refused. Throws {@link IllegalArgumentException} with what is wrong, in words.
 */
public final class ReceivedGuide {

    static final int MAX_NODES = 600;
    static final int MAX_DEPTH = 40;
    static final int MAX_TEXT = 600;
    static final int MAX_NAME = 80;
    private static final Set<String> DECISIONS = Set.of("item", "componente", "bota", "runas", "feiticos", "estilo", "saida", "momento",
            "venda", "ajustes");
    private static final Set<String> SETUP = Set.of("nome", "goldPerMin", "xpPerMin", "assumeHalfItems", "assumeSmallItems",
            "championSetup", "itemSetup", "matchEnd");
    private static final ObjectMapper JSON = NucleoJson.mapper().copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private ReceivedGuide() {
    }

    public static GuideService.View read(JsonNode data, Set<String> champions, Set<Long> items, int maxExits) {
        if (data == null || !data.isObject() || !data.path("nodes").isArray()) {
            throw new IllegalArgumentException("O envio não traz uma guia.");
        }
        texts(data, 0);
        GuideService.View in;
        try {
            in = JSON.treeToValue(data, GuideService.View.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("A guia tem um campo com o tipo errado.");
        }
        if (in.unitCode == null || !champions.contains(in.unitCode)) {
            throw new IllegalArgumentException("A guia é de um campeão que não existe no catálogo.");
        }
        GuideService.View out = new GuideService.View();
        out.unitCode = in.unitCode;
        out.name = in.name == null || in.name.isBlank() ? "Guia recebida" : cut(in.name.trim(), MAX_NAME);
        int[] count = {0};
        out.nodes = nodes(in.nodes, items, 0, count, new HashSet<>());
        out.prePartida = new ArrayList<>();
        for (Guide.PreMatch p : in.prePartida == null ? List.<Guide.PreMatch>of() : in.prePartida) {
            if (p != null && ++count[0] <= MAX_NODES) {
                condition(p.cond, items);
                out.prePartida.add(p);
            }
        }
        List<Guide.Exit> exits = in.saidas == null ? List.of() : in.saidas;
        if (exits.size() > maxExits) {
            throw new IllegalArgumentException("A guia tem saídas demais (o máximo é " + maxExits + ").");
        }
        for (Guide.Exit e : exits) {
            if (e == null) {
                continue;
            }
            for (Long id : e.itens == null ? List.<Long>of() : e.itens) {
                item(id, items);
            }
            e.itens = e.itens == null ? new ArrayList<>() : e.itens;
            e.qualidades = new LinkedHashMap<>();   // measures and stars are this app's to give
            e.confianca = null;
            e.notaIa = null;
            e.notaUsuario = null;
            e.origem = "usuario";
            e.derivada = false;
            out.saidas.add(e);
        }
        if (out.nodes.isEmpty() && out.prePartida.isEmpty() && out.saidas.isEmpty()) {
            throw new IllegalArgumentException("A guia está vazia.");
        }
        return out;
    }

    private static List<Guide.Node> nodes(List<Guide.Node> in, Set<Long> items, int depth, int[] count, Set<String> ids) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("A árvore da guia é funda demais.");
        }
        List<Guide.Node> out = new ArrayList<>();
        for (Guide.Node n : in == null ? List.<Guide.Node>of() : in) {
            if (n == null) {
                continue;
            }
            if (++count[0] > MAX_NODES) {
                throw new IllegalArgumentException("A guia tem passos demais (o máximo é " + MAX_NODES + ").");
            }
            if (n.id == null || n.id.isBlank() || n.id.length() > 60 || !ids.add(n.id)) {
                n.id = "r" + count[0];
                ids.add(n.id);
            }
            n.frequency = null;
            if ("condicao".equals(n.kind)) {
                if (n.cond == null || n.cond.type == null) {
                    throw new IllegalArgumentException("Um caminho da guia está sem condição.");
                }
                condition(n.cond, items);
                n.then = nodes(n.then, items, depth + 1, count, ids);
                n.otherwise = nodes(n.otherwise, items, depth + 1, count, ids);
            } else {
                n.kind = "decisao";
                if ("build".equals(n.decision) || n.buildId != null) {
                    throw new IllegalArgumentException("A guia chama uma build que não veio no envio.");
                }
                if (n.decision != null && !DECISIONS.contains(n.decision)) {
                    throw new IllegalArgumentException("A guia tem um passo de tipo desconhecido.");
                }
                if (n.itemId != null) {
                    item(n.itemId, items);
                }
                if (n.sells != null) {
                    item(n.sells, items);
                }
                minute(n.atMinute);
                minute(n.afterMinutes);
                setup(n);
                n.then = new ArrayList<>();
                n.otherwise = new ArrayList<>();
            }
            out.add(n);
        }
        return out;
    }

    private static void setup(Guide.Node n) {
        if (n.setup == null) {
            return;
        }
        n.setup.keySet().retainAll(SETUP);
        try {
            JSON.convertValue(n.setup.get("championSetup"), BuildData.ChampionSetup.class);
            JSON.convertValue(n.setup.get("itemSetup"), BuildData.ItemSetup.class);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Os ajustes da build enviada têm um campo com o tipo errado.");
        }
        for (String k : List.of("goldPerMin", "xpPerMin", "matchEnd")) {
            Object v = n.setup.get(k);
            if (v != null && (!(v instanceof Number) || !(((Number) v).doubleValue() >= 0 && ((Number) v).doubleValue() <= 5000))) {
                throw new IllegalArgumentException("Os ajustes da build enviada têm um número fora do possível.");
            }
        }
    }

    private static void condition(Guide.Condition c, Set<Long> items) {
        if (c != null && c.itemId != null) {
            item(c.itemId, items);
        }
    }

    private static void minute(Double m) {
        if (m != null && !(m >= 0 && m <= 90)) {
            throw new IllegalArgumentException("A guia tem um minuto fora do possível.");
        }
    }

    private static void item(Long id, Set<Long> items) {
        if (id == null || !items.contains(id)) {
            throw new IllegalArgumentException("A guia usa um item que não existe no catálogo.");
        }
    }

    /** No text (value or key) longer than the limit, and no nesting that only wants to break the reader. */
    private static void texts(JsonNode n, int depth) {
        if (depth > 4 * MAX_DEPTH) {
            throw new IllegalArgumentException("A guia é funda demais.");
        }
        if (n.isTextual() && n.textValue().length() > MAX_TEXT) {
            throw new IllegalArgumentException("A guia tem um texto longo demais.");
        }
        n.fieldNames().forEachRemaining(k -> {
            if (k.length() > MAX_TEXT) {
                throw new IllegalArgumentException("A guia tem um texto longo demais.");
            }
        });
        for (JsonNode x : n) {
            texts(x, depth + 1);
        }
    }

    static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
