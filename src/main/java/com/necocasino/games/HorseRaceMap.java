package com.necocasino.games;

import java.util.List;

/**
 * A track, as the games repo exports it to `horse-race/`, in map units. A wall is a line through its points with round
 * ends, and there is a horse on every start.
 */
record HorseRaceMap(
    int horseRadius,
    Goal goal,
    List<Point> starts,
    List<Wall> walls,
    HorseRacePace pace
) {

    record Goal(
        int x,
        int y,
        int radius
    ) {
    }

    record Point(
        int x,
        int y
    ) {
    }

    record Wall(
        int thickness,
        List<Point> points
    ) {
    }
}
