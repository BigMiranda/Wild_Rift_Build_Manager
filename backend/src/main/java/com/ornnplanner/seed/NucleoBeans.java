package com.ornnplanner.seed;

import com.ornnplanner.arena.fight.CombatCatalog;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

/** Rodada 36: the fight core's objects the app shares, built from the seeds (the core itself knows no Spring). */
@Configuration
public class NucleoBeans {

    @Bean
    public CombatCatalog combatCatalog(@Value("${planner.seed.combat:classpath:seed/combate_7_3h.yml}") Resource file) {
        return new CombatCatalog(SeedYaml.load(file));
    }

    @Bean
    public com.fasterxml.jackson.databind.Module nucleoJson() {
        return new NucleoJson();
    }
}
