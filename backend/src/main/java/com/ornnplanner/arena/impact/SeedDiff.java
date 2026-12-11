package com.ornnplanner.arena.impact;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The differences between two versions of a seed file (pure): each changed leaf with its path, its value before and
 * after, and the game thing it belongs to. A section entry whose key (before a '|') names a champion, item, rune or spell
 * belongs to it; anything else is a "sistema" change of the file. Keys that start with an ignored prefix (the source of a
 * line, the shop's "alterado" badge) never count, at any depth.
 */
public final class SeedDiff {

    public static final String CHAMPION = "campeao";
    public static final String ITEM = "item";
    public static final String RUNE = "runa";
    public static final String SPELL = "feitico";
    public static final String SYSTEM = "sistema";

    private SeedDiff() {
    }

    /** One changed value. */
    public static class Change {
        /** campeao | item | runa | feitico | sistema */
        public String kind;
        public String name;
        /** The seed's base ("campeoes", "loja"...). */
        public String file;
        public String path;
        public String before;
        public String after;

        public Change() {
        }

        Change(String kind, String name, String file, String path, Object before, Object after) {
            this.kind = kind;
            this.name = name;
            this.file = file;
            this.path = path;
            this.before = text(before);
            this.after = text(after);
        }
    }

    /** The names of the game's things, to tell which one a section entry is about. */
    public static class Names {
        public final Set<String> champions = new TreeSet<>();
        public final Set<String> items = new TreeSet<>();
        public final Set<String> runes = new TreeSet<>();
        public final Set<String> spells = new TreeSet<>();

        /** The kind of a name (null = none of them). */
        public String kindOf(String name) {
            if (champions.contains(name)) {
                return CHAMPION;
            }
            if (items.contains(name)) {
                return ITEM;
            }
            if (runes.contains(name)) {
                return RUNE;
            }
            if (spells.contains(name)) {
                return SPELL;
            }
            return null;
        }
    }

    /** The changes of one file, in the files' order (deterministic). */
    @SuppressWarnings("unchecked")
    public static List<Change> diff(String file, Map<String, Object> before, Map<String, Object> after, Names names,
                                    Collection<String> ignored) {
        List<Change> out = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>();
        keys.addAll(before == null ? Set.of() : before.keySet());
        keys.addAll(after == null ? Set.of() : after.keySet());
        for (String k : keys) {
            if (ignoredKey(k, ignored)) {
                continue;
            }
            Object b = before == null ? null : before.get(k);
            Object a = after == null ? null : after.get(k);
            if (b instanceof Map || a instanceof Map) {
                Map<String, Object> bm = b instanceof Map ? (Map<String, Object>) b : Map.of();
                Map<String, Object> am = a instanceof Map ? (Map<String, Object>) a : Map.of();
                Set<String> entries = new LinkedHashSet<>(bm.keySet());
                entries.addAll(am.keySet());
                for (String e : entries) {
                    if (ignoredKey(e, ignored)) {
                        continue;
                    }
                    String name = e.split("\\|", 2)[0];
                    String kind = names.kindOf(name);
                    List<String[]> leaves = new ArrayList<>();
                    walk("", bm.get(e), am.get(e), ignored, leaves);
                    for (String[] l : leaves) {
                        if (kind != null) {
                            String p = join(e.contains("|") ? e.substring(name.length() + 1) : "", l[0]);
                            out.add(new Change(kind, name, file, p.isEmpty() ? k : k + ": " + p, l[1], l[2]));
                        } else {
                            out.add(new Change(SYSTEM, file + "." + k, file, join(e, l[0]), l[1], l[2]));
                        }
                    }
                }
            } else if (!same(b, a)) {
                out.add(new Change(SYSTEM, file, file, k, b, a));
            }
        }
        return out;
    }

    /** The changed leaves under a value: {path, before, after} ("" = the value itself). */
    @SuppressWarnings("unchecked")
    static void walk(String path, Object b, Object a, Collection<String> ignored, List<String[]> out) {
        if (b instanceof Map && a instanceof Map) {
            Map<String, Object> bm = (Map<String, Object>) b;
            Map<String, Object> am = (Map<String, Object>) a;
            Set<String> keys = new LinkedHashSet<>(bm.keySet());
            keys.addAll(am.keySet());
            for (String k : keys) {
                if (!ignoredKey(k, ignored)) {
                    walk(path.isEmpty() ? k : path + "." + k, bm.get(k), am.get(k), ignored, out);
                }
            }
            return;
        }
        if (b instanceof List && a instanceof List && ((List<?>) b).size() == ((List<?>) a).size()
                && (containsMaps((List<?>) b) || containsMaps((List<?>) a))) {
            List<Object> bl = (List<Object>) b;
            List<Object> al = (List<Object>) a;
            for (int i = 0; i < bl.size(); i++) {
                walk(path + "[" + i + "]", bl.get(i), al.get(i), ignored, out);
            }
            return;
        }
        Object bc = clean(b, ignored);
        Object ac = clean(a, ignored);
        if (!same(bc, ac)) {
            out.add(new String[] {path, text(bc), text(ac)});
        }
    }

    /** A value without its ignored keys (for comparing a map or list that changed shape). */
    @SuppressWarnings("unchecked")
    private static Object clean(Object v, Collection<String> ignored) {
        if (v instanceof Map) {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            ((Map<String, Object>) v).forEach((k, x) -> {
                if (!ignoredKey(k, ignored)) {
                    m.put(k, clean(x, ignored));
                }
            });
            return m;
        }
        if (v instanceof List) {
            List<Object> l = new ArrayList<>();
            for (Object x : (List<Object>) v) {
                l.add(clean(x, ignored));
            }
            return l;
        }
        return v;
    }

    private static String join(String a, String b) {
        return a.isEmpty() ? b : b.isEmpty() ? a : b.startsWith("[") ? a + b : a + "." + b;
    }

    private static boolean containsMaps(List<?> l) {
        for (Object o : l) {
            if (o instanceof Map) {
                return true;
            }
        }
        return false;
    }

    static boolean ignoredKey(String k, Collection<String> ignored) {
        for (String p : ignored) {
            if (k.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    /** Numbers compare by value (1 == 1.0); the rest by equals. */
    static boolean same(Object b, Object a) {
        if (b instanceof Number && a instanceof Number) {
            return ((Number) b).doubleValue() == ((Number) a).doubleValue();
        }
        return Objects.equals(b, a);
    }

    static String text(Object o) {
        if (o == null) {
            return null;
        }
        String s = o instanceof Double && ((Double) o) == Math.rint((Double) o) && Math.abs((Double) o) < 1e15
                ? String.valueOf(((Double) o).longValue()) : String.valueOf(o);
        return s.length() > 160 ? s.substring(0, 157) + "..." : s;
    }
}
