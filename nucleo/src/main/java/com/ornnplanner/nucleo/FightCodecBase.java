package com.ornnplanner.nucleo;

import com.ornnplanner.arena.ai.GuidedPolicy;
import com.ornnplanner.arena.ai.Network;
import com.ornnplanner.arena.ai.NeuralPolicy;
import com.ornnplanner.arena.ai.Policy;
import com.ornnplanner.arena.ai.ScriptedPolicy;
import com.ornnplanner.arena.ai.StandPolicy;
import com.ornnplanner.arena.ai.TacticalPolicy;
import com.ornnplanner.arena.fight.ItemEffect;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Rodada 36: what {@link FightCodec} (generated) is built on: the conversions of plain values, and the types written by
 * hand (the brains, which have no public fields, and the item effects, which have final ones).
 */
@SuppressWarnings("unchecked")
public class FightCodecBase {

    protected FightCodecBase() {
    }

    // ------------------------------------------------------------------ brains

    /** A brain as a tree: its kind and what it was built with. Null = no brain (the scripted autopilot). */
    public static Map<String, Object> encPolicy(Policy p) {
        if (p == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        if (p instanceof TacticalPolicy) {
            TacticalPolicy t = (TacticalPolicy) p;
            m.put("tipo", "tatico");
            m.put("prioridade", t.priority());
            m.put("regras", t.rules());
        } else if (p instanceof StandPolicy) {
            m.put("tipo", "parado");
            m.put("prioridade", ((StandPolicy) p).priority());
        } else if (p instanceof ScriptedPolicy) {
            m.put("tipo", "roteiro");
            m.put("prioridade", ((ScriptedPolicy) p).priority());
        } else if (p instanceof NeuralPolicy) {
            NeuralPolicy n = (NeuralPolicy) p;
            m.put("tipo", "rede");
            m.put("camadas", intList(n.network().layers()));
            m.put("ligacoes", n.network().skip());
            m.put("pesos", dblList(n.network().weights()));
            m.put("bonus", n.bonus());
            m.put("intervalo", n.interval());
            m.put("base", encPolicy(n.base()));
        } else if (p instanceof GuidedPolicy) {
            GuidedPolicy g = (GuidedPolicy) p;
            m.put("tipo", "guiada");
            m.put("rede", encPolicy(g.inner()));
            m.put("dicas", list(g.guidelines(), FightCodec::encArenaModelGuideline));
        } else {
            throw new IllegalArgumentException("a brain the core cannot write: " + p.getClass().getName());
        }
        return m;
    }

    public static Policy decPolicy(Object o) {
        return decPolicy(o, null);
    }

    /**
     * A brain from its tree. {@code shared}: the fighter's own priority list, which the brains read at each decision
     * (not copied): a brain written with the same list gets that same object back.
     */
    public static Policy decPolicy(Object o, List<String> shared) {
        if (o == null) {
            return null;
        }
        Map<String, Object> m = (Map<String, Object>) o;
        String kind = str(m.get("tipo"));
        switch (kind) {
            case "tatico":
                return new TacticalPolicy(priority(m, shared), intv(m.get("regras")));
            case "parado":
                return new StandPolicy(priority(m, shared));
            case "roteiro":
                return new ScriptedPolicy(priority(m, shared));
            case "rede": {
                Network net = new Network(intArray(m.get("camadas")), dblArray(m.get("pesos")), intv(m.get("ligacoes")));
                return new NeuralPolicy(net, dbl(m.get("bonus")), decPolicy(m.get("base"), shared), dbl(m.get("intervalo")));
            }
            case "guiada":
                return new GuidedPolicy((NeuralPolicy) decPolicy(m.get("rede"), shared),
                        toList(m.get("dicas"), FightCodec::decArenaModelGuideline));
            default:
                throw new IllegalArgumentException("unknown brain: " + kind);
        }
    }

    private static List<String> priority(Map<String, Object> m, List<String> shared) {
        List<String> p = toList(m.get("prioridade"), FightCodecBase::str);
        return shared != null && shared.equals(p) ? shared : p;
    }

    // ------------------------------------------------------------------ item effects (final fields)

    public static Map<String, Object> encItemEffect(ItemEffect e) {
        if (e == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("item", e.item);
        m.put("p", e.p);
        return m;
    }

    public static ItemEffect decItemEffect(Object o) {
        if (o == null) {
            return null;
        }
        Map<String, Object> m = (Map<String, Object>) o;
        return new ItemEffect(str(m.get("item")), treeMap(m.get("p")));
    }

    // ------------------------------------------------------------------ plain values

    public static double dbl(Object v) {
        return v == null ? 0 : ((Number) v).doubleValue();
    }

    public static Double dblOrNull(Object v) {
        return v == null ? null : ((Number) v).doubleValue();
    }

    public static int intv(Object v) {
        return v == null ? 0 : ((Number) v).intValue();
    }

    public static Integer intOrNull(Object v) {
        return v == null ? null : ((Number) v).intValue();
    }

    public static boolean bool(Object v) {
        return v != null && (Boolean) v;
    }

    public static Boolean boolOrNull(Object v) {
        return (Boolean) v;
    }

    /** Whole numbers of 64 bits travel as texts (a browser's numbers hold 53). */
    public static long lng(Object v) {
        return v == null ? 0 : v instanceof String ? Long.parseLong((String) v) : ((Number) v).longValue();
    }

    public static Long lngOrNull(Object v) {
        return v == null ? null : lng(v);
    }

    public static String lngText(Long v) {
        return v == null ? null : String.valueOf(v);
    }

    public static String str(Object v) {
        return (String) v;
    }

    public static Object tree(Object v) {
        return v;
    }

    public static Map<String, Object> treeMap(Object v) {
        return (Map<String, Object>) v;
    }

    public static List<Map<String, Object>> treeMaps(Object v) {
        return (List<Map<String, Object>>) v;
    }

    public static List<Double> dblList(double[] a) {
        if (a == null) {
            return null;
        }
        List<Double> l = new ArrayList<>(a.length);
        for (double d : a) {
            l.add(d);
        }
        return l;
    }

    public static List<Integer> intList(int[] a) {
        if (a == null) {
            return null;
        }
        List<Integer> l = new ArrayList<>(a.length);
        for (int d : a) {
            l.add(d);
        }
        return l;
    }

    public static double[] dblArray(Object v) {
        if (v == null) {
            return null;
        }
        List<Object> l = (List<Object>) v;
        double[] a = new double[l.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = dbl(l.get(i));
        }
        return a;
    }

    public static int[] intArray(Object v) {
        if (v == null) {
            return null;
        }
        List<Object> l = (List<Object>) v;
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = intv(l.get(i));
        }
        return a;
    }

    public static double[][] dblMatrix(Object v) {
        if (v == null) {
            return null;
        }
        List<Object> l = (List<Object>) v;
        double[][] a = new double[l.size()][];
        for (int i = 0; i < a.length; i++) {
            a[i] = dblArray(l.get(i));
        }
        return a;
    }

    public static <T> List<Object> list(List<T> l, Function<T, Object> f) {
        if (l == null) {
            return null;
        }
        List<Object> out = new ArrayList<>(l.size());
        for (T x : l) {
            out.add(f.apply(x));
        }
        return out;
    }

    public static <T> Map<String, Object> map(Map<String, T> m, Function<T, Object> f) {
        if (m == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, T> e : m.entrySet()) {
            out.put(e.getKey(), f.apply(e.getValue()));
        }
        return out;
    }

    public static <T> List<T> toList(Object v, Function<Object, T> f) {
        if (v == null) {
            return null;
        }
        List<Object> l = (List<Object>) v;
        List<T> out = new ArrayList<>(l.size());
        for (Object x : l) {
            out.add(f.apply(x));
        }
        return out;
    }

    public static <T> Map<String, T> toMap(Object v, Function<Object, T> f) {
        if (v == null) {
            return null;
        }
        Map<String, Object> m = (Map<String, Object>) v;
        Map<String, T> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : m.entrySet()) {
            out.put(e.getKey(), f.apply(e.getValue()));
        }
        return out;
    }

