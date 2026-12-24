package com.necocasino.games;

import java.time.Instant;

/** A game as the admin panel edits it. */
public record AdminGame(
    String kind,
    String name,
    String shortDescription,
    String description,
    String type,
    String risk,
    CasinoGameSummary.Players players,
    int minEntryChips,
    int maxEntryChips,
    boolean featured,
    boolean hidden,
    Instant addedAt
) {

    static AdminGame of(Game game) {
        CasinoGameSummary summary = game.summary();

        return new AdminGame(
            summary.kind(),
            summary.name(),
            summary.shortDescription(),
            game.description(),
            summary.type(),
            summary.risk(),
            summary.players(),
            game.minEntryChips(),
            game.maxEntryChips(),
            summary.featured(),
            game.hidden(),
            summary.addedAt());
    }
}
