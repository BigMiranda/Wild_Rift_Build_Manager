package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.page.ChampionPageService;
import com.ornnplanner.publico.PublicMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the championship draft on the stream says of each champion (docs/ao-vivo-obs.md): its page's main build, what
 * changes in it by the enemies, and what the app takes it for. The OBS page asks every second, and the pages take half a
 * minute to be read again after a collection: here nobody waits, the last reading stands until the next one is ready.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class DraftFacts {

    /** The names of the champion's page (frontend championPage.js › adaptPath reads both). */
    public static class Fact {
        public String classe;
        public String dano;
        public List<String> tem = new ArrayList<>();
        /** reais | subclasse | classe | usuario: whose builds the path was read from, and how many are the champion's own. */
        public String origem;
        public int builds;
        /** The path most of its builds take; null = no build known. */
        public String nome;
        public List<ChampionPageService.Item> itens = new ArrayList<>();
        public List<ChampionPageService.Change> muda = new ArrayList<>();
    }

    private static final Logger LOG = LoggerFactory.getLogger(DraftFacts.class);
    private static final long AGAIN = 60_000;

    private final ChampionPageService pages;
    private Map<String, Fact> facts = Map.of();
    private List<ChampionPageService.Rule> rules = List.of();
    private int version;
    private long readAt;
    private boolean reading;

    public DraftFacts(ChampionPageService pages) {
        this.pages = pages;
    }

    /** Changes when a new reading is ready; asking is what starts one. */
    public synchronized int version() {
        if (!reading && System.currentTimeMillis() - readAt > AGAIN) {
            reading = true;
            Thread t = new Thread(this::read, "fichas-do-draft");
            t.setDaemon(true);
            t.start();
        }
        return version;
    }

    /** {campeoes: name -> fact, regras}: of these champions, as last read. */
    public synchronized Map<String, Object> of(Collection<String> champions) {
        Map<String, Fact> some = new LinkedHashMap<>();
        for (String c : champions) {
            if (facts.containsKey(c)) {
                some.put(c, facts.get(c));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeoes", some);
        out.put("regras", rules);
        return out;
    }

    void read() {
        ChampionPageService.All all = null;
        try {
            all = pages.all();
        } catch (RuntimeException e) {
            LOG.warn("As fichas do draft não foram lidas", e);
        }
        synchronized (this) {
            reading = false;
            readAt = System.currentTimeMillis();
            if (all != null && all.rules != rules) {     // the pages give the same lists until something changes
                rules = all.rules;
                facts = new LinkedHashMap<>();
                all.pages.forEach(p -> facts.put(p.nome, fact(p)));
                version++;
            }
        }
    }

    private static Fact fact(ChampionPageService.Page p) {
        Fact f = new Fact();
        f.classe = p.classe;
        f.dano = p.dano;
        f.tem = p.tem;
        f.origem = p.origem;
        f.builds = p.builds;
        if (!p.caminhos.isEmpty()) {
            ChampionPageService.Path c = p.caminhos.get(0);
            f.nome = c.nome;
            f.itens = c.itens;
            f.muda = c.muda;
        }
        return f;
    }
}
