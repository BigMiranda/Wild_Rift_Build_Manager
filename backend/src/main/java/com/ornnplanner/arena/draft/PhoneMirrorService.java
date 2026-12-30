package com.ornnplanner.arena.draft;

import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Keeps the user's own scrcpy open (local only, docs/ao-vivo-celular.md): when the cable slips and the mirror ends by
 * itself, it opens again as soon as the PC sees the phone. Closing its window is the user's word, and it stays closed. It
 * only opens the program: nothing here taps or reads the phone.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class PhoneMirrorService {

    /** scrcpy's exit code when the window was closed by the user (2 = the phone went away, 1 = it could not start). */
    private static final int CLOSED = 0;

    public static class State {
        /** The app keeps it open. */
        public boolean ligado;
        /** aberto | esperando (no phone on the PC); null = off. */
        public String etapa;
        public String aviso;
        /** How many times it was opened again by itself. */
        public int voltas;
    }

    private final String program;
    private final String adb;
    private final long every;
    private State state = new State();
    private Process process;
    private Thread keeper;

    public PhoneMirrorService(@Value("${planner.scrcpy:}") String program, @Value("${planner.adb:}") String adb,
                              @Value("${planner.scrcpy.every-ms:1000}") long every) {
        this.program = program;
        this.adb = adb;
        this.every = every;
    }

    public synchronized State state() {
        State s = new State();
        s.ligado = state.ligado;
        s.etapa = state.etapa;
        s.aviso = state.aviso;
        s.voltas = state.voltas;
        return s;
    }

    public synchronized State start() {
        if (state.ligado) {
            return state();
        }
        state = new State();
        Path scrcpy = find();
        if (scrcpy == null) {
            state.aviso = "Não achei o scrcpy. Diga onde ele está em planner.scrcpy, no application.properties.";
            return state();
        }
        if (ProcessHandle.allProcesses().anyMatch(p -> p.info().command().map(c -> Path.of(c).getFileName().toString().equalsIgnoreCase(scrcpy.getFileName().toString())).orElse(false))) {
            state.aviso = "O scrcpy já está aberto. Feche a janela dele e ligue de novo, para o app poder reabrir quando o cabo soltar.";
            return state();
        }
        state.ligado = true;
        state.etapa = "esperando";
        keeper = new Thread(() -> keep(scrcpy), "espelho-do-celular");
        keeper.setDaemon(true);
        keeper.start();
        return state();
    }

    /** Stops keeping it, and closes the window the app opened. */
    @PreDestroy
    public synchronized State stop() {
        if (keeper != null) {
            keeper.interrupt();
            keeper = null;
        }
        if (process != null) {
            process.destroy();
            process = null;
        }
        state = new State();
        return state();
    }

    private void keep(Path scrcpy) {
        Path with = adbFor(scrcpy);
        boolean opened = false;
        int failed = 0;
        try {
            while (true) {
                if (!phone(with)) {
                    tell("esperando");
                    Thread.sleep(every);
                    continue;
                }
                ProcessBuilder pb = new ProcessBuilder(scrcpy.toString()).directory(scrcpy.getParent().toFile());
                pb.environment().put("ADB", with.toString());      // one adb for everybody: two versions end each other's server
                pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
                Process p = pb.start();
                synchronized (this) {
                    if (keeper != Thread.currentThread()) {
                        p.destroy();
                        return;
                    }
                    process = p;
                    state.etapa = "aberto";
                    state.aviso = null;
                    state.voltas += opened ? 1 : 0;
                }
                opened = true;
                long from = System.currentTimeMillis();
                int code = p.waitFor();
                if (code == CLOSED) {
                    finish(null);
                    return;
                }
                failed = code == 1 && System.currentTimeMillis() - from < 10_000 ? failed + 1 : 0;
                if (failed >= 5) {
                    finish("O scrcpy não conseguiu abrir. Confira se o celular está desbloqueado e aceitou a depuração USB.");
                    return;
                }
                tell("esperando");
                Thread.sleep(every);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            finish("O scrcpy não abriu: " + e.getMessage());
        }
    }

    private synchronized void tell(String stage) {
        if (keeper == Thread.currentThread()) {
            state.etapa = stage;
        }
    }

    private synchronized void finish(String why) {
        if (keeper == Thread.currentThread()) {
            keeper = null;
            process = null;
            state = new State();
            state.aviso = why;
        }
    }

    /** Whether the PC sees a phone that accepted it. */
    private boolean phone(Path with) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(with.toString(), "devices").redirectErrorStream(true).start();
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            r.lines().forEach(lines::add);
        }
        p.waitFor(10, TimeUnit.SECONDS);
        return lines.stream().anyMatch(l -> l.endsWith("\tdevice"));
    }

    /** The one told in the configuration, else the newest of the user's Downloads. */
    private Path find() {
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

    /** The same adb the reader and the collector use (coletor.find_adb), else scrcpy's own. */
    private Path adbFor(Path scrcpy) {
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
            } catch (java.nio.file.InvalidPathException e) {
                // a broken entry of the PATH
            }
        }
        return scrcpy.resolveSibling("adb.exe");
    }
}
