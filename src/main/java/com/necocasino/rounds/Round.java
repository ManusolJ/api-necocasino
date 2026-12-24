package com.necocasino.rounds;

import tools.jackson.databind.JsonNode;

import com.necocasino.games.GameStep;

import java.time.Duration;
import java.time.Instant;

/**
 * A row of `casino_rounds`. Its data holds what the player may not see, so it never leaves the server as it is. While a
 * round at a table is open, everything is in the table. A voided one was never played: its chips went back.
 */
record Round(
    int id,
    String userId,
    String game,
    Integer tableId,
    int seq,
    JsonNode data,
    int stakedChips,
    Integer prizeChips,
    boolean voided,
    Instant openedAt,
    Instant expiresAt,
    Instant settledAt
) {

    static final String OPEN = "open";
    static final String SETTLED = "settled";
    static final String VOIDED = "voided";

    boolean isOpen() {
        return settledAt == null;
    }

    boolean isAtTable() {
        return tableId != null;
    }

    boolean isExpired(Instant now) {
        return isOpen() && !expiresAt.isAfter(now);
    }

    String state() {
        if (isOpen()) {
            return OPEN;
        }

        return voided ? VOIDED : SETTLED;
    }

    /** The round once the player's move is applied, which also gives them more time for the next one. */
    Round afterAction(GameStep step, Instant now, Duration timeout) {
        return after(step, seq + 1, now, now.plus(timeout));
    }

    Round afterExpiring(GameStep step, Instant now) {
        return after(step, seq, now, expiresAt);
    }

    /** The round once it has moved on without a move of the player. If it is still open, the player has more time. */
    Round afterCatchingUp(GameStep step, Instant now, Duration timeout) {
        return after(step, seq, now, now.plus(timeout));
    }

    private Round after(GameStep step, int newSeq, Instant now, Instant newExpiresAt) {
        return new Round(
            id,
            userId,
            game,
            tableId,
            newSeq,
            step.data(),
            Math.addExact(stakedChips, step.chargeChips()),
            step.prizeChips(),
            step.refund(),
            openedAt,
            newExpiresAt,
            step.prizeChips() == null ? null : now);
    }
}
