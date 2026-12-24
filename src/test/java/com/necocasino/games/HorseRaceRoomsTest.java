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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** The bets between friends. How they get into a room is in TableTest. */
class HorseRaceRoomsTest {

    private static final int ENTRY = 1000;
    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final ObjectNode NOTHING = JsonNodeFactory.instance.objectNode();

    private final HorseRaceRooms rooms = new HorseRaceRooms(new HorseRaceTracks(new Random(1), JsonMapper.shared()));

    @Test
    void sharesThePotBetweenTheOnesWhoBackedTheWinner() {
        boolean bothWon = false;
        boolean oneWon = false;

        for (int race = 0; race < 100; race++) {
            Table raced = race(2, 2, 5);
            int winner = HorseRaceTracks.winner(raced.data());

            assertThat(winner).as("only a horse someone backed").isIn(2, 5);
            assertThat(prizes(raced)).isEqualTo(winner == 2 ? List.of(1462, 1462, 0) : List.of(0, 0, 2925));
            bothWon |= winner == 2;
            oneWon |= winner == 5;
        }

        assertThat(bothWon && oneWon).isTrue();
    }

    /** Whoever is alone on a horse takes the whole pot, so she has to win less often than one that two players share. */
    @Test
    void givesEveryBetTheSameChance() {
        int races = 6000;
        int alone = 0;

        for (int race = 0; race < races; race++) {
            alone += HorseRaceTracks.winner(race(0, 1, 1).data()) == 0 ? 1 : 0;
        }

        assertThat((double) alone / races).isCloseTo(1.0 / 3, within(0.02));
    }

    @Test
    void chargesTheFirstBetAndNotAChangeOfHorse() {
        TableStep first = rooms.act(room(2), 1, "bet", horse(3), NOW);
        assertThat(first.chargeChips()).isEqualTo(ENTRY);

        TableStep second = rooms.act(first.table(), 1, "bet", horse(4), NOW);
        assertThat(second.chargeChips()).isZero();
        assertThat(rooms.view(second.table(), 0, NOW).get("players").get(1).get("horse").asInt()).isEqualTo(4);
        assertThat(rooms.view(second.table(), 0, NOW).get("potChips").asInt()).isEqualTo(975);
    }

    @Test
    void startsOnlyForTheHostWithTwoHorsesBacked() {
        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> start(bet(2, 2), 0));
        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> start(bet(2, 3), 1));
        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> start(race(2, 3), 0));
        assertThat(start(bet(2, 3), 0).started()).isTrue();
    }

    @Test
    void leavesOutWhoeverHasNotBet() {
        Table table = bet(2, 3);
        Table more = start(table.with(new Seat("late", "late", rooms.newSeat(table))), 0);

        assertThat(more.seats()).hasSize(2);
        assertThat(rooms.view(more, -1, NOW).get("phase").asString()).isEqualTo("left");
        assertThat(rooms.view(more, -1, NOW).get("race").isNull()).isTrue();
    }

    @Test
    void showsTheRaceOnlyOnceItHasStarted() {
        JsonNode before = rooms.view(bet(2, 3), 0, NOW);
        assertThat(before.get("phase").asString()).isEqualTo("waiting");
        assertThat(before.get("race").isNull()).isTrue();

        Table raced = race(2, 3);
        assertThat(rooms.view(raced, 0, NOW).get("race").get("paths").size()).isEqualTo(6);
        assertThat(rooms.lastView(raced, 0, NOW).get("race").get("paths").size()).isZero();
        assertThat(rooms.lastView(raced, 0, NOW).get("phase").asString()).isEqualTo("over");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1000 | {\"room\": \"new\"} | INVALID_INPUT",
            "1000 | {\"room\": \"new\", \"map\": \"nowhere\"} | INVALID_INPUT",
            "1000 | {\"room\": \"new\", \"map\": \"zigzag\", \"horse\": 1} | INVALID_INPUT",
            "10001 | {\"room\": \"new\", \"map\": \"zigzag\"} | ENTRY_OUT_OF_RANGE",
            "0 | {\"room\": \"1234\"} | INVALID_INPUT",
            "0 | {\"room\": \"12345\", \"map\": \"zigzag\"} | INVALID_INPUT",
            "100 | {\"room\": \"12345\"} | ENTRY_OUT_OF_RANGE"})
    void refusesAnythingButANewRoomOrACode(long entryChips, String input, ErrorCode code) {
        ObjectNode read = (ObjectNode) JsonMapper.shared().readTree(input);

        assertRefused(code, () -> rooms.readRequest(entryChips, read));
    }

    private Table room(int players) {
        Table table = new Table(
            1,
            "horse_race",
            "01234",
            ENTRY,
            false,
            List.of(),
            JsonNodeFactory.instance.objectNode().put("map", "zigzag"),
            null);

        for (int i = 0; i < players; i++) {
            table = table.with(new Seat("" + i, "" + i, rooms.newSeat(table)));
        }

        return table;
    }

    private Table bet(int... horses) {
        Table table = room(horses.length);

        for (int i = 0; i < horses.length; i++) {
            table = rooms.act(table, i, "bet", horse(horses[i]), NOW).table();
        }

        return table;
    }

    private Table race(int... horses) {
        return start(bet(horses), 0);
    }

    private Table start(Table table, int seat) {
        return rooms.act(table, seat, "start", NOTHING, NOW).table();
    }

    private List<Integer> prizes(Table table) {
        List<Integer> prizes = new ArrayList<>();

        for (int i = 0; i < table.seats().size(); i++) {
            prizes.add(rooms.prize(table, i));
        }

        return prizes;
    }

    private ObjectNode horse(int horse) {
        return JsonNodeFactory.instance.objectNode().put("horse", horse);
    }

    private void assertRefused(ErrorCode code, Runnable move) {
        assertThatThrownBy(move::run)
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
    }
}
