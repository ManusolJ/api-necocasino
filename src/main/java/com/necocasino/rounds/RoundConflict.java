package com.necocasino.rounds;

import com.necocasino.error.ErrorDto;

/** The error body of the refusals that show the round as it is now. */
public record RoundConflict(
    ErrorDto.Detail error,
    CasinoRound round
) {
}
