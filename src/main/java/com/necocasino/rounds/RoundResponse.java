package com.necocasino.rounds;

/** The round after a move, and the player's balance. */
public record RoundResponse(
    CasinoRound round,
    int chips
) {
}
