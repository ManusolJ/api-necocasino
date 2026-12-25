package com.necocasino.farm;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.Arrays;
import java.util.List;

/** What can be mixed, always out of one of each ingredient. It has to sell for more than they do. */
enum Recipe {

    PILK(FarmItem.PILK, List.of(FarmItem.PEPSI, FarmItem.MILK)),
    NACHOS(FarmItem.NACHOS, List.of(FarmItem.CHEESE, FarmItem.PEPSI)),
    SHAKE(FarmItem.SHAKE, List.of(FarmItem.MONSTER, FarmItem.MILK)),
    LOBOTOMY(FarmItem.LOBOTOMY, List.of(FarmItem.PILK, FarmItem.MONSTER, FarmItem.BRICK));

    private final FarmItem item;
    private final List<FarmItem> ingredients;

    Recipe(FarmItem item, List<FarmItem> ingredients) {
        this.item = item;
        this.ingredients = ingredients;
    }

    static Recipe of(String code) {
        return Arrays
            .stream(values())
            .filter(recipe -> recipe.item.code().equals(code))
            .findFirst()
            .orElseThrow(() -> new ApiException(ErrorCode.INVALID_INPUT));
    }

    FarmItem item() {
        return item;
    }

    List<FarmItem> ingredients() {
        return ingredients;
    }
}
