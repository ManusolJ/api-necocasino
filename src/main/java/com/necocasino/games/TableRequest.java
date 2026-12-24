package com.necocasino.games;

import tools.jackson.databind.node.ObjectNode;

/** Where a player wants to sit. The data is what a new table starts with. */
public sealed interface TableRequest {

    /** With anyone who plays for the same entry. */
    record Open(
        ObjectNode data
    ) implements TableRequest {
    }

    /** In a new room, for the ones they give its code to. */
    record NewRoom(
        ObjectNode data
    ) implements TableRequest {
    }

    /** In the room with that code. */
    record Room(
        String code
    ) implements TableRequest {
    }
}
