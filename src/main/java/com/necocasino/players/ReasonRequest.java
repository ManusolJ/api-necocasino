package com.necocasino.players;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.necocasino.text.Texts;

/** Why an admin does it. */
public record ReasonRequest(
    @NotNull @Size(max = ReasonRequest.MAX_LENGTH) @Pattern(regexp = Texts.READABLE) String reason
) {

    static final int MAX_LENGTH = 200;
}
