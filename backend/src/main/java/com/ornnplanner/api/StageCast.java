package com.ornnplanner.api;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What the user does on the analysis screen, as it happens, for the OBS page (docs/ao-vivo-analise.md): the part open, the
 * thing picked, the pointer and its clicks. Nothing is kept but the last part and pick, in memory.
 */
@Component
public class StageCast {

    private final List<SseEmitter> pages = new CopyOnWriteArrayList<>();
    private final Map<String, Object> now = new LinkedHashMap<>();

    /** A page that follows it: first what is open now, then each move. */
    public SseEmitter follow() {
        SseEmitter e = new SseEmitter(0L);
        e.onCompletion(() -> pages.remove(e));
        e.onTimeout(() -> pages.remove(e));
        e.onError(x -> pages.remove(e));
        pages.add(e);
        send(e, current());
        return e;
    }

    private Map<String, Object> current() {
        synchronized (now) {
            return new LinkedHashMap<>(now);
        }
    }

    /** {x, y (0-1 of the screen drawn), clique, parte, alvo}: only what changed. */
    public void tell(Map<String, Object> move) {
        synchronized (now) {
            for (String k : List.of("parte", "alvo")) {
                if (move.containsKey(k)) {
                    now.put(k, move.get(k));
                }
            }
        }
        pages.forEach(e -> send(e, move));
    }

    private void send(SseEmitter e, Map<String, Object> what) {
        synchronized (e) {
            try {
                e.send(what);
            } catch (Exception gone) {      // the page was closed
                pages.remove(e);
            }
        }
    }
}
