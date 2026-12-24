package com.necocasino.players;

import java.util.List;

/** The first players that match, and how many there are in all. */
public record AdminPlayerList(
    List<AdminPlayerSummary> players,
    int total
) {
}
