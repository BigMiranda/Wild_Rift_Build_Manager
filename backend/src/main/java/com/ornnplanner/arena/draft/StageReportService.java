package com.ornnplanner.arena.draft;

import com.ornnplanner.publico.PublicMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * {@link StageReportModel} over every real match, for the stream's pause (local only). Worked out in the background and only
 * again when the matches change: the page that asks gets what is ready, never a wait.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class StageReportService {

    private static final Logger LOG = LoggerFactory.getLogger(StageReportService.class);
    private static final long LOOK_EVERY = 15_000;

    private final JdbcTemplate jdbc;
    private final RealMatchReportService reports;
    private final DraftService draft;
    private Map<String, Object> ready = Map.of();
    private String version = "-";
    private String wanted = "-";
    private long lookedAt;

    public StageReportService(JdbcTemplate jdbc, RealMatchReportService reports, DraftService draft) {
        this.draft = draft;
        this.jdbc = jdbc;
        this.reports = reports;
    }

    /** Changes when a newer report is ready. */
    public synchronized String version() {
        long now = System.currentTimeMillis();
        if (now - lookedAt >= LOOK_EVERY) {
            lookedAt = now;
            String stamp = jdbc.queryForObject("SELECT COUNT(*) || '.' || COALESCE(MAX(id), 0) || '.' || COALESCE(SUM(estado = 'confirmada'), 0) || '.' "
                    + "|| COALESCE(MAX(lido_em), '') FROM partida_importada", String.class);
            if (!wanted.equals(stamp)) {
                wanted = stamp;
                Thread t = new Thread(() -> work(stamp), "relatorio-da-pausa");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                t.start();
            }
        }
        return version;
    }

    /** The report ready now; empty = none yet. */
    public synchronized Map<String, Object> report() {
        version();
        return ready;
    }

    private void work(String stamp) {
        try {
            List<RealMatchReportModel.Match> all = reports.matches(false, RealMatchReportService.EVERYONE);
            // "me" is the user's side of their own matches (a colleague's match has nobody marked)
            Map<String, List<String>> lanes = draft.possibleLanes(null);
            Map<String, Object> out = StageReportModel.report(all, reports.withIds(RealItemImpactModel.history(all, reports.settings(), reports.cuts())),
                    (champion, lane) -> lanes.getOrDefault(champion, List.of()).contains(lane), reports.finishedItems()::contains);
            reports.itemIds(out);
            synchronized (this) {
                ready = out;
                version = stamp;
            }
        } catch (RuntimeException e) {
            LOG.warn("O relatório da pausa falhou", e);
        }
    }
}
