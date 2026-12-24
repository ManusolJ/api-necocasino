package com.necocasino.games;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Two players charge, shoot or cover at the same time, until one is hit. A shot takes a charge, hits whoever is charging
 * and is stopped by a cover. With every charge it takes them all and goes through the cover: without that, covering
 * every turn would never lose. Two shots stop each other. If nobody falls in all the turns, they split the pot.
 */
@Component
public class LaserDuelRules extends TurnTableRules {

    private static final int START_CHARGES = 1;
    private static final int MAX_CHARGES = 3;
    private static final int TURNS = 15;

    private static final String CHARGE = "charge";
    private static final String SHOOT = "shoot";
    private static final String COVER = "cover";
    /** A shot with every charge: players pick to shoot, and see that it was this. */
    private static final String BLAST = "blast";
    private static final Set<String> MOVES = Set.of(CHARGE, SHOOT, COVER);

    private static final String MOVE = "move";
    private static final String CHARGES = "charges";

    public LaserDuelRules() {
        super(2, 2, Duration.ofSeconds(10), Duration.ofSeconds(4));
    }

    @Override
    public String kind() {
        return "laser_duel";
    }

    @Override
    Map<String, Object> describeGame() {
        return Map.of("startCharges", START_CHARGES, "maxCharges", MAX_CHARGES, "turns", TURNS);
    }

    @Override
    ObjectNode newTable() {
        return JsonNodeFactory.instance.objectNode();
    }

    @Override
    ObjectNode newPlayer(Table table) {
        return player(START_CHARGES, null);
    }

    @Override
    String pickName() {
        return MOVE;
    }

    @Override
    boolean canPick(Table table, int seat, JsonNode move) {
        return move.isString() && MOVES.contains(move.asString())
            && (!move.asString().equals(SHOOT) || chargesOf(table.seats().get(seat)) > 0);
    }

    /** The duel ends with the first hit, so nobody is ever out of it before. */
    @Override
    boolean isOut(Seat seat) {
        return false;
    }

    @Override
    Turn play(Table table, int turn) {
        List<ObjectNode> players = table.seats().stream().map(this::move).toList();
        String first = players.get(0).get(MOVE).asString();
        String second = players.get(1).get(MOVE).asString();
        List<Integer> winners = List.of();

        if (hits(first, second)) {
            winners = List.of(0);
        } else if (hits(second, first)) {
            winners = List.of(1);
        } else if (turn == TURNS) {
            winners = List.of(0, 1);
        }

        return new Turn(players, newTable(), winners);
    }

    @Override
    void show(Table table, ObjectNode view) {
        // Everything is in the players.
    }

    @Override
    void show(Seat seat, ObjectNode player) {
        player.put(CHARGES, chargesOf(seat));
        player.set(MOVE, seat.data().get(MOVE));
    }

    /** Whoever hasn't picked covers herself. */
    private ObjectNode move(Seat seat) {
        String pick = hasPicked(seat) ? pickOf(seat).asString() : COVER;
        int charges = chargesOf(seat);

        return switch (pick) {
            case CHARGE -> player(Math.min(charges + 1, MAX_CHARGES), CHARGE);
            case SHOOT -> charges == MAX_CHARGES ? player(0, BLAST) : player(charges - 1, SHOOT);
            default -> player(charges, COVER);
        };
    }

    private boolean hits(String move, String other) {
        return other.equals(CHARGE) && (move.equals(SHOOT) || move.equals(BLAST))
            || other.equals(COVER) && move.equals(BLAST);
    }

    private ObjectNode player(int charges, String move) {
        return JsonNodeFactory.instance.objectNode().put(CHARGES, charges).put(MOVE, move);
    }

    private int chargesOf(Seat seat) {
        return seat.data().get(CHARGES).asInt();
    }
}
