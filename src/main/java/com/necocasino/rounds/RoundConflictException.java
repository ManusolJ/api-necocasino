package com.necocasino.rounds;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

/** A move on a round that isn't as the browser thinks; it carries the round so the game can catch up. */
class RoundConflictException extends ApiException {

    private final transient CasinoRound round;

    RoundConflictException(ErrorCode errorCode, CasinoRound round) {
        super(errorCode);
        this.round = round;
    }

    CasinoRound round() {
        return round;
    }
}
