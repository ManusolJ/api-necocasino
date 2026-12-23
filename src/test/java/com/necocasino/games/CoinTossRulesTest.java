package com.necocasino.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.FakeCoin;
import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What a coin toss pays, and what it takes for a call. */
class CoinTossRulesTest {

    private final FakeCoin coin = new FakeCoin();
    private final CoinTossRules rules = new CoinTossRules(coin);

    @Test
    void paysTheRightCallInWholeChipsRoundedDown() {
        coin.landOnTails();

        assertThat(rules.open(101, input("{\"call\": \"tails\"}")).prizeChips()).isEqualTo(196);
        assertThat(rules.open(101, input("{\"call\": \"heads\"}")).prizeChips()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"call\": \"edge\"}", "{\"call\": {\"side\": \"heads\"}}",
            "{\"call\": \"heads\", \"side\": \"heads\"}"})
    void refusesAnythingButASide(String input) {
        assertThatThrownBy(() -> rules.open(100, input(input)))
            .isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    private ObjectNode input(String json) {
        return (ObjectNode) JsonMapper.shared().readTree(json);
    }
}
