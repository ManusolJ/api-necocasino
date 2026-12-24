package com.necocasino.games;

/** A row of the catalogue; players don't see a hidden one. */
public record Game(
    CasinoGameSummary summary,
    String description,
    int minEntryChips,
    int maxEntryChips,
    boolean hidden
) {

    public boolean allowsEntry(long chips) {
        return chips >= minEntryChips && chips <= maxEntryChips;
    }
}
