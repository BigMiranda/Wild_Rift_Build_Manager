package com.ornnplanner.engine;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 36: the core (nucleo/) is the app's fight with nothing of the app around it. No Spring, JDBC, Jackson or YAML
 * class in its sources (the backend maps the core's own annotations to Jackson, seed/NucleoJson), none of the backend's
 * classes, and none of the math or text calls that give other bits in the browser (they go through DetMath and Fmt).
 * Its pom.xml has no dependency, so a slip also fails its own compile; this test says which file.
 */
class NucleoBoundaryTest {

    static final Path CORE = Paths.get("../nucleo/src/main/java");
    static final Path BACKEND = Paths.get("src/main/java");

    static List<Path> sources(Path root) throws Exception {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> p.toString().endsWith(".java")).sorted().collect(Collectors.toList());
        }
    }

    @Test
    void theCoreImportsNothingOfTheFrameworks() throws Exception {
        Pattern forbidden = Pattern.compile("\\b(org\\.springframework|com\\.fasterxml|org\\.yaml|java\\.sql|javax\\.sql"
                + "|org\\.sqlite|com\\.zaxxer|javax\\.annotation|org\\.slf4j)\\.");
        List<String> bad = new ArrayList<>();
        List<Path> files = sources(CORE);
        assertTrue(files.size() > 40, "the core's sources: " + files.size());
        for (Path p : files) {
            Matcher m = forbidden.matcher(Files.readString(p, StandardCharsets.UTF_8));
            if (m.find()) {
                bad.add(CORE.relativize(p) + ": " + m.group());
            }
        }
        assertEquals(List.of(), bad);
    }

    @Test
    void theCoreUsesNoClassOfTheBackend() throws Exception {
        // every class the backend declares: none of them may be named by a core source
        List<String> backendClasses = new ArrayList<>();
        for (Path p : sources(BACKEND)) {
            String rel = BACKEND.relativize(p).toString().replace('\\', '/').replace('/', '.');
            backendClasses.add(rel.substring(0, rel.length() - ".java".length()));
        }
        List<String> bad = new ArrayList<>();
        for (Path p : sources(CORE)) {
            String text = Files.readString(p, StandardCharsets.UTF_8);
            for (String c : backendClasses) {
                if (Pattern.compile("\\b" + Pattern.quote(c) + "\\b").matcher(text).find()) {
                    bad.add(CORE.relativize(p) + " -> " + c);
                }
            }
        }
        assertEquals(List.of(), bad);
    }

    @Test
    void theCoreWritesNoBitsThatTheBrowserWritesOtherwise() throws Exception {
        Pattern risky = Pattern.compile("(?<![\\w.])(StrictMath|Math)\\.(sin|cos|tan|atan2|atan|asin|acos|hypot|tanh|sinh|cosh|exp"
                + "|expm1|log|log10|log1p|pow|cbrt|toRadians|toDegrees)\\(|String\\.format\\(|\\.mapToDouble\\([^;]*\\)\\.(sum|average)\\(\\)"
                + "|new (java\\.util\\.)?Hash(Map|Set)<|SplittableRandom|java\\.util\\.Random\\b|new Random\\(");
        List<String> bad = new ArrayList<>();
        for (Path p : sources(CORE)) {
            if (p.endsWith("DetMath.java") || p.endsWith("Fmt.java")) {
                continue;
            }
            String[] lines = Files.readString(p, StandardCharsets.UTF_8).split("\n");
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                if (line.startsWith("*") || line.startsWith("//")) {
                    continue;
                }
                Matcher m = risky.matcher(lines[i]);
                if (m.find()) {
                    bad.add(CORE.relativize(p) + ":" + (i + 1) + " " + m.group());
                }
            }
        }
        assertEquals(List.of(), bad);
    }
}
