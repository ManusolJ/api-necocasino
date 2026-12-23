package com.necocasino.rounds;

/** The round the player left open in a game; null when there is none. */
public record OpenRound(
    CasinoRound round
) {
}
