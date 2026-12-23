package com.necocasino.rounds;

import tools.jackson.databind.node.ObjectNode;

import jakarta.validation.constraints.NotNull;

/** The entry to pay, and the game's opening choice. */
public record OpenRequest(
    @NotNull Long entryChips,
    @NotNull ObjectNode input
) {
}
