package com.necocasino.games;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.HashMap;
import java.util.Map;

/** Everything the game screen needs; only the game itself reads `rules`. */
public record CasinoGameDetail(
    @JsonUnwrapped CasinoGameSummary summary,
    String description,
    int minEntryChips,
    int maxEntryChips,
    Map<String, Object> rules
) {

    static CasinoGameDetail of(Game game, GameRules rules) {
        return new CasinoGameDetail(
            game.summary(),
            game.description(),
            game.minEntryChips(),
            game.maxEntryChips(),
            describe(game, rules));
    }

    /** A game with entries of its own shows the ones an admin allows, so nobody picks one that would be refused. */
    private static Map<String, Object> describe(Game game, GameRules rules) {
        if (rules.entries() == null) {
            return rules.describe();
        }

        Map<String, Object> described = new HashMap<>(rules.describe());
        described.put("entries", rules.entries().stream().filter(game::allowsEntry).toList());

        return described;
    }
}
