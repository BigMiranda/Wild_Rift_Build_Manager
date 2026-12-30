package com.ornnplanner.live;

import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * OBS as its own small page tells it (local only, frontend pages/ObsControl.jsx, docs/ao-vivo-estudio.md): whether it is
 * live and recording, and the two orders the app gives it, to start and to stop a recording. Starting and ending the live
 * stay in OBS, with the user.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ObsLinkService {

    /** The page speaks every 5 s: after this long (ms) without a word, OBS is taken as closed. */
    private static final long QUIET = 20_000;

    public static class State {
        /** The page is open in OBS. */
        public boolean ligado;
        /** OBS lets that page start and stop recordings. */
        public boolean controla;
        public boolean aoVivo;
        public boolean gravando;
        /** When the recording began (ms). */
        public long desde;
    }

    private final PhoneScreenService screen;
    private final Cast pages = new Cast();
    private State state = new State();
    private long heard;

    public ObsLinkService(PhoneScreenService screen) {
        this.screen = screen;
    }

    public SseEmitter follow() {
        return pages.follow(null);
    }

    /** {aoVivo, gravando, controla, desde}, as the page sees OBS. */
    public void told(Map<String, Object> now) {
        State s = new State();
        s.ligado = true;
        s.controla = Boolean.TRUE.equals(now.get("controla"));
        s.aoVivo = Boolean.TRUE.equals(now.get("aoVivo"));
        s.gravando = Boolean.TRUE.equals(now.get("gravando"));
        s.desde = now.get("desde") instanceof Number ? ((Number) now.get("desde")).longValue() : 0;
        synchronized (this) {
            state = s;
            heard = System.currentTimeMillis();
        }
        screen.live(s.aoVivo);
    }

    public State state() {
        State s;
        synchronized (this) {
            if (state.ligado && System.currentTimeMillis() - heard > QUIET) {
                state = new State();
            }
            s = state;
        }
        if (!s.ligado) {
            screen.live(false);
        }
        return s;
    }

    /** gravar | parar; false = nobody in OBS to obey. */
    public boolean order(String what) {
        if (!state().controla || !pages.heard()) {
            return false;
        }
        pages.tell(Map.of("ordem", what));
        return true;
    }
}
