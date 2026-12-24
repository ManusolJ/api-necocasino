package com.necocasino.games;

import tools.jackson.databind.node.ObjectNode;

/** A player at a table, and what the game knows about them. It can hold what the others may not see. */
public record Seat(
    String userId,
    String name,
    ObjectNode data
) {

    Seat with(ObjectNode newData) {
        return new Seat(userId, name, newData);
    }
}
