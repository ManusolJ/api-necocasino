package com.necocasino.games;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** What each bet pays, and that no horse is better than another. The race itself is in HorseRaceSimulatorTest. */
class HorseRaceRulesTest {

    private static final int ENTRY = 101;
    private static final int HORSES = 6;
    private static final ObjectNode NOTHING = JsonNodeFactory.instance.objectNode();

    @Test
    void saysWhatEachMapPays() {
        assertThat(rules(1).describe().get("maps"))
            .asInstanceOf(InstanceOfAssertFactories.LIST)
            .contains(
                Map.of("id", "zigzag", "horses", 6, "payoutMultiplier", new BigDecimal("5.85")),
                Map.of("id", "pinball", "horses", 5, "payoutMultiplier", new BigDecimal("4.87")),
                Map.of("id", "windmill", "horses", 4, "payoutMultiplier", new BigDecimal("3.90")));
    }

    /** The same seed runs the same race, whoever the player bets on. */
    @Test
    void paysOnlyTheHorseWhoWins() {
        for (int seed = 0; seed < 50; seed++) {
            for (int horse = 0; horse < HORSES; horse++) {
                GameStep open = open(seed, horse);
                JsonNode view = rules(seed).view(open.data());
                int winner = view.get("horses").get(view.get("race").get("winner").asInt()).asInt();

                assertThat(open.prizeChips()).isNull();
                assertThat(open.chargeChips()).isZero();
                assertThat(view.get("horse").asInt()).isEqualTo(horse);
                assertThat(finish(open).prizeChips()).isEqualTo(horse == winner ? 590 : 0);
            }
        }
    }

    /** Some starts of a map win more than twice as often as others. */
    @Test
    void givesEveryHorseTheSameChance() {
        HorseRaceRules rules = rules(1);
        int races = 12_000;
        int[] wins = new int[HORSES];

        for (int race = 0; race < races; race++) {
            JsonNode view = rules.open(ENTRY, bet(0)).data();
            wins[view.get("horses").get(view.get("race").get("winner").asInt()).asInt()]++;
        }

        for (int won : wins) {
            assertThat((double) won / races).isCloseTo(1.0 / HORSES, within(0.015));
        }
    }

    @Test
    void putsEachHorseOnOneStart() {
        JsonNode view = open(1, 0).data();
        List<Integer> horses = new ArrayList<>();
        view.get("horses").forEach(horse -> horses.add(horse.asInt()));

        assertThat(horses).containsExactlyInAnyOrderElementsOf(IntStream.range(0, HORSES).boxed().toList());
        assertThat(view.get("race").get("paths").size()).isEqualTo(HORSES);
    }

    @Test
    void paysTheSameToWhoeverLeaves() {
        for (int horse = 0; horse < HORSES; horse++) {
            GameStep open = open(1, horse);

            assertThat(rules(1).expire(open.data(), ENTRY)).isEqualTo(finish(open));
        }
    }

    @Test
    void forgetsTheWayTheyWentOnceItIsOver() {
        GameStep open = open(1, 0);
        ObjectNode expected = (ObjectNode) open.data().deepCopy();
        ((ObjectNode) expected.get("race")).putArray("paths");

        assertThat(finish(open).data()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"map\": \"zigzag\"}", "{\"horse\": 0}", "{\"map\": \"nowhere\", \"horse\": 0}",
            "{\"map\": \"zigzag\", \"horse\": -1}", "{\"map\": \"zigzag\", \"horse\": 6}",
            "{\"map\": \"zigzag\", \"horse\": 0.5}", "{\"map\": \"zigzag\", \"horse\": \"0\"}",
            "{\"map\": \"zigzag\", \"horse\": 4294967296}", "{\"map\": \"zigzag\", \"horse\": 0, \"winner\": 0}"})
    void refusesAnythingButAMapAndOneOfItsHorses(String input) {
        assertRefused(ErrorCode.INVALID_INPUT, () -> rules(1).open(ENTRY, (ObjectNode) json(input)));
    }

    @Test
    void refusesAnyMoveButFinish() {
        JsonNode data = open(1, 0).data();

        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> rules(1).act(data, ENTRY, "hit", NOTHING));
        assertRefused(ErrorCode.INVALID_INPUT, () -> rules(1).act(data, ENTRY, "finish", bet(0)));
    }

    private void assertRefused(ErrorCode code, Runnable move) {
        assertThatThrownBy(move::run)
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
    }

    private GameStep open(int seed, int horse) {
        return rules(seed).open(ENTRY, bet(horse));
    }

    private GameStep finish(GameStep open) {
        return rules(1).act(open.data(), ENTRY, "finish", NOTHING);
    }

    private HorseRaceRules rules(int seed) {
        HorseRaceTracks tracks = new HorseRaceTracks(new Random(seed), JsonMapper.shared());

        return new HorseRaceRules(tracks, new HorseRaceRooms(tracks));
    }

    private ObjectNode bet(int horse) {
        return JsonNodeFactory.instance.objectNode().put("map", "zigzag").put("horse", horse);
    }

    private JsonNode json(String text) {
        return JsonMapper.shared().readTree(text);
    }
}
