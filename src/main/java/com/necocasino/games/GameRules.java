package com.necocasino.games;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * One game's rules. They only decide: the round pipeline moves the chips and saves the state. Input comes from the
 * browser, so anything a game doesn't expect in it is `invalid_input`.
 */
public interface GameRules {

    /** The game's id, as in its `casino_games` row. */
    String kind();

    /** The odds and limits the game shows, sent as `rules`. */
    Map<String, Object> describe();

    /** What the player may see of a round's state; anything hidden stays out. */
    JsonNode view(JsonNode data);

    /** Starts a round whose entry is already charged. */
    GameStep open(int entryChips, ObjectNode input);

    /** Applies a move. Games that settle as they open have none. */
    default GameStep act(JsonNode data, int stakedChips, String action, ObjectNode input) {
        throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
    }

    /**
     * The game says with `wait` how things are, many times in a round. It isn't a move: nothing is kept of it but the new
     * state, and the same one can come twice. Only for games where something happens without the player.
     */
    default GameStep keepUp(JsonNode data, int stakedChips, ObjectNode input) {
        throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
    }

    /** Ends a round the player left. It must return a prize, 0 included, and charge nothing. */
    default GameStep expire(JsonNode data, int stakedChips) {
        throw new IllegalStateException(kind() + " settles its rounds as they open");
    }

    /**
     * The rounds that count in a leaderboard's win ratio, as a JSON path predicate on their settled state; null when they
     * all do. A game where the player picks the odds needs one, or the safest bet always leads.
     */
    default String comparableRounds() {
        return null;
    }

    /** How players share the game, for the ones they can play together; null in the others. */
    default TableRules tables() {
        return null;
    }

    /** The only entries it can be played for, if the catalogue allows them; null when any between its limits will do. */
    default List<Integer> entries() {
        return null;
    }

    /** How long a round waits for the player's next move. */
    default Duration timeout() {
        return Duration.ofMinutes(10);
    }
}
