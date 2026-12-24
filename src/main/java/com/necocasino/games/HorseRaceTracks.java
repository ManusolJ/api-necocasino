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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

/** The maps of the horse race, and the races on them. */
@Component
class HorseRaceTracks {

    /** Every file here is a map, named after its id. */
    private static final String FILES = "classpath:horse-race/*.json";

    private final RandomGenerator random;
    private final Map<String, HorseRaceMap> maps;

    HorseRaceTracks(RandomGenerator random, JsonMapper jsonMapper) {
        this.random = random;
        this.maps = readMaps(jsonMapper);
    }

    List<String> ids() {
        return List.copyOf(maps.keySet());
    }

    int horses(String mapId) {
        return maps.get(mapId).starts().size();
    }

    String readMap(ObjectNode input) {
        String mapId = input.path("map").asString("");

        if (!maps.containsKey(mapId)) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return mapId;
    }

    int readHorse(ObjectNode input, String mapId) {
        JsonNode horse = input.path("horse");

        if (!horse.isIntegralNumber() || !horse.canConvertToInt()
            || horse.asInt() < 0 || horse.asInt() >= horses(mapId)) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return horse.asInt();
    }

    /**
     * Runs a race that the horse of one of those bets wins, and adds it to the data. Every bet is as good: the more there
     * are on a horse, the more she wins. Some starts win more than others, so the winner is drawn apart, and changes places
     * with the one who got to the goal.
     */
    void run(String mapId, List<Integer> bets, ObjectNode data) {
        List<Integer> horses = new ArrayList<>(IntStream.range(0, horses(mapId)).boxed().toList());
        Collections.shuffle(horses, random);

        HorseRace race =
            new HorseRaceSimulator(maps.get(mapId), random).run(start -> bets.contains(horses.get(start)));
        int winner = bets.get(random.nextInt(bets.size()));
        Collections.swap(horses, race.winner(), horses.indexOf(winner));

        ArrayNode drawn = data.putArray("horses");
        horses.forEach(drawn::add);
        data.set("race", toJson(race));
    }

    static int winner(JsonNode data) {
        return data.get("horses").get(data.get("race").get("winner").asInt()).asInt();
    }

    /** The data without the way each horse went: it is most of it, and nobody will see it again. */
    static ObjectNode withoutPaths(JsonNode data) {
        ObjectNode brief = (ObjectNode) data.deepCopy();
        ((ObjectNode) brief.get("race")).putArray("paths");

        return brief;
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

    private Map<String, HorseRaceMap> readMaps(JsonMapper jsonMapper) {
        Map<String, HorseRaceMap> read = new TreeMap<>();

        try {
            for (Resource file : new PathMatchingResourcePatternResolver().getResources(FILES)) {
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
