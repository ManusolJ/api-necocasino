package com.necocasino.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Instant;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** When a game starts, what each turn does and who takes the pot. How players get to a table is in TableTest. */
class LastStandingRulesTest {

    private static final int ENTRY = 100;
    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final ObjectNode NOTHING = JsonNodeFactory.instance.objectNode();

    private final LastStandingRules rules = new LastStandingRules(new Random(1));

    @Test
    void startsTwentySecondsAfterTheSecondPlayerOrOnceFull() {
        Table alone = seat(1);
        assertThat(alone.dueAt()).isNull();

        Table two = sit(alone, "1", NOW);
        assertThat(two.dueAt()).isEqualTo(NOW.plusSeconds(20));
        assertThat(sit(two, "2", NOW.plusSeconds(5)).dueAt()).as("nobody puts it off").isEqualTo(two.dueAt());

        Table left = rules.afterSeatsChange(two.withSeats(two.seats().subList(0, 1)), NOW);
        assertThat(left.dueAt()).isNull();

        assertThat(seat(7).started()).isFalse();
        assertThat(seat(8).started()).isTrue();
    }

    @Test
    void seatsEveryoneOnATileOfTheirOwn() {
        assertThat(seat(8).seats().stream().map(seat -> seat.data().get("tile").asInt())).doesNotHaveDuplicates();
    }

    @Test
    void playsTheTurnOnceEveryoneHasPicked() {
        Table table = start(3);
        table = pick(table, 0, tile(table, 0));
        table = pick(table, 1, tile(table, 0));
        assertThat(table.data().get("turn").asInt()).isZero();

        table = pick(table, 2, tile(table, 0));
        assertThat(table.data().get("turn").asInt()).isEqualTo(1);
        assertThat(table.data().get("blown").size()).isEqualTo(4);
        assertThat(table.data().get("tiles").size()).isEqualTo(12);
    }

    @Test
    void leavesWhoeverDoesNotPickOnTheirTile() {
        Table table = start(4);
        List<Integer> before = tiles(table);

        assertThat(tiles(rules.afterDue(table, NOW))).isEqualTo(before);
    }

    @Test
    void keepsEachPickFromTheOthers() {
        Table table = start(3);
        int tile = tile(table, 5);
        Table picked = pick(table, 1, tile);

        assertThat(rules.view(picked, 1, NOW).get("yourPick").asInt()).isEqualTo(tile);

        JsonNode rival = rules.view(picked, 0, NOW);
        assertThat(rival.get("yourPick").isNull()).isTrue();
        assertThat(rival.get("players").get(1).get("hasPicked").asBoolean()).isTrue();
        assertThat(rival.get("players")).isEqualTo(
            JsonMapper.shared().readTree(
                rules.view(table, 0, NOW).get("players").toString().replaceFirst(
                    "(\"name\":\"1\".*?\"hasPicked\":)false", "$1true")));
    }

    @Test
    void countsDownWithTimeToSeeTheLastTurn() {
        Table table = start(2);
        assertThat(secondsLeft(table, NOW)).isEqualTo(15.0);

        while (table.dueAt() != null && table.data().get("turn").asInt() == 0) {
            table = rules.afterDue(table, NOW);
        }

        if (table.dueAt() != null) {
            assertThat(secondsLeft(table, NOW)).isEqualTo(22.0);
        }
    }

    @Test
    void cannotChangeAPickOrMakeOneForATurnThatIsOver() {
        Table table = pick(start(3), 0, tile(start(3), 0));
        assertThat(pick(table, 0, tile(table, 4))).isEqualTo(table);

        Table next = rules.afterDue(table, NOW);
        assertThat(rules.act(next, 0, "pick", input(0, 0), NOW).table()).isEqualTo(next);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"tile\": 1}", "{\"tile\": 16, \"turn\": 0}", "{\"tile\": -1, \"turn\": 0}",
            "{\"tile\": 1.5, \"turn\": 0}", "{\"tile\": 1, \"turn\": 1}", "{\"tile\": 1, \"turn\": 0, \"x\": 1}"})
    void refusesAnythingButATileOfThisTurn(String input) {
        ObjectNode read = (ObjectNode) JsonMapper.shared().readTree(input);

        assertRefused(ErrorCode.INVALID_INPUT, () -> rules.act(start(2), 0, "pick", read, NOW));
    }

    @Test
    void refusesOtherMovesAndOtherEntries() {
        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> rules.act(start(2), 0, "hit", NOTHING, NOW));
        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> rules.act(seat(2), 0, "pick", input(0, 0), NOW));
        assertRefused(ErrorCode.ENTRY_OUT_OF_RANGE, () -> rules.readRequest(200, NOTHING));
        assertRefused(ErrorCode.INVALID_INPUT, () -> rules.readRequest(100, input(0, 0)));
    }

    /** Whoever is out knows at once. The winners get the pot, never more, and all have the same chance. */
    @Test
    void givesThePotToTheLastOnesInEveryGame() {
        Random picks = new Random(2);
        int games = 6000;
        long[] won = new long[4];

        for (int game = 0; game < games; game++) {
            Table table = start(4);

            while (table.dueAt() != null) {
                int turn = table.data().get("turn").asInt();

                for (int i = 0; i < 4 && table.data().get("turn").asInt() == turn; i++) {
                    if (rules.prize(table, i) == null) {
                        table = pick(table, i, tile(table, picks.nextInt(table.data().get("tiles").size())));
                    } else {
                        assertThat(rules.prize(table, i)).isZero();
                    }
                }
            }

            int paid = 0;

            for (int i = 0; i < 4; i++) {
                won[i] += rules.prize(table, i);
                paid += rules.prize(table, i);
                assertThat(rules.view(table, i, NOW).get("phase").asString()).isEqualTo("over");
            }

            assertThat(paid).isBetween(388, 390);
        }

        for (long mine : won) {
            assertThat((double) mine / games / ENTRY).isCloseTo(0.975, within(0.06));
        }
    }

    private Table seat(int players) {
        Table table = new Table(
            1,
            "last_standing",
            null,
            ENTRY,
            false,
            List.of(),
            ((TableRequest.Open) rules.readRequest(ENTRY, NOTHING)).data(),
            null);

        for (int i = 0; i < players; i++) {
            table = sit(table, "" + i, NOW);
        }

        return table;
    }

    private Table sit(Table table, String userId, Instant now) {
        return rules.afterSeatsChange(table.with(new Seat(userId, userId, rules.newSeat(table))), now);
    }

    private Table start(int players) {
        return rules.afterDue(seat(players), NOW);
    }

    private Table pick(Table table, int seat, int tile) {
        return rules.act(table, seat, "pick", input(tile, table.data().get("turn").asInt()), NOW).table();
    }

    private ObjectNode input(int tile, int turn) {
        return JsonNodeFactory.instance.objectNode().put("tile", tile).put("turn", turn);
    }

    private int tile(Table table, int index) {
        return table.data().get("tiles").get(index).asInt();
    }

    private List<Integer> tiles(Table table) {
        return table.seats().stream().map(seat -> seat.data().get("tile").asInt()).toList();
    }

    private double secondsLeft(Table table, Instant now) {
        return rules.view(table, 0, now).get("secondsLeft").asDouble();
    }

    private void assertRefused(ErrorCode code, Runnable move) {
        assertThatThrownBy(move::run)
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
    }
}
