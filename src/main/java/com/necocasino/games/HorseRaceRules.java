package com.necocasino.games;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Bet on the horse who gets to the goal first. The race is run as the round opens, and the round stays open while the
 * player watches it, so that the chips come after the finish. This is the game against the house: HorseRaceRooms has
 * the one with friends.
 */
@Component
public class HorseRaceRules implements GameRules {

    private static final int RETURN_PER_THOUSAND = 975;

    /**
     * The races against the house with the most horses. The player picks the map, and with fewer it is easier to win. In
     * a room it depends on what the others back.
     */
    private static final String COMPARABLE_ROUNDS = "$.horses.size() == 6 && !exists($.code)";

    private static final String FINISH = "finish";

    private final HorseRaceTracks tracks;
    private final HorseRaceRooms rooms;

    HorseRaceRules(HorseRaceTracks tracks, HorseRaceRooms rooms) {
        this.tracks = tracks;
        this.rooms = rooms;
    }

    @Override
    public String kind() {
        return "horse_race";
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of("maps", tracks.ids().stream().map(this::describe).toList(), "room", rooms.describe());
    }

    /** It gives the winner away before the race is seen, but by then nobody can change their bet. */
    @Override
    public JsonNode view(JsonNode data) {
        return data;
    }

    @Override
    public String comparableRounds() {
        return COMPARABLE_ROUNDS;
    }

    @Override
    public TableRules tables() {
        return rooms;
    }

    /** More than any race lasts, and little enough for whoever leaves in the middle to find their prize soon. */
    @Override
    public Duration timeout() {
        return Duration.ofMinutes(2);
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        String mapId = tracks.readMap(input);
        int horse = tracks.readHorse(input, mapId);

        if (input.size() != 2) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        Set<Integer> all = IntStream.range(0, tracks.horses(mapId)).boxed().collect(Collectors.toSet());
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("map", mapId).put("horse", horse);
        tracks.run(mapId, all, data);

        return new GameStep(data, 0, null);
    }

    @Override
    public GameStep act(JsonNode data, int stakedChips, String action, ObjectNode input) {
        if (!action.equals(FINISH)) {
            throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        }

        if (!input.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return settle(data, stakedChips);
    }

    /** The race was already run: leaving before the end changes nothing. */
    @Override
    public GameStep expire(JsonNode data, int stakedChips) {
        return settle(data, stakedChips);
    }

    private GameStep settle(JsonNode data, int stakedChips) {
        boolean won = HorseRaceTracks.winner(data) == data.get("horse").asInt();

        return new GameStep(
            HorseRaceTracks.withoutPaths(data),
            0,
            won ? prize(stakedChips, data.get("horses").size()) : 0);
    }

    private Map<String, Object> describe(String mapId) {
        int horses = tracks.horses(mapId);

        return Map.of(
            "id", mapId,
            "horses", horses,
            "payoutMultiplier", BigDecimal.valueOf(payoutPercent(horses), 2));
    }

    private int prize(int entryChips, int horses) {
        return Math.toIntExact((long) entryChips * payoutPercent(horses) / 100);
    }

    /** What a win gives back, for everyone to have the same return whatever the number of horses. */
    private int payoutPercent(int horses) {
        return RETURN_PER_THOUSAND * horses / 10;
    }
}
