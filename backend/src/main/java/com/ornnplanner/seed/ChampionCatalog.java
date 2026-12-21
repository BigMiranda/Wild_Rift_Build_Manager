package com.ornnplanner.seed;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Champions transcribed from the game ({@code seed/campeoes_<patch>.yml}):
 * the core's {@link ChampionBook} read from the app's seed files (Rodada 38: the rules live in the core, so the
 * browser assembles a build's timeline with the same code).
 */
@Component
public class ChampionCatalog extends ChampionBook {

    public ChampionCatalog(@Value("${planner.seed.champions:classpath:seed/campeoes_7_3h.yml}") Resource file,
                           @Value("${planner.seed.prices}") Resource pricesFile) {
        super(SeedYaml.load(file), SeedYaml.load(pricesFile), icons());
    }

    /**
     * The champions' portraits (the LoL PC square icons, bundled in {@code seed/campeoes} by
     * {@code tools/campeoes_retratos.py}): champion name -> file; empty when the folder is missing.
     */
    public static Map<String, String> icons() {
        org.springframework.core.io.ClassPathResource res = new org.springframework.core.io.ClassPathResource("seed/campeoes/manifest.json");
        if (!res.exists()) {
            return Map.of();
        }
        try (java.io.InputStream in = res.getInputStream()) {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(in,
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() { });
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
