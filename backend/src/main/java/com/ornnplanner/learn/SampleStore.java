package com.ornnplanner.learn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Rodada 21.b, part 1: writes the data set ({@link Samples}) to the tables {@code amostra_luta} and
 * {@code amostra_partida}, without slowing who makes the fights: a share of the fights is kept ({@code
 * planner.learn.fight-share}, every match), they wait in a bounded queue (a full queue drops) and one background thread
 * writes them in batches; each table keeps about {@code planner.learn.max-rows} rows (the oldest go, looked at every
 * {@link #TRIM_EVERY} new rows). The database has a single connection, shared with the fights and the screens: a batch
 * is one transaction (a commit per row held it for seconds), and rows wait a little to go together.
 */
@Component
@Profile("!" + PublicMode.PROFILE)
public class SampleStore {

    private static final Logger log = LoggerFactory.getLogger(SampleStore.class);
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    /** The measures of a fight row, in this order (the export's dictionary describes them). */
    public static final List<String> MEASURES = List.of("dano_causado", "dano_recebido", "tempo_vivo", "duracao", "controle",
            "curas", "escudos", "ouro", "xp", "distancia", "no_alcance", "recuos", "trocas_por_min", "iniciou", "ultimate");

    /** Rows of a batch, and how long the first one waits for the others. */
    static final int BATCH = 500;
    static final long GATHER_MS = 2000;
    /** New rows of a table between two looks at its size (counting reads the whole table). */
    static final int TRIM_EVERY = 1000;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final double share;
    private final int maxRows;
    private final boolean enabled;
    private final String patch;
    private final BlockingQueue<Object> queue = new ArrayBlockingQueue<>(20_000);
    private volatile boolean running = true;
    private Thread writer;
    private long dropped;
    /** Rows written to each table since it was last trimmed (a table not here was not looked at yet). */
    private final Map<String, Integer> sinceTrim = new java.util.HashMap<>();

    public SampleStore(JdbcTemplate jdbc, PlatformTransactionManager transactions, @Value("${planner.learn.fight-share:0.2}") double share,
                       @Value("${planner.learn.max-rows:200000}") int maxRows,
                       @Value("${planner.learn.enabled:true}") boolean enabled,
                       @Value("${planner.seed.champions:classpath:seed/campeoes_7_3i.yml}") String championsFile) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
        this.share = share;
        this.maxRows = maxRows;
        this.enabled = enabled;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("_(\\d+_\\d+[a-z]?)\\.yml").matcher(championsFile);
        this.patch = m.find() ? m.group(1).replace('_', '.') : null;
    }

    @PostConstruct
    void start() {
        if (!enabled) {
            return;
        }
        Samples.sink(f -> {
            if (ThreadLocalRandom.current().nextDouble() < share && !queue.offer(f)) {
                dropped++;
            }
        }, m -> {
            if (!queue.offer(m)) {
                dropped++;
            }
        });
        writer = new Thread(this::loop, "amostras");
        writer.setDaemon(true);
        writer.start();
    }

    @PreDestroy
    void stop() {
        if (enabled) {
            Samples.sink(null, null);   // a context that never set the sink (a side of the patch impact) leaves it alone
        }
        running = false;
        if (writer != null) {
            writer.interrupt();
        }
    }

    private void loop() {
        List<Object> batch = new ArrayList<>();
        while (running) {
            try {
                Object first = queue.poll(2, TimeUnit.SECONDS);
                if (first == null) {
                    continue;
                }
                batch.add(first);
                long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(GATHER_MS);
                while (batch.size() < BATCH) {
                    queue.drainTo(batch, BATCH - batch.size());
                    long left = until - System.nanoTime();
                    if (batch.size() >= BATCH || left <= 0) {
                        break;
                    }
                    Object next = queue.poll(left, TimeUnit.NANOSECONDS);
                    if (next != null) {
                        batch.add(next);
                    }
                }
                write(batch);
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                log.warn("Amostras: {} linha(s) não gravada(s): {}", batch.size(), e.getMessage());
            } finally {
                batch.clear();
            }
        }
    }

    void write(List<Object> batch) {
        String now = Instant.now().toString();
        List<Object[]> fights = new ArrayList<>();
        List<Object[]> matches = new ArrayList<>();
        for (Object o : batch) {
            if (o instanceof Samples.Fight) {
                Samples.Fight f = (Samples.Fight) o;
                fights.add(new Object[] {now, patch, f.kind, f.champion, f.team, f.lane, f.style, f.level, f.minute, json(f.items),
                    json(f.runes), json(f.spells), f.gold, f.xp, json(f.allies), json(f.enemies), json(f.measures),
                    f.cleanWin ? 1 : 0, f.survived ? 1 : 0, f.advantage});
            } else if (o instanceof Samples.Match) {
                Samples.Match m = (Samples.Match) o;
                matches.add(new Object[] {now, patch, json(m.blue), json(m.red), json(m.roles), json(m.builds), json(m.styles),
                    m.winner, m.minutes, m.gold10, m.gold15, m.gold20, json(m.states)});
            }
        }
        tx.executeWithoutResult(status -> insert(fights, matches));
        if (!fights.isEmpty()) {
            trim("amostra_luta", fights.size());
        }
        if (!matches.isEmpty()) {
            trim("amostra_partida", matches.size());
        }
    }

    private void insert(List<Object[]> fights, List<Object[]> matches) {
        if (!fights.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO amostra_luta (created_at, patch, kind, champion, team, lane, style, level, minute, items, "
                    + "runes, spells, gold, xp, allies, enemies, measures, clean_win, survived, advantage) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", fights);
        }
        if (!matches.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO amostra_partida (created_at, patch, blue, red, roles, builds, styles, winner, minutes, "
                    + "gold10, gold15, gold20, estados) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", matches);
        }
    }

    private void trim(String table, int added) {
        Integer since = sinceTrim.get(table);
        if (since != null && since + added < TRIM_EVERY) {
            sinceTrim.put(table, since + added);
            return;
        }
        sinceTrim.put(table, 0);
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        if (n != null && n > maxRows) {
            jdbc.update("DELETE FROM " + table + " WHERE id IN (SELECT id FROM " + table + " ORDER BY id LIMIT ?)", n - maxRows);
        }
    }

    /** How many rows each table holds, what the queue waits with and how many were dropped (the screen). */
    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", enabled);
        out.put("fightShare", share);
        out.put("maxRows", maxRows);
        out.put("fights", jdbc.queryForObject("SELECT COUNT(*) FROM amostra_luta", Long.class));
        out.put("matches", jdbc.queryForObject("SELECT COUNT(*) FROM amostra_partida", Long.class));
        out.put("waiting", queue.size());
        out.put("dropped", dropped);
        return out;
    }

    private static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }
}
