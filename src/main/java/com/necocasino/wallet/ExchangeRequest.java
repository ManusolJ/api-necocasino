package com.necocasino.wallet;

import jakarta.validation.constraints.NotNull;

/** Points to spend on chips, or points wanted back for them. */
public record ExchangeRequest(
    @NotNull Long points
) {
}
