package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.page.ChampionPageService;
import com.ornnplanner.arena.signature.RealSignatureService;
import com.ornnplanner.arena.signature.SignatureCatalog;
import com.ornnplanner.arena.style.PowerCurveCatalog;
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
        /** What its damage is made of: {fisico, magico, verdadeiro}, adding up to 1; null = not measured. */
        public Map<String, Object> tipo;
        /** How many real matches the type was counted in; null = from the simulated fights. */
        public Integer jogos;
        /** How it grows (simulated, minute 12): {fixa, vida_max, vida_atual_ou_perdida}: a flat number, or a part of the target's health. */
        public Map<String, Object> cresce;
        /** Its best moment in the simulated fights; null = the measure says nothing safe. */
        public Integer picoNivel;
        public Integer picoItens;
        /** cedo | sempre | meio | fim, and how sure: alta | media | baixa. */
        public String forma;
        public String confianca;
    }

    /** The minute the damage's signature is read at: two items or so, as the draft talks of. */
    private static final String MINUTE = "12";

    private static final Logger LOG = LoggerFactory.getLogger(DraftFacts.class);
    private static final long AGAIN = 60_000;

    private final ChampionPageService pages;
    private final SignatureCatalog signatures;
    private final RealSignatureService real;
    private final PowerCurveCatalog power;
    private Map<String, Fact> facts = Map.of();
    private List<ChampionPageService.Rule> rules = List.of();
    private int version;
    private long readAt;
    private boolean reading;

    public DraftFacts(ChampionPageService pages, SignatureCatalog signatures, RealSignatureService real, PowerCurveCatalog power) {
        this.pages = pages;
        this.signatures = signatures;
        this.real = real;
        this.power = power;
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
        Map<String, Object> types = Map.of();
        try {
            all = pages.all();
            types = real.types();
        } catch (RuntimeException e) {
            LOG.warn("As fichas do draft não foram lidas", e);
        }
        synchronized (this) {
            reading = false;
            readAt = System.currentTimeMillis();
            if (all != null && all.rules != rules) {     // the pages give the same lists until something changes
                rules = all.rules;
                facts = new LinkedHashMap<>();
                for (ChampionPageService.Page p : all.pages) {
                    facts.put(p.nome, measured(fact(p), p.nome, types));
                }
                version++;
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Fact measured(Fact f, String name, Map<String, Object> types) {
        Map<String, Object> s = signatures.of(name);
        Map<String, Object> at = s == null ? null : (Map<String, Object>) ((Map<String, Object>) s.get("minutos")).get(MINUTE);
        if (at != null) {
            f.tipo = (Map<String, Object>) at.get("tipo");
            f.cresce = (Map<String, Object>) at.get("cresce");
        }
        Map<String, Object> counted = (Map<String, Object>) types.get(name);
        if (counted != null) {      // what was counted in real matches wins over the simulated one
            f.tipo = (Map<String, Object>) counted.get("tipo");
            f.jogos = ((Number) counted.get("jogos")).intValue();
        }
        PowerCurveCatalog.Power p = power.of(name);
        if (p != null) {
            f.picoNivel = p.picoNivel;
            f.picoItens = p.picoItens;
            f.forma = p.forma;
            f.confianca = p.confianca;
        }
        return f;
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
