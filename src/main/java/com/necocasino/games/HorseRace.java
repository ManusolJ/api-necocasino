package com.necocasino.games;

import java.util.List;

/**
 * A race that has been run: the starting place of the winner, how far they all went, and where each horse turned. She
 * goes straight from one turn to the next, and the first and the last are the start and the end. The end comes before
 * the others' for a horse who got to the goal and couldn't win.
 */
record HorseRace(
    int winner,
    int distance,
    List<List<Turn>> paths
) {

    /** Where a horse is when the race has gone that far. */
    record Turn(
        int distance,
        int x,
        int y
    ) {
    }
}
