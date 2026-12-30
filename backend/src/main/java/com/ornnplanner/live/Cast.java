package com.ornnplanner.live;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Pages that listen: what is told goes to all of them, in order, and a closed one leaves by itself. */
final class Cast {

    private final List<SseEmitter> pages = new CopyOnWriteArrayList<>();

    /** A page that arrives, with what it needs to know first (null = nothing). */
    SseEmitter follow(Object first) {
        SseEmitter e = new SseEmitter(0L);
        e.onCompletion(() -> pages.remove(e));
        e.onTimeout(() -> pages.remove(e));
        e.onError(x -> pages.remove(e));
        pages.add(e);
        if (first != null) {
            send(e, first);
        }
        return e;
    }

    void tell(Object what) {
        pages.forEach(e -> send(e, what));
    }

    boolean heard() {
        return !pages.isEmpty();
    }

    private void send(SseEmitter e, Object what) {
        synchronized (e) {
            try {
                e.send(what);
            } catch (Exception gone) {
                pages.remove(e);
            }
        }
    }
}
