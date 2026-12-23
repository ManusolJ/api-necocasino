package com.necocasino.games;

import java.time.Instant;

/** A game as its card shows it; liked is about the player asking. */
public record CasinoGameSummary(
    String kind,
    String name,
    String shortDescription,
    String type,
    Instant addedAt,
    Players players,
    String risk,
    boolean featured,
    int likeCount,
    boolean liked
) {

    /** How many can play at once. */
    public record Players(
        int min,
        int max
    ) {
    }
}
