package com.ornnplanner.seed;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** The shop's rules ({@code seed/regras_loja.yml}): the core's {@link ShopRulesBook} read from the app's seed file. */
@Component
public class ShopRules extends ShopRulesBook {

    public ShopRules(@Value("${planner.seed.shopRules:classpath:seed/regras_loja.yml}") Resource file) {
        super(SeedYaml.load(file));
    }
}
