package com.ornnplanner.seed;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.TreeSet;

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

    /**
     * The items that are worth more the longer they are held: stacks by time or by minute, and the forms reached with
     * time. The track buys them early.
     */
    public Set<String> stacking() {
        Set<String> out = new TreeSet<>();
        holds().keySet().forEach(k -> out.add(k.substring(0, k.indexOf('|'))));
        all().forEach((item, effects) -> {
            if (effects.stream().anyMatch(f -> f.rate != null || f.lines.stream().anyMatch(l -> l.get("acumulo_por_posse") != null))) {
                out.add(item);
            }
        });
        out.addAll(evolutions().keySet());
        return out;
    }
}
