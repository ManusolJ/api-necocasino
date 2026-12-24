package com.necocasino.games;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.necocasino.text.Texts;

/** What an admin decides about a game. The rest, its odds and how it plays, is in its rules. */
public record SaveGameRequest(
    @NotNull @Size(max = 40) @Pattern(regexp = Texts.READABLE) String name,
    @NotNull @Size(max = 120) @Pattern(regexp = Texts.READABLE) String shortDescription,
    @NotNull @Size(max = 1000) @Pattern(regexp = Texts.READABLE) String description,
    @NotNull @Pattern(regexp = "chance|skill") String type,
    @NotNull @Pattern(regexp = "low|medium|high|variable") String risk,
    @NotNull @Valid Players players,
    @NotNull @Min(1) Integer minEntryChips,
    @NotNull @Max(1_000_000) Integer maxEntryChips,
    @NotNull Boolean featured,
    @NotNull Boolean hidden
) {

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
