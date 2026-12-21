package com.ornnplanner.seed;

import com.ornnplanner.engine.ShopRuleCheck;

import java.util.Map;

/**
 * Rules of the shop that the items do not show ({@code seed/regras_loja.yml}): selling, swapping boots and when an
 * item can be bought ({@link #check}, the single check every build assembly uses). Rodada 38: in the core, built from
 * the seed's map (the app's {@code ShopRules} reads the file).
 */
public class ShopRulesBook {

    /** Share of an item's cost given back when it is sold. */
    public final double sellRate;
    /** Boot swap: share of the old boots' cost taken off the new ones. */
    public final double bootSwapCredit;
    /** Boot swap to cheaper boots gives the difference back in gold. */
    public final boolean bootSwapGivesBack;
    /** When each item can be bought (upgraded boots from a minute on). */
    public final ShopRuleCheck check;

    @SuppressWarnings("unchecked")
    public ShopRulesBook(Map<String, Object> root) {
        Map<String, Object> sell = (Map<String, Object>) root.getOrDefault("venda", Map.of());
        Map<String, Object> swap = (Map<String, Object>) root.getOrDefault("troca_de_botas", Map.of());
        sellRate = ((Number) sell.getOrDefault("reembolso", 0.7)).doubleValue();
        bootSwapCredit = ((Number) swap.getOrDefault("credito", 0.7)).doubleValue();
        bootSwapGivesBack = !Boolean.FALSE.equals(swap.get("devolve_diferenca"));
        Map<String, Object> boots = (Map<String, Object>) root.getOrDefault("botas_aprimoradas", Map.of());
        check = new ShopRuleCheck(((Number) boots.getOrDefault("a_partir_do_minuto", 0)).doubleValue());
    }
}
