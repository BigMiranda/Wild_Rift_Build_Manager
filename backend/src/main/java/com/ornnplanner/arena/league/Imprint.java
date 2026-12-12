package com.ornnplanner.arena.league;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * An AI's imprint (the "impressão" of {@code docs/rodada-21.md}, "Depois: só o que mudou"): what of the game data its
 * fights read, so that a new patch only sends to training the AIs whose data changed. A champion's imprint is its Arena
 * sheet, the combat numbers of its catalog entry (base and per-level stats, attack range and speed, the stat effects of
 * its abilities) and the fight numbers of the items, runes and spells its league builds use. A class AI's imprint is its
 * members' imprints. Pure: the catalogs come in as maps (one patch's seeds).
 */
public final class Imprint {

    /** Keys that are not game data (a line's source, the shop's marks, prose), at any depth. */
    static final Set<String> IGNORED = Set.of("fonte", "marcador", "atualizado", "patch", "captura", "secao", "abas", "resumo",
            "texto", "nota", "lacunas", "comentario", "custo", "titulo", "classes", "funcoes", "rotas", "receita", "tags");

    public String patch;
    /** Hash of the Arena sheet (null = no sheet). */
    public String sheet;
    /** Combat numbers of the champion's catalog entry: path -> value. */
    public Map<String, String> stats = new TreeMap<>();
    /** The league builds' items, runes and spells, each with the hash of its fight numbers (null = not in the catalog). */
    public Map<String, String> items = new TreeMap<>();
    public Map<String, String> runes = new TreeMap<>();
    public Map<String, String> spells = new TreeMap<>();
    /** A class AI: its members' imprints. */
    public Map<String, Imprint> members;

    /** One patch's seeds, as the imprint reads them. */
    public static class Catalog {
        public String patch;
        /** kits_<patch>.yml › campeoes. */
        public Map<String, Object> sheets = Map.of();
        /** campeoes_<patch>.yml › campeoes. */
        public Map<String, Object> champions = Map.of();
        /** loja_<patch>.yml › itens; efeitos_itens_<patch>.yml › itens; combate_<patch>.yml › itens. */
        public Map<String, Object> shop = Map.of();
        public Map<String, Object> itemEffects = Map.of();
        public Map<String, Object> combatItems = Map.of();
        /** runas_<patch>.yml › fundamentais and runas; combate_<patch>.yml › runas. */
        public Map<String, Object> runes = Map.of();
        public Map<String, Object> combatRunes = Map.of();
        /** combate_<patch>.yml › feiticos: only the spells the fights use. */
        public Map<String, Object> combatSpells = Map.of();
    }

    /** What a champion's league builds use: names of items, runes and spells. */
    public static class Loadout {
        public Set<String> items = new java.util.TreeSet<>();
        public Set<String> runes = new java.util.TreeSet<>();
        public Set<String> spells = new java.util.TreeSet<>();
    }

    /** The parts of a champion's catalog entry that enter the fight. */
    static final List<String> CHAMPION_PARTS = List.of("status", "velocidade_ataque", "alcance_ataque", "efeitos");

    /** A champion's imprint in a catalog, for a loadout. */
    public static Imprint of(String champion, Catalog c, Loadout l) {
        Imprint m = new Imprint();
        m.patch = c.patch;
        Object sheet = c.sheets.get(champion);
        m.sheet = sheet == null ? null : hash(flatten(sheet, false));
        Object entry = c.champions.get(champion);
        if (entry instanceof Map) {
            for (String part : CHAMPION_PARTS) {
                Object v = ((Map<?, ?>) entry).get(part);
                if (v != null) {
                    flatten(v, true).forEach((k, x) -> m.stats.put(part + (k.isEmpty() ? "" : "." + k), x));
                }
            }
        }
        for (String i : l.items) {
            m.items.put(i, hashOf(c.shop.get(i), c.itemEffects.get(i), c.combatItems.get(i)));
        }
        for (String r : l.runes) {
            m.runes.put(r, hashOf(c.runes.get(r), null, c.combatRunes.get(r)));
        }
        for (String s : l.spells) {
            if (c.combatSpells.containsKey(s)) {
                m.spells.put(s, hashOf(null, null, c.combatSpells.get(s)));
            }
        }
        return m;
    }

    /** A class AI's imprint: its members'. */
    public static Imprint ofClass(Map<String, Imprint> members, String patch) {
        Imprint m = new Imprint();
        m.patch = patch;
        m.members = new TreeMap<>(members);
        return m;
    }

    /** Numbers from the catalog's entries (shop, effects), everything from the fight's (combat): one hash; null = none. */
    private static String hashOf(Object catalogEntry, Object effects, Object combat) {
        if (catalogEntry == null && effects == null && combat == null) {
            return null;
        }
        Map<String, String> all = new TreeMap<>();
        if (catalogEntry != null) {
            flatten(catalogEntry, true).forEach((k, v) -> all.put("c." + k, v));
        }
        if (effects != null) {
            flatten(effects, true).forEach((k, v) -> all.put("e." + k, v));
        }
        if (combat != null) {
            flatten(combat, false).forEach((k, v) -> all.put("f." + k, v));
        }
        return hash(all);
    }

    /** The leaves of a YAML value (path -> value; numbers by value: 60 = 60.0), without the ignored keys. */
    static Map<String, String> flatten(Object v, boolean numbersOnly) {
        Map<String, String> out = new TreeMap<>();
        walk("", v, numbersOnly, out);
        return out;
    }

