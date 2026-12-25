package com.necocasino.farm;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Duration;
import java.util.Arrays;

/** What can be planted, how long it takes, and how many plots a farm needs before it can grow it. */
enum Crop {

    MILK(FarmItem.MILK, Duration.ofHours(1), 4),
    PEPSI(FarmItem.PEPSI, Duration.ofHours(2), 4),
    BRICK(FarmItem.BRICK, Duration.ofHours(3), 4),
    CHEESE(FarmItem.CHEESE, Duration.ofHours(4), 6),
    MONSTER(FarmItem.MONSTER, Duration.ofHours(8), 8);

    private final FarmItem item;
    private final Duration growth;
    private final int minPlots;

    Crop(FarmItem item, Duration growth, int minPlots) {
        this.item = item;
        this.growth = growth;
        this.minPlots = minPlots;
    }

    static Crop of(String code) {
        return Arrays
            .stream(values())
            .filter(crop -> crop.item.code().equals(code))
            .findFirst()
            .orElseThrow(() -> new ApiException(ErrorCode.INVALID_INPUT));
    }

    FarmItem item() {
        return item;
    }

    Duration growth() {
        return growth;
    }

    int minPlots() {
        return minPlots;
    }
}
