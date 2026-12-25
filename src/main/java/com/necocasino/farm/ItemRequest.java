package com.necocasino.farm;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** How many of an item to mix or to sell. */
public record ItemRequest(
    @NotNull String item,
    @NotNull @Positive @Max(1_000) Integer amount
) {
}
