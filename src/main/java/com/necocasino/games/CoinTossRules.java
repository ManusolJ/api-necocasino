package com.necocasino.games;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.math.BigDecimal;
import java.util.Map;
import java.util.random.RandomGenerator;

/** Call a side; the right one pays 1.95 times the entry. */
@Component
public class CoinTossRules implements GameRules {

    private static final int PAYOUT_PERCENT = 195;

    private static final String HEADS = "heads";
    private static final String TAILS = "tails";

    private final RandomGenerator random;

    public CoinTossRules(RandomGenerator random) {
        this.random = random;
    }

    @Override
    public String kind() {
        return "coin_toss";
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of("payoutMultiplier", BigDecimal.valueOf(PAYOUT_PERCENT, 2));
    }

    @Override
    public JsonNode view(JsonNode data) {
        return data;
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        String call = readCall(input);
        String side = random.nextBoolean() ? HEADS : TAILS;
        int prizeChips = side.equals(call) ? prize(entryChips) : 0;

        return new GameStep(
            JsonNodeFactory.instance.objectNode().put("call", call).put("side", side),
            0,
            prizeChips);
    }

    private String readCall(ObjectNode input) {
        String call = input.path("call").asString("");

        if (input.size() != 1 || !(call.equals(HEADS) || call.equals(TAILS))) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return call;
    }

    private int prize(int entryChips) {
        return Math.toIntExact((long) entryChips * PAYOUT_PERCENT / 100);
    }
}
