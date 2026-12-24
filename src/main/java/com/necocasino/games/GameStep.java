package com.necocasino.games;

import tools.jackson.databind.JsonNode;

/**
 * What a game decided: the round's new state, the chips it charges on top of the entry, and the prize, entry included.
 * The round stays open while prizeChips is null; a prize of 0 is a loss. A refund gives back the chips of a round that
 * was never played, so it doesn't count as one.
 */
public record GameStep(
    JsonNode data,
    int chargeChips,
    Integer prizeChips,
    boolean refund
) {

    public GameStep(JsonNode data, int chargeChips, Integer prizeChips) {
        this(data, chargeChips, prizeChips, false);
    }
}
