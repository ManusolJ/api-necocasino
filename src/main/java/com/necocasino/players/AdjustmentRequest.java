package com.necocasino.players;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.necocasino.text.Texts;

/** The chips and points to give, or to take when negative, and why. */
public record AdjustmentRequest(
    @NotNull Long chipsDelta,
    @NotNull Long pointsDelta,
    @NotNull @Size(max = ReasonRequest.MAX_LENGTH) @Pattern(regexp = Texts.READABLE) String reason
) {
}
