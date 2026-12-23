package com.necocasino.games;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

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
            rules.describe());
    }
}
