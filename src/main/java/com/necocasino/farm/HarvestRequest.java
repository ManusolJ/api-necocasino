package com.necocasino.farm;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** The plots to harvest. */
public record HarvestRequest(
    @NotEmpty @Size(max = 50) List<@NotNull Integer> plots
) {
}
