package com.necocasino.farm;

import java.util.List;

/** The farm after a write, the player's balance, and what the write gave: chips, items and the plots that gave two. */
public record FarmResponse(
    CasinoFarm farm,
    int chips,
    int chipsDelta,
    List<ItemAmount> gained,
    List<Integer> doubled
) {
}
