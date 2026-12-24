package com.necocasino.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.Random;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** What each jump pays, and that nobody can know where the rocket blows up. */
class MoonRocketRulesTest {

    private static final int ENTRY = 101;
    private static final ObjectNode NOTHING = JsonNodeFactory.instance.objectNode();

    /** A draw of 0.5 blows up at 196: past 195 with half the chances. */
    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "0.5, 195, 196, 196, jumped",
            "0.5, 196, 0, 196, exploded",
            "0.5, 4000, 0, 196, exploded",
            "0.99, 1500, 1515, 9750, jumped",
            "0.0, 101, 0, 100, exploded",
            "0.9999, 5000, 5050, -, moon",
            "0.98, 4874, 4922, 4875, jumped"})
    void paysTheHeightOfAJumpBeforeItBlowsUp(
        double draw, int height, int prize, Integer explosion, String outcome) {
        MoonRocketRules rules = rules(draw);
        GameStep end = rules.act(rules.open(ENTRY, NOTHING).data(), ENTRY, "jump", height(height));
        JsonNode view = rules.view(end.data());

        assertThat(end.prizeChips()).isEqualTo(prize);
        assertThat(view.get("outcome").asString()).isEqualTo(outcome);
        assertThat(view.get("height").asInt()).isEqualTo(outcome.equals("exploded") ? explosion : height);

        if (explosion == null || explosion > 5000) {
            assertThat(view.get("explosion").isNull()).isTrue();
        } else {
            assertThat(view.get("explosion").asInt()).isEqualTo(explosion);
        }
    }

    @Test
    void neverTellsWhereItBlowsUpWhileItFlies() {
        MoonRocketRules rules = rules(0.5);
        GameStep open = rules.open(ENTRY, NOTHING);
        GameStep flying = rules.keepUp(open.data(), ENTRY, height(150));

        assertThat(rules.view(open.data()))
            .isEqualTo(json("{\"height\": 100, \"explosion\": null, \"outcome\": null}"));
        assertThat(rules.view(flying.data()))
            .isEqualTo(json("{\"height\": 150, \"explosion\": null, \"outcome\": null}"));
        assertThat(flying.prizeChips()).isNull();
    }

    @Test
    void endsWithNothingWhenItBlowsUpWithThePlayerInside() {
        MoonRocketRules rules = rules(0.5);
        GameStep end = rules.keepUp(rules.open(ENTRY, NOTHING).data(), ENTRY, height(300));

        assertThat(end.prizeChips()).isZero();
        assertThat(rules.view(end.data()))
            .isEqualTo(json("{\"height\": 196, \"explosion\": 196, \"outcome\": \"exploded\"}"));
    }

    /** A lost answer makes the game say the same height again. */
    @Test
    void takesTheSameHeightTwiceButNeverALowerOne() {
        MoonRocketRules rules = rules(0.5);
        JsonNode flying = rules.keepUp(rules.open(ENTRY, NOTHING).data(), ENTRY, height(150)).data();

        assertThat(rules.keepUp(flying, ENTRY, height(150)).data()).isEqualTo(flying);
        assertThat(rules.act(flying, ENTRY, "jump", height(150)).prizeChips()).isEqualTo(151);
        assertRefused(ErrorCode.INVALID_INPUT, () -> rules.keepUp(flying, ENTRY, height(149)));
        assertRefused(ErrorCode.INVALID_INPUT, () -> rules.act(flying, ENTRY, "jump", height(149)));
    }

    @ParameterizedTest
    @CsvSource({"0.5, 100, 101", "0.5, 150, 151", "0.0, 100, 0"})
    void paysWhoeverLeavesTheLastHeightKnown(double draw, int height, int prize) {
        MoonRocketRules rules = rules(draw);
        JsonNode open = rules.open(ENTRY, NOTHING).data();
        JsonNode left = height == 100 ? open : rules.keepUp(open, ENTRY, height(height)).data();

        assertThat(rules.expire(left, ENTRY).prizeChips()).isEqualTo(prize);
    }

    /** Whatever the plan, also asking on the way or leaving at once, the casino keeps the same. */
    @ParameterizedTest
    @ValueSource(ints = {100, 101, 110, 200, 1000})
    void givesBackTheSameWhereverThePlayerJumps(int goal) {
        MoonRocketRules rules = new MoonRocketRules(new Random(goal));
        int flights = 400_000;
        long paid = 0;

        for (int flight = 0; flight < flights; flight++) {
            GameStep step = rules.open(1000, NOTHING);

            if (goal > 150) {
                step = rules.keepUp(step.data(), 1000, height(150));
            }

            if (step.prizeChips() == null) {
                step = goal == 100
                    ? rules.expire(step.data(), 1000)
                    : rules.act(step.data(), 1000, "jump", height(goal));
            }

            paid += step.prizeChips();
        }

        assertThat(paid / (1000.0 * flights)).isCloseTo(0.975, within(0.02));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"height\": 100}", "{\"height\": 5001}", "{\"height\": 150.5}", "{\"height\": \"150\"}",
            "{\"height\": -150}", "{\"height\": 4294967446}", "{\"height\": 150, \"explosion\": 900}"})
    void refusesAnythingButAHeightItCanBeAt(String input) {
        MoonRocketRules rules = rules(0.5);
        JsonNode open = rules.open(ENTRY, NOTHING).data();

        assertRefused(ErrorCode.INVALID_INPUT, () -> rules.act(open, ENTRY, "jump", (ObjectNode) json(input)));
    }

    @Test
    void refusesOtherMovesAndAnyOpeningChoice() {
        MoonRocketRules rules = rules(0.5);
        JsonNode open = rules.open(ENTRY, NOTHING).data();

        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> rules.act(open, ENTRY, "hit", height(150)));
        assertRefused(ErrorCode.INVALID_INPUT, () -> rules.open(ENTRY, height(150)));
    }

    private MoonRocketRules rules(double draw) {
        return new MoonRocketRules(new LoadedRocket(draw));
    }

    private ObjectNode height(int height) {
        return JsonNodeFactory.instance.objectNode().put("height", height);
    }

    private JsonNode json(String text) {
        return JsonMapper.shared().readTree(text);
    }

    private void assertRefused(ErrorCode code, Runnable move) {
        assertThatThrownBy(move::run)
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
    }

    /** Draws whatever the test says. */
    private record LoadedRocket(
        double draw
    ) implements RandomGenerator {

        @Override
        public double nextDouble() {
            return draw;
        }

        @Override
        public long nextLong() {
            throw new UnsupportedOperationException("The rocket draws with nextDouble");
        }
    }
}
