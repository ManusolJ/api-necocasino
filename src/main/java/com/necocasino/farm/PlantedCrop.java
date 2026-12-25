package com.necocasino.farm;

import java.time.Instant;

/** What grows in a plot, by its code. */
record PlantedCrop(
    int plot,
    String crop,
    Instant plantedAt,
    Instant readyAt
) {
}
