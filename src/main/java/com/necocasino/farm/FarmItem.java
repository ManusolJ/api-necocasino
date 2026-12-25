package com.necocasino.farm;

import com.fasterxml.jackson.annotation.JsonValue;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.Arrays;

/** Everything the fridge can hold, and what Neco-Arc pays for it. The site owns the names and the jokes. */
enum FarmItem {

    MILK("milk", 20),
    PEPSI("pepsi", 30),
    BRICK("brick", 5),
    CHEESE("cheese", 45),
    MONSTER("monster", 80),
    PILK("pilk", 75),
    NACHOS("nachos", 115),
    SHAKE("shake", 150),
    LOBOTOMY("lobotomy", 260);

    /** The sacred pact of the bot's /monster-time: a Monster is worth more on Fridays. */
    private static final int FRIDAY_MONSTER_MULTIPLIER = 2;

    private final String code;
    private final int chips;

    FarmItem(String code, int chips) {
        this.code = code;
        this.chips = chips;
    }

    static FarmItem of(String code) {
        return Arrays
            .stream(values())
            .filter(item -> item.code.equals(code))
            .findFirst()
            .orElseThrow(() -> new ApiException(ErrorCode.INVALID_INPUT));
    }

    @JsonValue
    String code() {
        return code;
    }

    int chips(boolean friday) {
        return this == MONSTER && friday ? chips * FRIDAY_MONSTER_MULTIPLIER : chips;
    }
}
