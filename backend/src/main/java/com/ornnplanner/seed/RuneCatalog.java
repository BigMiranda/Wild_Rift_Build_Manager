package com.ornnplanner.seed;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Runes and summoner spells transcribed from the game ({@code seed/runas_<patch>.yml}, {@code seed/feiticos_<patch>.yml}):
 * the core's {@link RuneBook} read from the app's seed files (Rodada 38: the rules live in the core, so the browser
 * assembles a build's timeline with the same code).
 */
@Component
public class RuneCatalog extends RuneBook {

    public RuneCatalog(@Value("${planner.seed.runes:classpath:seed/runas_7_3h.yml}") Resource runesFile,
                       @Value("${planner.seed.spells:classpath:seed/feiticos_7_3h.yml}") Resource spellsFile,
                       @Value("${planner.seed.prices}") Resource pricesFile) {
        super(SeedYaml.load(runesFile), SeedYaml.load(spellsFile), SeedYaml.load(pricesFile));
    }
}
