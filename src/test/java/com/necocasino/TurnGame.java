package com.necocasino;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.games.GameRules;
import com.necocasino.games.GameStep;

import java.util.Map;

/**
 * A game with turns and something to hide, which the real ones don't have yet: `double` charges the stake again, `stand`
 * pays it twice, and leaving gives it back.
 */
public class TurnGame implements GameRules {

    public static final String KIND = "test_turns";

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of();
    }

    @Override
    public JsonNode view(JsonNode data) {
        return JsonNodeFactory.instance.objectNode().set("doubles", data.get("doubles"));
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        return new GameStep(state(0), 0, null);
    }

    @Override
    public GameStep act(JsonNode data, int stakedChips, String action, ObjectNode input) {
        return switch (action) {
            case "double" -> new GameStep(state(data.get("doubles").asInt() + 1), stakedChips, null);
            case "stand" -> new GameStep(data, 0, stakedChips * 2);
            default -> throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        };
    }

    @Override
    public GameStep expire(JsonNode data, int stakedChips) {
        return new GameStep(data, 0, stakedChips);
    }

    private ObjectNode state(int doubles) {
        return JsonNodeFactory.instance.objectNode().put("doubles", doubles).put("hidden", "the deck");
    }
}
