package com.necocasino.games;

/** A row of the catalogue. */
public record Game(
    CasinoGameSummary summary,
    String description,
    int minEntryChips,
    int maxEntryChips
) {

    public boolean allowsEntry(long chips) {
        return chips >= minEntryChips && chips <= maxEntryChips;
    }
}
