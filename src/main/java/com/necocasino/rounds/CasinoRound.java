package com.necocasino.rounds;

import tools.jackson.databind.JsonNode;

import java.time.Instant;

/** A round as its player sees it; prizeChips and settledAt are null while it is open. */
public record CasinoRound(
    int id,
    String game,
    String state,
    int seq,
    int stakedChips,
    Integer prizeChips,
    JsonNode view,
    Instant openedAt,
    Instant expiresAt,
    Instant settledAt
) {

    static CasinoRound of(Round round, JsonNode view) {
        return new CasinoRound(
            round.id(),
            round.game(),
            round.isOpen() ? Round.OPEN : Round.SETTLED,
            round.seq(),
            round.stakedChips(),
            round.prizeChips(),
            view,
            round.openedAt(),
            round.expiresAt(),
            round.settledAt());
    }
}
