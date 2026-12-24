package com.necocasino.stats;

import java.util.List;

/** The player's results in every game they have played. */
public record PlayerStats(
    List<GameStats> games
) {
}
