package com.necocasino.farm;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** A crop, and the plots to plant it in. */
public record PlantRequest(
    @NotNull String crop,
    @NotEmpty @Size(max = 50) List<@NotNull Integer> plots
) {
}
