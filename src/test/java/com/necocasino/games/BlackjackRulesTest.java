package com.necocasino.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What each hand pays, and what the player may see and do. Cards come in the order they are drawn: two and two. */
class BlackjackRulesTest {

    private static final int ENTRY = 101;
    private static final ObjectNode NOTHING = JsonNodeFactory.instance.objectNode();

    private final StackedShoe shoe = new StackedShoe();
    private final BlackjackRules rules = new BlackjackRules(shoe);

    @ParameterizedTest(name = "{0}, {1}")
    @CsvSource(nullValues = "-", value = {
            "AS KD 5H 9C, -, blackjack, 252",
            "AS KD KH AC, -, push, 101",
            "10S 9D KH AC, -, loss, 0",
            "10S 9D 10H 8C, stand, win, 202",
            "10S 8D 10H 8C, stand, push, 101",
            "10S 7D 10H 8C, stand, loss, 0",
            "10S 2D 10H 6C KD, stand, win, 202",
            "10S 8D AH 6C, stand, win, 202",
            "10S 8D AH 2C 2D 2S, stand, win, 202",
            "10S 5D 10H 6C KD, hit, loss, 0",
            "10S 5D 10H 7C 6D, hit, win, 202",
            "AS 5D 10H 7C KD 5C, hit hit, win, 202",
            "2S 5D 10H 6C AD 5C, hit stand, loss, 0",
            "5S 6D 10H 7C KD, double, win, 404",
            "5S 6D 10H 8C 7S, double, push, 202",
            "5S 6D 10H 7C 2D, double, loss, 0",
            "10S 6D 10H 6C KD, double, loss, 0"})
    void paysWhatTheHandsAreWorth(String cards, String moves, String outcome, int prize) {
        GameStep last = play(cards, moves == null ? new String[0] : moves.split(" "));

        assertThat(last.prizeChips()).isEqualTo(prize);
        assertThat(rules.view(last.data()).get("outcome").asString()).isEqualTo(outcome);
        assertThat(shoe.cards).as("cards nobody drew").isEmpty();
    }

    @Test
    void keepsTheSecondCardOfTheDealerHiddenUntilTheEnd() {
        GameStep open = play("5S 6D 10H 7C");
        assertThat(rules.view(open.data())).isEqualTo(json(
            """
                {"player": ["5S", "6D"], "dealer": ["10H"], "actions": ["hit", "stand", "double"], "outcome": null}
                """));

        shoe.stack("2D");
        GameStep hit = rules.act(open.data(), ENTRY, "hit", NOTHING);
        assertThat(rules.view(hit.data())).isEqualTo(json(
            """
                {"player": ["5S", "6D", "2D"], "dealer": ["10H"], "actions": ["hit", "stand"], "outcome": null}
                """));

        GameStep stand = rules.act(hit.data(), ENTRY, "stand", NOTHING);
        assertThat(rules.view(stand.data())).isEqualTo(json(
            """
                {"player": ["5S", "6D", "2D"], "dealer": ["10H", "7C"], "actions": [], "outcome": "loss"}
                """));
    }

    @Test
    void chargesTheEntryAgainOnlyToDouble() {
        GameStep open = play("5S 6D 10H 7C");
        assertThat(open.chargeChips()).isZero();

        shoe.stack("2D 2D");
        GameStep hit = rules.act(open.data(), ENTRY, "hit", NOTHING);
        assertThat(hit.chargeChips()).isZero();
        assertThat(rules.act(open.data(), ENTRY, "double", NOTHING).chargeChips()).isEqualTo(ENTRY);

        expectRefusal(ErrorCode.ACTION_NOT_ALLOWED, () -> rules.act(hit.data(), ENTRY, "double", NOTHING));
    }

    @Test
    void refusesWhatItDoesNotExpect() {
        ObjectNode input = JsonNodeFactory.instance.objectNode().put("card", "AS");
        JsonNode data = play("5S 6D 10H 7C").data();

        expectRefusal(ErrorCode.INVALID_INPUT, () -> rules.open(ENTRY, input));
        expectRefusal(ErrorCode.INVALID_INPUT, () -> rules.act(data, ENTRY, "hit", input));
        expectRefusal(ErrorCode.ACTION_NOT_ALLOWED, () -> rules.act(data, ENTRY, "split", NOTHING));
    }

    @Test
    void standsForAPlayerWhoLeft() {
        GameStep open = play("10S 9D 10H 6C");

        shoe.stack("KD");
        GameStep left = rules.expire(open.data(), ENTRY);

        assertThat(left.prizeChips()).isEqualTo(202);
        assertThat(left.chargeChips()).isZero();
    }

    @Test
    void drawsFromSixDecksWithoutTheCardsOnTheTable() {
        GameStep open = play("5S 5S 10H 7C");
        shoe.stack("5S");
        rules.act(open.data(), ENTRY, "hit", NOTHING);

        assertThat(shoe.sizes).containsExactly(312, 311, 310, 309, 308);
    }

    private GameStep play(String cards, String... moves) {
        shoe.stack(cards);
        GameStep step = rules.open(ENTRY, NOTHING);

        for (String move : moves) {
            assertThat(step.prizeChips()).as("the prize before %s", move).isNull();
            step = rules.act(step.data(), ENTRY, move, NOTHING);
        }

        return step;
    }

    private JsonNode json(String text) {
        return JsonMapper.shared().readTree(text);
    }

    private void expectRefusal(ErrorCode code, Runnable move) {
        assertThatThrownBy(move::run).isInstanceOfSatisfying(
            ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
    }

    /** Picks the cards the test says, from the last deck: the ones on the table are taken from the first ones. */
    private static class StackedShoe implements RandomGenerator {

        private static final List<String> RANKS =
            List.of("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K");

        private final Deque<String> cards = new ArrayDeque<>();
        private final List<Integer> sizes = new ArrayList<>();

        private void stack(String next) {
            cards.addAll(List.of(next.split(" ")));
        }

        @Override
        public int nextInt(int size) {
            sizes.add(size);
            String card = cards.remove();
            int suit = "SHDC".indexOf(card.charAt(card.length() - 1));

            return size - 52 + suit * 13 + RANKS.indexOf(card.substring(0, card.length() - 1));
        }

        @Override
        public long nextLong() {
            throw new UnsupportedOperationException("The shoe draws with nextInt");
        }
    }
}
