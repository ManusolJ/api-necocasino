package com.necocasino.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What a roll pays at each target, and what it takes for a bet. */
class DiceRulesTest {

    private final LoadedDice dice = new LoadedDice();
    private final DiceRules rules = new DiceRules(dice);

    @ParameterizedTest
    @CsvSource({
            "over, 50, 50, 0", "over, 50, 51, 196", "under, 50, 50, 196", "under, 50, 51, 0",
            "over, 95, 96, 1969", "over, 5, 6, 103", "under, 5, 5, 1969", "under, 95, 95, 103"})
    void paysByHowUnlikelyTheBetWas(String direction, int target, int roll, int prize) {
        assertThat(play(101, direction, target, roll)).isEqualTo(prize);
    }

    @ParameterizedTest
    @ValueSource(strings = {"over", "under"})
    void keepsTheSameEdgeAtEveryTargetAndNeverPaysAWinLessThanItsEntry(String direction) {
        for (int target = 5; target <= 95; target++) {
            long paid = 0;

            for (int roll = 1; roll <= 100; roll++) {
                int prize = play(100, direction, target, roll);
                assertThat(prize == 0 || prize > 100).as("%s %d, roll %d", direction, target, roll).isTrue();
                paid += play(50_000, direction, target, roll);
            }

            assertThat(paid / (100.0 * 50_000)).as("%s %d", direction, target).isBetween(0.9749, 0.975);
        }
    }

    @Test
    void rollsFromOneToAHundred() {
        play(100, "over", 50, 1);

        assertThat(dice.lowest).isEqualTo(1);
        assertThat(dice.bound).isEqualTo(101);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"target\": 50}", "{\"direction\": \"over\"}",
            "{\"target\": 4, \"direction\": \"over\"}", "{\"target\": 96, \"direction\": \"under\"}",
            "{\"target\": 50.5, \"direction\": \"over\"}", "{\"target\": \"50\", \"direction\": \"over\"}",
            "{\"target\": 4294967346, \"direction\": \"over\"}", "{\"target\": 50, \"direction\": \"exactly\"}",
            "{\"target\": 50, \"direction\": \"over\", \"roll\": 99}"})
    void refusesAnythingButATargetAndADirection(String input) {
        assertThatThrownBy(() -> rules.open(100, input(input)))
            .isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    private int play(int entryChips, String direction, int target, int roll) {
        dice.next = roll;

        return rules
            .open(entryChips, input("{\"target\": %d, \"direction\": \"%s\"}".formatted(target, direction)))
            .prizeChips();
    }

    private ObjectNode input(String json) {
        return (ObjectNode) JsonMapper.shared().readTree(json);
    }

    /** Rolls whatever the test says. */
    private static class LoadedDice implements RandomGenerator {

        private int next;
        private int lowest;
        private int bound;

        @Override
        public int nextInt(int lowest, int bound) {
            this.lowest = lowest;
            this.bound = bound;

            return next;
        }

        @Override
        public long nextLong() {
            throw new UnsupportedOperationException("The dice roll with nextInt");
        }
    }
}