    // ------------------------------------------------------------------ Rodada 38: the planner's maps by number, sets

    /** A map keyed by numbers (item ids, levels) as a tree: the keys written as texts, in the map's order. */
    public static <K, T> Map<String, Object> keyedMap(Map<K, T> m, Function<T, Object> f) {
        if (m == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<K, T> e : m.entrySet()) {
            out.put(String.valueOf(e.getKey()), f.apply(e.getValue()));
        }
        return out;
    }

    /** Back: the keys read as longs or as ints. */
    public static <K, T> Map<K, T> toKeyedMap(Object v, boolean longKeys, Function<Object, T> f) {
        return v == null ? null : fill(new LinkedHashMap<>(), v, longKeys, f);
    }

    /** The same into a sorted map (the XP table). */
    public static <K, T> java.util.TreeMap<K, T> toKeyedTree(Object v, boolean longKeys, Function<Object, T> f) {
        return v == null ? null : fill(new java.util.TreeMap<>(), v, longKeys, f);
    }

    private static <K, T, M extends Map<K, T>> M fill(M out, Object v, boolean longKeys, Function<Object, T> f) {
        for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
            Object key = longKeys ? (Object) Long.valueOf(Long.parseLong(e.getKey())) : (Object) Integer.valueOf(Integer.parseInt(e.getKey()));
            out.put((K) key, f.apply(e.getValue()));
        }
        return out;
    }

    /** A set is written as a list; read back in the list's order. */
    public static <T> java.util.Set<T> toSet(Object v, Function<Object, T> f) {
        if (v == null) {
            return null;
        }
        java.util.Set<T> out = new java.util.LinkedHashSet<>();
        for (Object x : (List<Object>) v) {
            out.add(f.apply(x));
        }
        return out;
    }
}
