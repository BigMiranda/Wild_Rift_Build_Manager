package com.ornnplanner.api;

import com.ornnplanner.arena.draft.AccountRankService;
import com.ornnplanner.arena.draft.AfterMatchService;
import com.ornnplanner.arena.draft.DraftCatalog;
import com.ornnplanner.arena.draft.DraftFacts;
import com.ornnplanner.arena.draft.DraftModel;
import com.ornnplanner.arena.draft.DraftService;
import com.ornnplanner.arena.draft.DraftTablesService;
import com.ornnplanner.arena.draft.FirstEncounterService;
import com.ornnplanner.arena.draft.ImportedMatchService;
import com.ornnplanner.arena.draft.LikelyService;
import com.ornnplanner.arena.draft.PhoneMirrorService;
import com.ornnplanner.arena.draft.StageReportService;
import com.ornnplanner.arena.draft.LiveReaderService;
import com.ornnplanner.arena.draft.LiveBuildsService;
import com.ornnplanner.arena.draft.LoadoutService;
import com.ornnplanner.arena.draft.MyMatchesService;
import com.ornnplanner.arena.draft.TipsService;
import com.ornnplanner.arena.draft.LiveGameModel;
import com.ornnplanner.arena.draft.LiveGameRepository;
import com.ornnplanner.arena.draft.VoiceAliases;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rodada 20: Simulações › Draft e partida (local only: the public version answers 404). */
@RestController
@RequestMapping("/api/draft")
public class DraftController {

    private final LiveGameRepository games;
    private final DraftCatalog catalog;
    private final VoiceAliases aliases;
    private final DraftService draft;
    private final DraftTablesService tables;
    private final FirstEncounterService encounter;
    private final LiveBuildsService builds;
    private final TipsService tips;
    private final LoadoutService loadout;
    private final LikelyService likely;
    private final ObsSceneStore scene;
    private final ObjectProvider<AccountRankService> ranks;   // none in the public version
    private final ObjectProvider<LiveReaderService> reader;   // neither here
    private final ObjectProvider<MyMatchesService> mine;      // nor here
    private final ObjectProvider<DraftFacts> facts;           // nor here
    private final ObjectProvider<AfterMatchService> after;    // nor here
    private final ObjectProvider<ImportedMatchService> matches;
    private final StageCast stage;
    private final ObjectProvider<PhoneMirrorService> mirror;
    private final ObjectProvider<StageReportService> report;
    private final String page = pageScript();
    private String lookedVersion;
    private Map<String, Object> looked;
    private List<Map<String, Object>> standing = List.of();
    private long standingAt;
    private String obsVersion;
    private Map<String, List<LikelyService.Card>> obsLikely;

    public DraftController(LiveGameRepository games, DraftCatalog catalog, VoiceAliases aliases, DraftService draft, DraftTablesService tables,
                           FirstEncounterService encounter, LiveBuildsService builds, TipsService tips, LoadoutService loadout,
                           LikelyService likely, ObsSceneStore scene, ObjectProvider<AccountRankService> ranks,
                           ObjectProvider<LiveReaderService> reader, ObjectProvider<MyMatchesService> mine, ObjectProvider<DraftFacts> facts,
                           ObjectProvider<AfterMatchService> after, ObjectProvider<ImportedMatchService> matches, StageCast stage,
                           ObjectProvider<PhoneMirrorService> mirror, ObjectProvider<StageReportService> report) {
        this.report = report;
        this.mirror = mirror;
        this.after = after;
        this.matches = matches;
        this.stage = stage;
        this.facts = facts;
        this.mine = mine;
        this.reader = reader;
        this.ranks = ranks;
        this.scene = scene;
        this.likely = likely;
        this.loadout = loadout;
        this.tips = tips;
        this.encounter = encounter;
        this.builds = builds;
        this.games = games;
        this.catalog = catalog;
        this.aliases = aliases;
        this.draft = draft;
        this.tables = tables;
    }

