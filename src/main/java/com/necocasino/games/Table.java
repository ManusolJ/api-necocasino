package com.necocasino.games;

import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A row of `casino_tables`: a game several players share, each with a round of their own. The seats go in the order they
 * were taken, and don't change once it has started. dueAt is when something happens even if nobody moves, and code is
 * null when anyone can sit.
 */
public record Table(
    int id,
    String game,
    String code,
    int entryChips,
    boolean started,
    List<Seat> seats,
    ObjectNode data,
    Instant dueAt
) {

    /** The player's place, or -1 if they aren't here. */
    public int seatOf(String userId) {
        for (int i = 0; i < seats.size(); i++) {
            if (seats.get(i).userId().equals(userId)) {
                return i;
            }
        }

        return -1;
    }

    public boolean isDue(Instant now) {
        return dueAt != null && !dueAt.isAfter(now);
    }

    public Table with(Seat seat) {
        List<Seat> more = new ArrayList<>(seats);
        more.add(seat);

        return withSeats(more);
    }

    public Table without(Set<String> userIds) {
        return withSeats(seats.stream().filter(seat -> !userIds.contains(seat.userId())).toList());
    }

    Table withSeats(List<Seat> newSeats) {
        return new Table(id, game, code, entryChips, started, List.copyOf(newSeats), data, dueAt);
    }

    Table withDueAt(Instant newDueAt) {
        return new Table(id, game, code, entryChips, started, seats, data, newDueAt);
    }

    Table start(ObjectNode newData, Instant newDueAt) {
        return new Table(id, game, code, entryChips, true, seats, newData, newDueAt);
    }
}
