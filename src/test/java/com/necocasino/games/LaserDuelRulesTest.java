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

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What each pair of moves does. The seats, the clock and the pot are in LastStandingRulesTest and TableTest. */
class LaserDuelRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final ObjectNode NOTHING = JsonNodeFactory.instance.objectNode();

    private final LaserDuelRules rules = new LaserDuelRules();

    /** Each turn is what both do, by their initials. A hit gives the pot of 195 to one, and a draw 97 to each. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "sh ch         | shoot, charge   | 0, 2 | 195, 0",
            "ch sh         | charge, shoot   | 2, 0 | 0, 195",
            "sh co         | shoot, cover    | 0, 1 | -",
            "sh sh         | shoot, shoot    | 0, 0 | -",
            "ch ch         | charge, charge  | 2, 2 | -",
            "co co         | cover, cover    | 1, 1 | -",
            "ch co ch co ch co | charge, cover | 3, 1 | -",
            "ch co ch co sh co | blast, cover  | 0, 1 | 195, 0",
            "ch co ch co sh sh | blast, shoot  | 0, 0 | -",
            "ch ch ch ch sh sh | blast, blast  | 0, 0 | -",
            "ch ch ch co sh ch | blast, charge | 0, 3 | 195, 0"})
    void playsTheMovesOfBoth(String picks, String moves, String charges, String prizes) {
        Table table = play(picks.split(" "));

        assertThat(read(table, "move")).isEqualTo(moves);
        assertThat(read(table, "charges")).isEqualTo(charges);
        assertThat(prizes(table)).isEqualTo(prizes == null ? "null, null" : prizes);
    }

    @Test
    void splitsThePotIfNobodyFallsInFifteenTurns() {
        Table table = start();

        for (int turn = 0; turn < 14; turn++) {
            table = turn(table, "co", "co");
        }

        assertThat(prizes(table)).isEqualTo("null, null");
        assertThat(prizes(turn(table, "co", "co"))).isEqualTo("97, 97");
    }

    @Test
    void startsAsSoonAsTheSecondPlayerComes() {
        Table alone = sit(table(), "a");
        assertThat(alone.started()).isFalse();
        assertThat(alone.dueAt()).isNull();

        Table both = sit(alone, "b");
        assertThat(both.started()).isTrue();
        assertThat(rules.view(both, 0, NOW).get("secondsLeft").asDouble()).isEqualTo(10);
    }

    @Test
    void coversWhoeverDoesNotPick() {
        Table table = rules.afterDue(pick(start(), 0, "shoot"), NOW);

        assertThat(read(table, "move")).isEqualTo("shoot, cover");
        assertThat(rules.view(table, 0, NOW).get("secondsLeft").asDouble()).isEqualTo(14);
    }

    @Test
    void showsBothTheChargesAndNeverThePick() {
        Table table = pick(start(), 0, "shoot");
        JsonNode rival = rules.view(table, 1, NOW);

        assertThat(rival).isEqualTo(JsonMapper.shared().readTree(
            """
                {"phase": "picking", "you": 1, "yourPick": null, "turn": 0, "secondsLeft": 10.0, "potChips": 195,
                 "winners": [], "players": [
                    {"name": "a", "charges": 1, "move": null, "hasPicked": true},
                    {"name": "b", "charges": 1, "move": null, "hasPicked": false}]}
                """));
        assertThat(rules.view(table, 0, NOW).get("yourPick").asString()).isEqualTo("shoot");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"move\": \"blast\", \"turn\": 0}", "{\"move\": \"\", \"turn\": 0}", "{\"move\": 1, \"turn\": 0}",
            "{\"move\": null, \"turn\": 0}", "{\"move\": \"cover\"}", "{\"turn\": 0}",
            "{\"move\": \"cover\", \"turn\": 1}",
            "{\"tile\": 1, \"turn\": 0}", "{\"move\": \"cover\", \"turn\": 0, \"x\": 1}"})
    void refusesAnythingButAMoveOfThisTurn(String input) {
        ObjectNode read = (ObjectNode) JsonMapper.shared().readTree(input);

        assertRefused(() -> rules.act(start(), 0, "pick", read, NOW));
    }

    @Test
    void refusesAShotWithoutACharge() {
        Table table = turn(start(), "sh", "co");

        assertRefused(() -> pick(table, 0, "shoot"));
    }

    private Table play(String... picks) {
        Table table = start();

        for (int i = 0; i < picks.length; i += 2) {
            table = turn(table, picks[i], picks[i + 1]);
        }

        return table;
    }

    private Table turn(Table table, String first, String second) {
        return pick(pick(table, 0, name(first)), 1, name(second));
    }

    private String name(String initials) {
        return switch (initials) {
            case "sh" -> "shoot";
            case "ch" -> "charge";
            default -> "cover";
        };
    }

    private Table pick(Table table, int seat, String move) {
        ObjectNode input = JsonNodeFactory.instance
            .objectNode()
            .put("move", move)
            .put("turn", table.data().get("turn").asInt());

        return rules.act(table, seat, "pick", input, NOW).table();
    }

    private Table table() {
        ObjectNode data = ((TableRequest.Open) rules.readRequest(100, NOTHING)).data();

        return new Table(1, "laser_duel", null, 100, false, List.of(), data, null);
    }

    private Table start() {
        return sit(sit(table(), "a"), "b");
    }

    private Table sit(Table table, String userId) {
        return rules.afterSeatsChange(table.with(new Seat(userId, userId, rules.newSeat(table))), NOW);
    }

    private String read(Table table, String name) {
        JsonNode players = rules.view(table, 0, NOW).get("players");

        return players.get(0).get(name).asString() + ", " + players.get(1).get(name).asString();
    }

    private String prizes(Table table) {
        return rules.prize(table, 0) + ", " + rules.prize(table, 1);
    }

    private void assertRefused(Runnable move) {
        assertThatThrownBy(move::run)
            .isInstanceOfSatisfying(
                ApiException.class,
                ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }
}
