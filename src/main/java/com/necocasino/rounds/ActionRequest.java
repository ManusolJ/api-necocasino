package com.necocasino.rounds;

import tools.jackson.databind.node.ObjectNode;

import jakarta.validation.constraints.NotNull;

/** A move, and the seq of the round it was based on. */
public record ActionRequest(
    @NotNull Integer seq,
    @NotNull String action,
    @NotNull ObjectNode input
) {
}
