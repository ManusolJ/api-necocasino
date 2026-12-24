package com.necocasino.stats;

/**
 * How a player's rounds of one game ended, in chips: a win gave back more than was staked, a push gave back exactly
 * that, and anything less is a loss.
 */
public record GameStats(
    String kind,
    String name,
    int wins,
    int losses,
    int pushes
) {
}