    /** Parte 3: the body of the draft's requests: the game and a branch of hypothetical picks. */
    public static class SuggestRequest {
        public LiveGameModel.Game game;
        public List<DraftModel.Pick> path = new ArrayList<>();
    }

    /** Parte 3: the enemy's 5 most likely next picks, the ally's 5 best, the 5 bans and the branch's children. */
    @PostMapping("/sugestoes")
    public com.ornnplanner.arena.draft.DraftPrep.Suggestions suggest(@RequestBody SuggestRequest q) {
        if (q.game == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta a partida.");
        }
        return draft.suggest(q.game, q.path);
    }

    /** Parte 4: the body of the per-player requests: the game and a card (side and index). */
    public static class PlayerRequest {
        public LiveGameModel.Game game;
        public String side;
        public int index;
        /** Parte 6: the enemy cards the tips are against (empty = the lane rival first, then the others). */
        public List<Integer> against = new ArrayList<>();
    }

    /**
     * Parte 4: the first encounter of a card's champion with its lane rival (levels 1-3, every start, three styles).
     * Rodada 20.b: the per-player panels read a copy of the game whose open lanes are the most likely assignment.
     */
    @PostMapping("/encontro")
    public FirstEncounterService.Result encounter(@RequestBody PlayerRequest q) {
        try {
            return encounter.run(likely.filled(q.game), q.side, q.index);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /**
     * Parte 5: a card's 10 most likely complete builds (the progression model from what it bought), by importance for the
     * near context ({@code medir=false}: only the chain, no fights).
     */
    @PostMapping("/builds")
    public LiveBuildsService.Result builds(@RequestBody PlayerRequest q, @RequestParam(defaultValue = "true") boolean medir) {
        try {
            return builds.run(likely.filled(q.game), q.side, q.index, medir);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /**
     * Rodada 20.b, Parte 4: the loading screen's spells and keystone for a card, even without its lane fixed: the best
     * per likely lane, the weighted one and the most robust.
     */
    @PostMapping("/carregamento")
    public LoadoutService.Result loadout(@RequestBody PlayerRequest q) {
        try {
            return loadout.run(q.game, q.side, q.index);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** The ten cards' likely lane, spells, runes and build, by the real matches (what the user did not tell). */
    @PostMapping("/provaveis")
    public Map<String, List<LikelyService.Card>> likely(@RequestBody LiveGameModel.Game g) {
        return likely.run(g);
    }

    /**
     * What the OBS pages draw ({@code #/obs} and {@code #/obs/cena}), asked every second: the last saved match, its ten
     * likely cards and what each champion's page says of it, the scene, the accounts' ranks, the user's own real matches and the phone's reader. {@code desde} = the version the page already
     * has: the answer is then only the version, with no work done. {@code app} = the script of the app's page now: OBS
     * keeps a page open for days, and one of an older app loads itself again.
     */
    @GetMapping("/obs")
    public synchronized Map<String, Object> obs(@RequestParam(required = false) String desde) {
        Map<String, Object> out = new LinkedHashMap<>();
        LiveGameModel.Game g = games.latest().orElse(null);
        String version = g == null ? "-" : g.id + "@" + g.updatedAt;
        LiveReaderService.State reading = reading();
        MyMatchesService own = mine.getIfAvailable();
        DraftFacts known = facts.getIfAvailable();
        String whole = version + "|" + scene.version() + "|" + Integer.toHexString(ranks().hashCode()) + "|" + reading.versao
                + "|" + (own == null ? "-" : own.version()) + "|" + (known == null ? "-" : known.version());
        StageReportService all = report.getIfAvailable();
        whole += "|" + (all == null ? "-" : all.version());
        LiveGameModel.Game back = lookedBack(g, reading);
        String end = back == null ? "-" : back.id + "@" + back.updatedAt + "@" + ended(back.id);
        whole += "|" + end;
        out.put("versao", whole);
        out.put("app", page);
        if (whole.equals(desde)) {
            return out;
        }
        out.put("cena", scene.read());
        out.put("elos", ranks());
        out.put("leitor", reading);
        out.put("minhas", own == null ? List.of() : own.rows());
        out.put("relatorio", all == null ? Map.of() : all.report());
        if (g == null) {
            return out;
        }
        if (!version.equals(obsVersion)) {
            catalog.upgrade(g);
            obsLikely = likely.run(g);
            obsVersion = version;
        }
        if (back != null) {
            if (!end.equals(lookedVersion)) {
                looked = analysis(back);
                lookedVersion = end;
            }
            out.put("analise", looked);
        }
        out.put("jogo", g);
        out.put("provaveis", obsLikely);
        if (known != null) {
            List<String> ten = new ArrayList<>(g.blue.champions());
            ten.addAll(g.red.champions());
            out.put("fichas", known.of(ten));
        }
        return out;
    }

    /** The match the analysis is of: the one that ended (or the user opened), else the last one while the analysis is on air by hand. */
    private LiveGameModel.Game lookedBack(LiveGameModel.Game last, LiveReaderService.State reading) {
        Object air = scene.read().get("ar");
        if (reading.analise != null) {
            return last != null && reading.analise.equals(last.id) ? last : games.find(reading.analise).orElse(null);
        }
        return air instanceof Map && "analise".equals(((Map<?, ?>) air).get("tela")) ? last : null;
    }

    private String ended(long game) {
        AfterMatchService a = after.getIfAvailable();
        return a == null ? "-" : a.version(game);
    }

    /** {jogo, provaveis, real}: a followed match, and what was collected of it (null = not yet). */
    private Map<String, Object> analysis(LiveGameModel.Game g) {
        catalog.upgrade(g);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jogo", g);
        out.put("provaveis", likely.run(g));
        AfterMatchService a = after.getIfAvailable();
        out.put("real", a == null ? null : a.of(g.id));
        return out;
    }

    /** The analysis of a match on the screens; no {@code jogo} = leave it. */
    @PostMapping("/analise")
    public LiveReaderService.State look(@RequestParam(required = false) Long jogo) {
        return withReader(r -> r.look(jogo));
    }

    /**
     * The match that ended, collected while the analysis covers the screen: by the user's click only, after the risk warning.
     * The reader lets go of the phone and comes back by itself.
     */
    @PostMapping("/analise/coletar")
    public ImportedMatchService.Job collectMatch(@RequestBody Map<String, Object> body) {
        if (!Boolean.TRUE.equals(body.get("entendoOsRiscos"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Marque que entende os riscos antes de coletar.");
        }
        ImportedMatchService.Collect c = new ImportedMatchService.Collect();
        c.limit = 1;
        c.tips = "essenciais";
        c.noRank = true;   // people are waiting for the analysis; the account's elo comes with the next collection
        if (body.get("conta") != null) {
            c.accounts.add(String.valueOf(body.get("conta")));
        }
        withReader(r -> r.collecting(true));
        try {
            return matches.getObject().collect(c, () -> withReader(r -> r.collecting(false)));
        } catch (RuntimeException e) {
            withReader(r -> r.collecting(false));
            throw e;
        }
    }

    private interface OnReader {
        LiveReaderService.State run(LiveReaderService r) throws java.io.IOException;
    }

    private LiveReaderService.State withReader(OnReader what) {
        LiveReaderService r = reader.getIfAvailable();
        if (r == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            return what.run(r);
        } catch (java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "O leitor não abriu: " + e.getMessage());
        }
    }

    /** scrcpy kept open by the app: opened again when the cable slips. */
    @GetMapping("/espelho")
    public PhoneMirrorService.State mirror() {
        return mirror.getObject().state();
    }

    @PostMapping("/espelho")
    public PhoneMirrorService.State mirror(@RequestParam boolean ligado) {
        return ligado ? mirror.getObject().start() : mirror.getObject().stop();
    }

    /** What the user points at in the analysis, for the OBS page to follow. */
    @GetMapping("/palco")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter follow() {
        return stage.follow();
    }

    @PostMapping("/palco")
    public void point(@RequestBody Map<String, Object> move) {
        stage.tell(move);
    }

    /** The main script the built page asks for (its name changes with every build); null = no built page (development). */
    private static String pageScript() {
        try (java.io.InputStream in = DraftController.class.getResourceAsStream("/static/index.html")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("src=\"([^\"]+\\.js)\"")
                    .matcher(in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            return m.find() ? m.group(1) : null;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private LiveReaderService.State reading() {
        LiveReaderService r = reader.getIfAvailable();
        return r == null ? new LiveReaderService.State() : r.state();
    }

    /** The phone's reader (docs/ao-vivo-celular.md): on or off by the user's click only. */
    @PostMapping("/leitor")
    public LiveReaderService.State reader(@RequestParam boolean ligado) {
        LiveReaderService r = reader.getIfAvailable();
        if (r == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            return ligado ? r.start() : r.stop();
        } catch (java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Não consegui abrir o leitor (Python): " + e.getMessage());
        }
    }

    /** The user's accounts' ranks at the last collection, the newest first (what the scene shows out of a match). */
    @GetMapping("/elos")
    public synchronized List<Map<String, Object>> ranks() {
        AccountRankService s = ranks.getIfAvailable();
        if (s != null && System.currentTimeMillis() - standingAt > 10_000) {   // the pages ask every second
            standing = s.standing();
            standingAt = System.currentTimeMillis();
        }
        return standing;
    }

    /** The user's own real matches in short lines: the favorite items and the ticker's sentences (frontend myMatches.js). */
    @GetMapping("/minhas")
    public List<MyMatchesService.Row> mine() {
        MyMatchesService own = mine.getIfAvailable();
        return own == null ? List.of() : own.rows();
    }

    /** The scene of the one OBS page: which pieces show, where the see-through areas are, the ticker (frontend obsScene.js). */
    @GetMapping("/cena")
    public Map<String, Object> scene() {
        return scene.read();
    }

    @PutMapping("/cena")
    public Map<String, Object> scene(@RequestBody Map<String, Object> next) {
        return scene.write(next);
    }

    /** Parte 6: tips against each chosen enemy (templates with measured numbers, each with its source). */
    @PostMapping("/dicas")
    public TipsService.Result tips(@RequestBody PlayerRequest q) {
        try {
            return tips.run(likely.filled(q.game), q.side, q.index, q.against);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** Rodada 20.b, Parte 3: the mechanics that punish (the seed's table and each champion's vulnerabilities and punishments). */
    @GetMapping("/mecanicas")
    public Map<String, Object> mechanics() {
        return draft.mechanicsInfo();
    }

    /** Parte 3: the precomputed tables (Admin): the job's state. */
    @GetMapping("/tabelas")
    public DraftTablesService.Status tablesStatus() {
        return tables.status();
    }

    /** Starts the tables in the background ({@code calibrar}: also the 5x5 calibration; {@code rotas}: only these lanes). */
    @PostMapping("/tabelas")
    public DraftTablesService.Status startTables(@RequestParam(defaultValue = "true") boolean calibrar,
                                                 @RequestParam(required = false) List<String> rotas) {
        try {
            return tables.start(calibrar, rotas);
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
    }

    /** Rodada 20.b, Parte 5: the composition calibration on the whole match, in the background. */
    @PostMapping("/calibracao-partida")
    public DraftTablesService.Status startMatchCalibration() {
        try {
            return tables.startMatchCalibration();
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
    }

    @PostMapping("/tabelas/cancelar")
    public DraftTablesService.Status cancelTables() {
        tables.cancel();
        return tables.status();
    }

    /** Parte 2: the voice reader's nicknames in force (seed + the user's edits). */
    @GetMapping("/apelidos")
    public List<VoiceAliases.Alias> aliases() {
        return aliases.all();
    }

    @PutMapping("/apelidos")
    public List<VoiceAliases.Alias> putAlias(@RequestBody VoiceAliases.Alias a) {
        try {
            aliases.put(a);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        return aliases.all();
    }

    @DeleteMapping("/apelidos")
    public List<VoiceAliases.Alias> deleteAlias(@RequestParam String tipo, @RequestParam String apelido) {
        aliases.remove(tipo, apelido);
        return aliases.all();
    }

    /** Back to the seed's nicknames. */
    @PostMapping("/apelidos/restaurar")
    public List<VoiceAliases.Alias> resetAliases() {
        aliases.reset();
        return aliases.all();
    }

    /** The formats (each turn in order), the Fearless default and the lanes. */
    @GetMapping("/formatos")
    public Map<String, Object> formats() {
        Map<String, Object> out = new LinkedHashMap<>();
        List<DraftCatalog.Format> fs = new ArrayList<>(catalog.formats().values());
        out.put("formats", fs);
        out.put("lanes", catalog.lanes());
        out.put("dragons", catalog.seed().getOrDefault("dragoes", List.of()));
        out.put("weights", catalog.section("nota"));
        // Rodada 20.b: each champion's possible lanes (the seed's and the meta's), to prefill a pick
        out.put("possibleLanes", draft.possibleLanes(null));
        out.put("unsureBelow", draft.unsureBelow());
        return out;
    }

    @GetMapping("/jogos")
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> out = games.list();
        // Rodada 20.b: an old game is listed by the format it will open as
        for (Map<String, Object> m : out) {
            LiveGameModel.Game g = new LiveGameModel.Game();
            g.mode = String.valueOf(m.get("mode"));
            g.fearless = Boolean.TRUE.equals(m.get("fearless"));
            g.version = (Integer) m.get("version");
            catalog.upgrade(g);
            m.put("mode", g.mode);
            m.put("fearless", g.fearless);
        }
        return out;
    }

    /** A game; one saved before Rodada 20.b comes upgraded, with {@code notices} saying what changed. */
    @GetMapping("/jogos/{id}")
    public LiveGameModel.Game get(@PathVariable long id) {
        LiveGameModel.Game g = games.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        catalog.upgrade(g);
        return g;
    }

    @PostMapping("/jogos")
    public LiveGameModel.Game create(@RequestBody LiveGameModel.Game g) {
        g.id = null;
        if (g.version == null) {
            g.version = LiveGameModel.VERSION;
        }
        catalog.upgrade(g);
        return games.save(g);
    }

    /**
     * Rodada 20.b: the next game of a Fearless series: a new game with the earlier games' bans plus this one's ten
     * champions.
     */
    @PostMapping("/jogos/{id}/proximo")
    public LiveGameModel.Game nextInSeries(@PathVariable long id) {
        LiveGameModel.Game g = games.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return games.save(catalog.nextInSeries(g));
    }

    @PutMapping("/jogos/{id}")
    public LiveGameModel.Game update(@PathVariable long id, @RequestBody LiveGameModel.Game g) {
        g.id = id;
        catalog.upgrade(g);
        reader.ifAvailable(r -> r.rebase(g));
        try {
            return games.save(g);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    @DeleteMapping("/jogos/{id}")
    public void delete(@PathVariable long id) {
        games.delete(id);
    }

    /** The next turn of the draft and what each side cannot pick (bans, picks, Fearless). */
    @PostMapping("/estado")
    public Map<String, Object> state(@RequestBody LiveGameModel.Game g) {
        Map<String, Object> out = new LinkedHashMap<>();
        catalog.upgrade(g);
        out.put("next", catalog.next(g));
        out.put("unavailableBlue", catalog.unavailable(g, LiveGameModel.BLUE));
        out.put("unavailableRed", catalog.unavailable(g, LiveGameModel.RED));
        out.put("fearlessBlue", catalog.fearlessUsed(g, LiveGameModel.BLUE));
        out.put("fearlessRed", catalog.fearlessUsed(g, LiveGameModel.RED));
        return out;
    }
}
