package com.ornnplanner.arena.draft;

import com.ornnplanner.live.PhoneTools;
import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.nio.file.Path;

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

    private final PhoneTools tools;
    private final long every;
    private State state = new State();
    private Process process;
    private Thread keeper;

    public PhoneMirrorService(PhoneTools tools, @Value("${planner.scrcpy.every-ms:1000}") long every) {
        this.tools = tools;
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
        Path scrcpy = tools.scrcpy();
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
        Path with = tools.adb(scrcpy);
        boolean opened = false;
        int failed = 0;
        try {
            while (true) {
                if (!tools.phone(with)) {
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
}
