package com.necocasino.farm;

import java.time.Instant;
import java.util.List;

/**
 * The farm as the site draws it. Now is the server's clock, which decides when a crop is ready; expansion is the next
 * plot, or the one being built, and null when there is no more land.
 */
public record CasinoFarm(
    Instant now,
    boolean friday,
    List<Plot> plots,
    List<CropTerms> crops,
    List<ItemTerms> items,
    List<RecipeTerms> recipes,
    Expansion expansion,
    Instant buildingEndsAt,
    Visit visit,
    Market market
) {

    /** A plot; the crop and its times are null when it is empty. */
    public record Plot(
        int plot,
        String crop,
        Instant plantedAt,
        Instant readyAt
    ) {
    }

    public record CropTerms(
        FarmItem item,
        long minutes,
        int minPlots
    ) {
    }

    /** How many the player has, and what one pays today. */
    public record ItemTerms(
        FarmItem item,
        int amount,
        int chips
    ) {
    }

    public record RecipeTerms(
        FarmItem item,
        List<FarmItem> ingredients
    ) {
    }

    /** Clocking in: the streak and its pay are today's when it is done, and what it would leave when it isn't. */
    public record Visit(
        boolean available,
        int streak,
        int bricks,
        List<Integer> chips
    ) {
    }

    /** What the farm can still sell today. */
    public record Market(
        int limitChips,
        int remainingChips,
        Instant resetsAt
    ) {
    }
}
