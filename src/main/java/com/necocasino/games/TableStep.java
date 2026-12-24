package com.necocasino.games;

/** The table after a player's move, and the chips the move costs them. */
public record TableStep(
    Table table,
    int chargeChips
) {
}
