package com.ornnplanner.seed;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Item passives / actives modeled as stats ({@code seed/efeitos_itens_<patch>.yml}):
 * the core's {@link ItemEffectBook} read from the app's seed files (Rodada 38: the rules live in the core, so the
 * browser assembles a build's timeline with the same code).
 */
@Component
public class ItemEffectCatalog extends ItemEffectBook {

    public ItemEffectCatalog(@Value("${planner.seed.itemEffects:classpath:seed/efeitos_itens_7_3h.yml}") Resource file,
                             @Value("${planner.seed.prices}") Resource pricesFile) {
        super(SeedYaml.load(file), SeedYaml.load(pricesFile));
    }
}
