package com.necocasino.rounds;

import tools.jackson.databind.JsonNode;

import com.necocasino.games.GameStep;

import java.time.Duration;
import java.time.Instant;

/** A row of `casino_rounds`. Its data holds what the player may not see, so it never leaves the server as it is. */
record Round(
    int id,
    String userId,
    String game,
    int seq,
    JsonNode data,
    int stakedChips,
    Integer prizeChips,
    Instant openedAt,
    Instant expiresAt,
    Instant settledAt
) {

    static final String OPEN = "open";
    static final String SETTLED = "settled";

    boolean isOpen() {
        return settledAt == null;
    }

    boolean isExpired(Instant now) {
        return isOpen() && !expiresAt.isAfter(now);
    }

    String state() {
        return isOpen() ? OPEN : SETTLED;
    }

    /** The round once the player's move is applied, which also gives them more time for the next one. */
    Round afterAction(GameStep step, Instant now, Duration timeout) {
        return after(step, seq + 1, now, now.plus(timeout));
    }

    Round afterExpiring(GameStep step, Instant now) {
        return after(step, seq, now, expiresAt);
    }

    private Round after(GameStep step, int newSeq, Instant now, Instant newExpiresAt) {
        return new Round(
            id,
            userId,
            game,
            newSeq,
            step.data(),
            Math.addExact(stakedChips, step.chargeChips()),
            step.prizeChips(),
            openedAt,
            newExpiresAt,
            step.prizeChips() == null ? null : now);
    }
}
