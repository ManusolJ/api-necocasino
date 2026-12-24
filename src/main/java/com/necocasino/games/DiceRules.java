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

/** Bet that a roll from 1 to 100 goes over a target or not; the less likely the bet, the more it pays. */
@Component
public class DiceRules implements GameRules {

    private static final int HIGHEST_ROLL = 100;
    private static final int MIN_TARGET = 5;
    private static final int MAX_TARGET = 95;
    private static final int RETURN_PER_THOUSAND = 975;

    /** The bets that win half the time or less. */
    private static final String COMPARABLE_ROUNDS =
        "($.direction == \"over\" && $.target >= 50) || ($.direction == \"under\" && $.target <= 50)";

    private static final String OVER = "over";
    private static final String UNDER = "under";

    private final RandomGenerator random;

    public DiceRules(RandomGenerator random) {
        this.random = random;
    }

    @Override
    public String kind() {
        return "dice";
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of(
            "minTarget", MIN_TARGET,
            "maxTarget", MAX_TARGET,
            "houseEdgePercent", BigDecimal.valueOf(1000 - RETURN_PER_THOUSAND, 1));
    }

    @Override
    public JsonNode view(JsonNode data) {
        return data;
    }

    @Override
    public String comparableRounds() {
        return COMPARABLE_ROUNDS;
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        int target = readTarget(input);
        boolean over = readDirection(input).equals(OVER);
        int roll = random.nextInt(1, HIGHEST_ROLL + 1);
        int winPercent = over ? HIGHEST_ROLL - target : target;
        boolean won = roll > target == over;

        return new GameStep(
            JsonNodeFactory.instance
                .objectNode()
                .put("target", target)
                .put("direction", over ? OVER : UNDER)
                .put("roll", roll),
            0,
            won ? prize(entryChips, winPercent) : 0);
    }

    private int readTarget(ObjectNode input) {
        JsonNode target = input.path("target");

        if (input.size() != 2 || !target.isIntegralNumber() || !target.canConvertToInt()
            || target.asInt() < MIN_TARGET || target.asInt() > MAX_TARGET) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return target.asInt();
    }

    private String readDirection(ObjectNode input) {
        String direction = input.path("direction").asString("");

        if (!(direction.equals(OVER) || direction.equals(UNDER))) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return direction;
    }

    private int prize(int entryChips, int winPercent) {
        return Math.toIntExact((long) entryChips * RETURN_PER_THOUSAND / (winPercent * 10L));
    }
}
