package com.necocasino.players;

import java.time.Instant;

/** A round a player hasn't finished, without its state, which can hold what nobody may see yet. */
public record AdminOpenRound(
    int id,
    String game,
    String gameName,
    int stakedChips,
    Instant openedAt,
    Instant expiresAt
) {
}
