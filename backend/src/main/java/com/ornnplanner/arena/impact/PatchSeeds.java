package com.ornnplanner.arena.impact;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which seed file each patch reads (pure). A versioned seed is {@code <base>_<suffix>.yml} with the suffix the patch
 * with '_' for '.' ("7.3h" -> "7_3h"); a patch without its own file reads the newest older one (7.3g has no macro of
 * its own: it reads macro_7_3d.yml).
 */
public final class PatchSeeds {

    private static final Pattern FILE = Pattern.compile("^(.+?)_(\\d+_\\d+[a-z]?)\\.yml$");
    private static final Pattern SUFFIX = Pattern.compile("^(\\d+)_(\\d+)([a-z]?)$");

    private PatchSeeds() {
    }

    /** "7.3h" -> "7_3h". */
    public static String suffix(String patch) {
        return patch.trim().replace('.', '_');
    }

    /** "7_3h" -> "7.3h". */
    public static String patch(String suffix) {
        return suffix.replace('_', '.');
    }

    /** Patch order by numbers, then the letter ("7_3" < "7_3b" < "7_3h" < "7_10"). */
    public static final Comparator<String> ORDER = (a, b) -> {
        Matcher x = SUFFIX.matcher(suffix(a));
        Matcher y = SUFFIX.matcher(suffix(b));
        if (!x.matches() || !y.matches()) {
            return suffix(a).compareTo(suffix(b));
        }
        int c = Integer.compare(Integer.parseInt(x.group(1)), Integer.parseInt(y.group(1)));
        if (c == 0) {
            c = Integer.compare(Integer.parseInt(x.group(2)), Integer.parseInt(y.group(2)));
        }
        return c != 0 ? c : x.group(3).compareTo(y.group(3));
    };

    /** The versions of each base among file names ("loja_7_3h.yml"), sorted old to new. */
    public static Map<String, List<String>> versions(Collection<String> fileNames) {
        Map<String, TreeSet<String>> by = new LinkedHashMap<>();
        for (String f : fileNames) {
            Matcher m = FILE.matcher(f);
            if (m.matches()) {
                by.computeIfAbsent(m.group(1), k -> new TreeSet<>(ORDER)).add(m.group(2));
            }
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        by.forEach((k, v) -> out.put(k, new ArrayList<>(v)));
        return out;
    }

    /** The file of a base for a patch: its own, else the newest older one; null when the base starts after it. */
    public static String fileFor(String base, String patch, Map<String, List<String>> versions) {
        String found = null;
        for (String v : versions.getOrDefault(base, List.of())) {
            if (ORDER.compare(v, suffix(patch)) <= 0) {
                found = v;
            }
        }
        return found == null ? null : base + "_" + found + ".yml";
    }

    /** The patches some of the bases have a file of (old to new), as "7.3h". */
    public static List<String> patches(Map<String, List<String>> versions, Collection<String> bases) {
        TreeSet<String> all = new TreeSet<>(ORDER);
        for (String b : bases) {
            all.addAll(versions.getOrDefault(b, List.of()));
        }
        List<String> out = new ArrayList<>();
        for (String s : all) {
            out.add(patch(s));
        }
        return out;
    }

    /** Property key -> file name of each seed for a patch ({@code seeds}: property key -> base). */
    public static Map<String, String> files(Map<String, String> seeds, String patch, Map<String, List<String>> versions) {
        Map<String, String> out = new LinkedHashMap<>();
        seeds.forEach((key, base) -> {
            String f = fileFor(base, patch, versions);
            if (f != null) {
                out.put(key, f);
            }
        });
        return out;
    }
}
