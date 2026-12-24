package com.necocasino.games;

import java.util.List;

/** Every game, newest first, and the kinds whose rules are deployed but still aren't in the catalogue. */
public record AdminGameList(
    List<AdminGame> games,
    List<String> missing
) {
}
