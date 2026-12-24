package com.necocasino.games;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.time.Instant;

/**
 * How several players share a game. As in GameRules, they only decide: TableService finds the table, holds it and saves
 * it, and looks after `wait`, `leave` and `finish`, which are the same in every game. A table never changes in place:
 * each function returns the new one.
 */
public interface TableRules {

    /** The table the opening choice is for, or null if it is to play alone. */
    TableRequest readRequest(long entryChips, ObjectNode input);

    int maxPlayers(Table table);

    /** What sitting down costs: the entry, unless the game charges it later. */
    default int seatChips(Table table) {
        return table.entryChips();
    }

    /** What the game keeps about a player who sits down. */
    ObjectNode newSeat(Table table);

    /** What a new room like this one starts with. Only for games with rooms. */
    default ObjectNode again(Table table) {
        throw new IllegalStateException(table.game() + " has no rooms");
    }

    /** Someone has come or gone, and the game may start, or no longer be about to. */
    Table afterSeatsChange(Table table, Instant now);

    /** The time of dueAt has come. */
    default Table afterDue(Table table, Instant now) {
        throw new IllegalStateException(table.game() + " has nothing to wait for");
    }

    /** Applies a player's move. */
    TableStep act(Table table, int seat, String action, ObjectNode input, Instant now);

    /** What the player gets, the entry included; null while it isn't decided. */
    Integer prize(Table table, int seat);

    /** Whether the round stays open once its prize is decided, until the game says `finish`. */
    default boolean waitsToBeSeen() {
        return false;
    }

    /** What that player may see. The seat is -1 for one who went before the start. */
    JsonNode view(Table table, int seat, Instant now);

    /** The same once their round has settled, which is what is kept of it. */
    default JsonNode lastView(Table table, int seat, Instant now) {
        return view(table, seat, now);
    }

    /** How long a player can go without a word: before the start, they lose the seat. */
    Duration patience(Table table);
}
