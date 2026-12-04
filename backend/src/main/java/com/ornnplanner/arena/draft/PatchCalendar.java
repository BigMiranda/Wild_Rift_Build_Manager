package com.ornnplanner.arena.draft;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Rodada 24, part 1: the patch of a match by its date (seed calendario_patches.yml): the last patch that started on or
 * before the match's day. The end screens never show the patch; the user can correct it on the match.
 */
public final class PatchCalendar {

    public static final class Entry {
        public final String patch;
        public final String start;

        Entry(String patch, String start) {
            this.patch = patch;
            this.start = start;
        }
    }

    private final List<Entry> entries;

    public PatchCalendar(List<Entry> entries) {
        this.entries = List.copyOf(entries);
    }

    @SuppressWarnings("unchecked")
    public static PatchCalendar load() {
        try (InputStream in = PatchCalendar.class.getResourceAsStream("/seed/calendario_patches.yml")) {
            if (in == null) {
                return new PatchCalendar(List.of());
            }
            Map<String, Object> y = new Yaml().load(in);
            List<Entry> out = new ArrayList<>();
            for (Map<String, Object> p : (List<Map<String, Object>>) y.getOrDefault("patches", List.of())) {
                out.add(new Entry(String.valueOf(p.get("patch")), String.valueOf(p.get("inicio"))));
            }
            out.sort((a, b) -> a.start.compareTo(b.start));
            return new PatchCalendar(out);
        } catch (IOException e) {
            throw new IllegalStateException("calendario_patches.yml", e);
        }
    }

    /** The patch of a match played at `dateTime` ("2026-12-03T23:39"; only the day counts); null before the first. */
    public String patchAt(String dateTime) {
        if (dateTime == null || dateTime.length() < 10) {
            return null;
        }
        String day = dateTime.substring(0, 10);
        String found = null;
        for (Entry e : entries) {
            if (e.start.compareTo(day) <= 0) {
                found = e.patch;
            }
        }
        return found;
    }

    public List<String> patches() {
        List<String> out = new ArrayList<>();
        for (Entry e : entries) {
            out.add(e.patch);
        }
        return out;
    }
}
