package com.necocasino.games;

import org.springframework.stereotype.Component;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

/**
 * Bet on the horse who gets to the goal first. The race is run as the round opens, and the round stays open while the
 * player watches it, so that the chips come after the finish.
 */
@Component
public class HorseRaceRules implements GameRules {

    /** Every file here is a map, named after its id. */
    private static final String MAPS = "classpath:horse-race/*.json";
    private static final int RETURN_PER_THOUSAND = 975;

    /** The races with the most horses: the player picks the map, and with fewer it is easier to win. */
    private static final String COMPARABLE_ROUNDS = "$.horses.size() == 6";

    private static final String FINISH = "finish";

    private final RandomGenerator random;
    private final Map<String, HorseRaceMap> maps;

    public HorseRaceRules(RandomGenerator random, JsonMapper jsonMapper) {
        this.random = random;
        this.maps = readMaps(jsonMapper);
    }

    @Override
    public String kind() {
        return "horse_race";
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of("maps", maps.entrySet().stream().map(map -> describe(map.getKey(), map.getValue())).toList());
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

    /** More than any race lasts, and little enough for whoever leaves in the middle to find their prize soon. */
    @Override
    public Duration timeout() {
        return Duration.ofMinutes(2);
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        String mapId = input.path("map").asString("");
        HorseRaceMap map = maps.get(mapId);

        if (input.size() != 2 || map == null) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.put("map", mapId);
        data.put("horse", readHorse(input, map));
        data.set("horses", drawStarts(map));
        data.set("race", toJson(new HorseRaceSimulator(map, random).run()));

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

    /** Pays the bet, and forgets the way each horse went: it is most of the round, and nobody will see it again. */
    private GameStep settle(JsonNode data, int stakedChips) {
        JsonNode horses = data.get("horses");
        int winner = horses.get(data.get("race").get("winner").asInt()).asInt();
        boolean won = winner == data.get("horse").asInt();

        ObjectNode settled = (ObjectNode) data.deepCopy();
        ((ObjectNode) settled.get("race")).putArray("paths");

        return new GameStep(settled, 0, won ? prize(stakedChips, horses.size()) : 0);
    }

    private Map<String, Object> describe(String id, HorseRaceMap map) {
        int horses = map.starts().size();

        return Map.of(
            "id", id,
            "horses", horses,
            "payoutMultiplier", BigDecimal.valueOf(payoutPercent(horses), 2));
    }

    private int readHorse(ObjectNode input, HorseRaceMap map) {
        JsonNode horse = input.path("horse");

        if (!horse.isIntegralNumber() || !horse.canConvertToInt()
            || horse.asInt() < 0 || horse.asInt() >= map.starts().size()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return horse.asInt();
    }

    /** Which horse has each start. Some win more than others: drawing them is what makes every horse as good. */
    private ArrayNode drawStarts(HorseRaceMap map) {
        List<Integer> horses = new ArrayList<>(IntStream.range(0, map.starts().size()).boxed().toList());
        Collections.shuffle(horses, random);

        ArrayNode drawn = JsonNodeFactory.instance.arrayNode();
        horses.forEach(drawn::add);

        return drawn;
    }

    private ObjectNode toJson(HorseRace race) {
        ObjectNode json = JsonNodeFactory.instance.objectNode();
        json.put("winner", race.winner());
        json.put("distance", race.distance());
        ArrayNode paths = json.putArray("paths");

        for (List<HorseRace.Turn> path : race.paths()) {
            ArrayNode turns = paths.addArray();
            path.forEach(turn -> turns.addArray().add(turn.distance()).add(turn.x()).add(turn.y()));
        }

        return json;
    }

    private int prize(int entryChips, int horses) {
        return Math.toIntExact((long) entryChips * payoutPercent(horses) / 100);
    }

    /** What a win gives back, for everyone to have the same return whatever the number of horses. */
    private int payoutPercent(int horses) {
        return RETURN_PER_THOUSAND * horses / 10;
    }

    private Map<String, HorseRaceMap> readMaps(JsonMapper jsonMapper) {
        Map<String, HorseRaceMap> read = new TreeMap<>();

        try {
            for (Resource file : new PathMatchingResourcePatternResolver().getResources(MAPS)) {
                try (InputStream json = file.getInputStream()) {
                    read.put(
                        file.getFilename().replace(".json", ""),
                        jsonMapper.readValue(json, HorseRaceMap.class));
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("The maps of the horse race couldn't be read", ex);
        }

        return read;
    }
}
