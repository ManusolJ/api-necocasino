package com.necocasino.games;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** What an admin decides about a game. The rest, its odds and how it plays, is in its rules. */
public record SaveGameRequest(
    @NotNull @Size(max = 40) @Pattern(regexp = SaveGameRequest.TEXT) String name,
    @NotNull @Size(max = 120) @Pattern(regexp = SaveGameRequest.TEXT) String shortDescription,
    @NotNull @Size(max = 1000) @Pattern(regexp = SaveGameRequest.TEXT) String description,
    @NotNull @Pattern(regexp = "chance|skill") String type,
    @NotNull @Pattern(regexp = "low|medium|high|variable") String risk,
    @NotNull @Valid Players players,
    @NotNull @Min(1) Integer minEntryChips,
    @NotNull @Max(1_000_000) Integer maxEntryChips,
    @NotNull Boolean featured,
    @NotNull Boolean hidden
) {

    /** Something to read, by Unicode's idea of a blank, and no NUL, which Postgres can't store. */
    private static final String TEXT = "(?U)[^\\x00]*[^\\x00\\s][^\\x00]*";

    @AssertTrue
    boolean isEntryRangeInOrder() {
        return minEntryChips == null || maxEntryChips == null || minEntryChips <= maxEntryChips;
    }

    /** How many can play at once. */
    public record Players(
        @NotNull @Min(1) Integer min,
        @NotNull @Max(100) Integer max
    ) {

        @AssertTrue
        boolean isInOrder() {
            return min == null || max == null || min <= max;
        }
    }
}
