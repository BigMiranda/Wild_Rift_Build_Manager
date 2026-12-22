package com.ornnplanner.arena.fight;

import com.ornnplanner.engine.BuildData.Build;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.service.PlannerService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * The arena's champions from saved builds (the core's {@link FighterForge}, Rodada 38), with the database's builds and
 * the app's catalogs.
 */
@Service
public class FighterBuilder extends FighterForge {

    private final BuildRepository builds;
    private final ChampionCatalog champions;

    public FighterBuilder(BuildRepository builds, PlannerService planner, ChampionCatalog champions, CombatCatalog catalog,
                          com.ornnplanner.seed.ItemEffectCatalog itemEffects, com.ornnplanner.seed.RuneCatalog runes) {
        super(planner, champions, catalog, itemEffects, runes);
        this.builds = builds;
        this.champions = champions;
    }

    /** The champions' seed entries (the kits' proof of life reads their ability texts). */
    public ChampionCatalog champions() {
        return champions;
    }

    @Override
    protected Build find(Long id) {
        return builds.findBuild(id).orElseThrow(() -> fail("Build " + id + " não existe."));
    }

    @Override
    protected RuntimeException fail(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