    private static void walk(String path, Object v, boolean numbersOnly, Map<String, String> out) {
        if (v instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                String k = String.valueOf(e.getKey());
                if (ignored(k)) {
                    continue;
                }
                walk(path.isEmpty() ? k : path + "." + k, e.getValue(), numbersOnly, out);
            }
        } else if (v instanceof List) {
            List<?> l = (List<?>) v;
            for (int i = 0; i < l.size(); i++) {
                walk(path + "[" + i + "]", l.get(i), numbersOnly, out);
            }
        } else if (v instanceof Number) {
            out.put(path, new BigDecimal(v.toString()).stripTrailingZeros().toPlainString());
        } else if (v != null && !numbersOnly) {
            out.put(path, String.valueOf(v));
        }
    }

    static boolean ignored(String key) {
        String k = key.toLowerCase(java.util.Locale.ROOT);
        for (String i : IGNORED) {
            if (k.equals(i) || k.startsWith(i + "_")) {
                return true;
            }
        }
        return false;
    }

    static String hash(Map<String, String> leaves) {
        StringBuilder b = new StringBuilder();
        leaves.forEach((k, v) -> b.append(k).append('=').append(v).append(';'));
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                s.append(String.format("%02x", d[i]));
            }
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ what changed

    /**
     * Why a champion's AI needs training again: what changed between the imprint it was trained with and the one of
     * today, read for the same items, runes and spells (null = nothing it uses changed).
     */
    public static String diff(Imprint then, Imprint now) {
        List<String> why = new ArrayList<>();
        if (then.sheet != null && !then.sheet.equals(now.sheet) || then.sheet == null && now.sheet != null) {
            why.add("ficha mudou");
        }
        List<String> stats = new ArrayList<>();
        Set<String> keys = new java.util.TreeSet<>(then.stats.keySet());
        keys.addAll(now.stats.keySet());
        for (String k : keys) {
            String a = then.stats.get(k);
            String b = now.stats.get(k);
            if (a == null ? b != null : !a.equals(b)) {
                String effect = effectOf(k);
                String line = effect != null ? "efeito " + effect
                        : label(k) + " " + (a == null ? "—" : a.replace('.', ',')) + " → " + (b == null ? "—" : b.replace('.', ','));
                if (!stats.contains(line)) {
                    stats.add(line);
                }
            }
        }
        if (!stats.isEmpty()) {
            why.add("status mudou (" + String.join(", ", stats.subList(0, Math.min(3, stats.size())))
                    + (stats.size() > 3 ? " e mais " + (stats.size() - 3) : "") + ")");
        }
        changed(then.items, now.items, "item da build mudou", why);
        changed(then.runes, now.runes, "runa da build mudou", why);
        changed(then.spells, now.spells, "feitiço da build mudou", why);
        return why.isEmpty() ? null : String.join("; ", why);
    }

    /** The ability effect a stats path belongs to ("efeitos.<name>.linhas[0].valor[1]" -> name), else null. */
    static String effectOf(String path) {
        if (!path.startsWith("efeitos.")) {
            return null;
        }
        String rest = path.substring("efeitos.".length());
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }

    /** The last key of a stats path, with its level part: "status.nv1.DdA" -> "DdA nv1". */
    static String label(String path) {
        String[] p = path.split("\\.");
        String last = p[p.length - 1];
        if (p.length >= 2 && p[p.length - 2].matches("nv\\d+")) {
            return last + " " + p[p.length - 2];
        }
        return last;
    }

    private static void changed(Map<String, String> then, Map<String, String> now, String what, List<String> why) {
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, String> e : then.entrySet()) {
            String b = now.get(e.getKey());
            if (e.getValue() == null ? b != null : !e.getValue().equals(b)) {
                names.add(e.getKey());
            }
        }
        if (!names.isEmpty()) {
            why.add(what + " (" + String.join(", ", names) + ")");
        }
    }

    /**
     * Why a class AI needs training again: more than {@code share} of its members (those in both imprints) changed, or a
     * member it is validated on ({@code heavy}, its bank's players) changed; null = neither.
     */
    public static String classDiff(Imprint then, Map<String, Imprint> now, double share, Collection<String> heavy) {
        List<String> changed = new ArrayList<>();
        int both = 0;
        for (Map.Entry<String, Imprint> e : then.members.entrySet()) {
            Imprint n = now.get(e.getKey());
            if (n == null) {
                continue;
            }
            both++;
            if (diff(e.getValue(), n) != null) {
                changed.add(e.getKey());
            }
        }
        if (changed.isEmpty() || both == 0) {
            return null;
        }
        List<String> heavyChanged = new ArrayList<>();
        for (String c : changed) {
            if (heavy.contains(c)) {
                heavyChanged.add(c);
            }
        }
        double s = changed.size() / (double) both;
        if (s > share) {
            return String.format(java.util.Locale.ROOT, "%d de %d membros mudaram (%.0f%%, limiar %.0f%%): %s", changed.size(), both,
                    100 * s, 100 * share, String.join(", ", changed));
        }
        if (!heavyChanged.isEmpty()) {
            return "membro da validação mudou (" + String.join(", ", heavyChanged) + ")";
        }
        return null;
    }

    /** Imprints as JSON-ready maps are plain fields; this copies one keeping only the names of another's loadout. */
    public static Loadout loadoutOf(Imprint m) {
        Loadout l = new Loadout();
        l.items.addAll(m.items.keySet());
        l.runes.addAll(m.runes.keySet());
        l.spells.addAll(m.spells.keySet());
        return l;
    }

    @Override
    public String toString() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("patch", patch);
        m.put("sheet", sheet);
        m.put("stats", stats.size());
        m.put("items", items.keySet());
        return m.toString();
    }
}
