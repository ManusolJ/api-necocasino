package com.necocasino.farm;

import java.time.Duration;
import java.util.List;

/** What the next plot costs, and how long Neco-Arc takes to feel like building it. */
record Expansion(
    int chips,
    int bricks,
    int hours
) {

    static final int STARTING_PLOTS = 4;

    private static final List<Expansion> ALL = List
        .of(
            new Expansion(500, 2, 1),
            new Expansion(1_000, 3, 2),
            new Expansion(1_500, 4, 3),
            new Expansion(2_500, 5, 4),
            new Expansion(3_500, 6, 6),
            new Expansion(5_000, 8, 8),
            new Expansion(7_000, 10, 10),
            new Expansion(10_000, 12, 12));

    /** The one that follows a farm with that many plots, or null when there is no more land. */
    static Expansion after(int plots) {
        int index = plots - STARTING_PLOTS;

        return index < ALL.size() ? ALL.get(index) : null;
    }

    Duration duration() {
        return Duration.ofHours(hours);
    }
}
