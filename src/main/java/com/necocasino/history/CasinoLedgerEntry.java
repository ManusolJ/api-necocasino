package com.necocasino.history;

import java.time.Instant;

/** One movement of a player's chips; roundId, game and gameName are null when it wasn't a round. */
public record CasinoLedgerEntry(
    int id,
    String kind,
    int chipsDelta,
    int pointsDelta,
    Integer roundId,
    String game,
    String gameName,
    Instant createdAt
) {
}
