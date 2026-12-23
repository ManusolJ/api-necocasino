package com.necocasino.games;

import java.util.List;

/** The games a query found, in its order. */
public record GameList(
    List<CasinoGameSummary> games
) {
}
