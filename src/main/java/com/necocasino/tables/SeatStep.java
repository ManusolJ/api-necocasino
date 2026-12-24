package com.necocasino.tables;

import com.necocasino.games.GameStep;
import com.necocasino.games.Table;

/** What happened at a table, and what it means for the round of one of its players. */
public record SeatStep(
    Table table,
    GameStep step
) {
}
