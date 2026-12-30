package com.ornnplanner.live;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Where the user's scrcpy and adb are, and the phone seen through them. */
@Component
public class PhoneTools {

    private final String program;
    private final String adb;

    public PhoneTools(@Value("${planner.scrcpy:}") String program, @Value("${planner.adb:}") String adb) {
        this.program = program;
        this.adb = adb;
    }

    /** scrcpy: the one told in the configuration, else the newest of the user's Downloads; null = none. */
    public Path scrcpy() {
        if (!program.isBlank()) {
            Path p = Path.of(program);
            return Files.isRegularFile(p) ? p : null;
        }
        Path downloads = Path.of(System.getProperty("user.home"), "Downloads");
        try (Stream<Path> in = Files.list(downloads)) {
            return in.filter(d -> d.getFileName().toString().startsWith("scrcpy")).map(d -> d.resolve("scrcpy.exe")).filter(Files::isRegularFile)
                    .max(Comparator.comparing(p -> p.toFile().lastModified())).orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    /** The same adb the reader and the collector use (coletor.find_adb), else scrcpy's own: two versions end each other's server. */
    public Path adb(Path scrcpy) {
        List<String> all = new ArrayList<>(List.of(adb, String.valueOf(System.getenv("ADB"))));
        for (String d : String.valueOf(System.getenv("PATH")).split(File.pathSeparator)) {
            all.add(d + File.separator + "adb.exe");
        }
        all.add(System.getenv("LOCALAPPDATA") + "\\Android\\Sdk\\platform-tools\\adb.exe");
        for (String c : all) {
            try {
                if (!c.isBlank() && Files.isRegularFile(Path.of(c))) {
                    return Path.of(c);
                }
            } catch (InvalidPathException e) {
                // a broken entry of the PATH
            }
        }
        return scrcpy.resolveSibling("adb.exe");
    }

    /** What a program answers, a line each; it fails when the program does, with what it said. */
    public static List<String> run(List<String> command) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        p.getOutputStream().close();
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            r.lines().forEach(lines::add);
        }
        if (!p.waitFor(20, TimeUnit.SECONDS)) {
            p.destroy();
            throw new IOException("sem resposta");
        }
        if (p.exitValue() != 0) {
            throw new IOException(lines.isEmpty() ? "código " + p.exitValue() : lines.get(lines.size() - 1));
        }
        return lines;
    }

    /** Whether the PC sees a phone that accepted it. */
    public boolean phone(Path with) throws InterruptedException {
        try {
            return run(List.of(with.toString(), "devices")).stream().anyMatch(l -> l.endsWith("\tdevice"));
        } catch (IOException e) {
            return false;
        }
    }

    /** Ends adb's server so that the next command starts one that looks for phones again; not while it knows of any phone, which others may be using. */
    public void lookAgain(Path with) throws InterruptedException {
        try {
            if (run(List.of(with.toString(), "devices")).stream().noneMatch(l -> l.contains("\t"))) {
                run(List.of(with.toString(), "kill-server"));
            }
        } catch (IOException e) {
            // no server to end: the next command starts one
        }
    }
}
