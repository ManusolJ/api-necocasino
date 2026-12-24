package com.necocasino.games;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Duration;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * The prize grows while a rocket climbs, and the player takes it if they jump before it blows up. Heights are the
 * multiplier in hundredths: 135 is ×1.35. Where it blows up is drawn as the round opens and stays hidden until it
 * settles.
 *
 * The browser says how high it is, and nobody checks the time: the chance of getting past any height is the return
 * divided by its multiplier, so saying another height gives back the same on average.
 */
@Component
public class MoonRocketRules implements GameRules {

    /** Where the rocket starts, and the lowest jump. */
    private static final int GROUND = 100;
    private static final int MIN_JUMP = 101;
    /** The moon, which nobody gets past. */
    private static final int MAX_HEIGHT = 5000;
    /** What a bet gives back on average, as a percentage of the entry. */
    private static final double RETURN = 97.5;
    /** Each second the height is multiplied by e to this. */
    private static final double GROWTH = 0.12;
    private static final double WAIT_SECONDS = 0.5;

    /**
     * No round. Whoever jumps lower wins more often, and a rocket that blows up doesn't say where they were going to jump,
     * so there is no fair way to tell which ones to compare.
     */
    private static final String COMPARABLE_ROUNDS = "$.outcome == \"none\"";

    private static final String JUMP = "jump";
    private static final String HEIGHT = "height";
    private static final String EXPLOSION = "explosion";
    private static final String OUTCOME = "outcome";

    private final RandomGenerator random;

    public MoonRocketRules(RandomGenerator random) {
        this.random = random;
    }

    @Override
    public String kind() {
        return "moon_rocket";
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of("growthPerSecond", GROWTH, "maxHeight", MAX_HEIGHT, "waitSeconds", WAIT_SECONDS);
    }

    /** Where it blows up stays out while the round is open, and also after it if it was going to reach the moon. */
    @Override
    public JsonNode view(JsonNode data) {
        boolean open = data.get(OUTCOME).isNull();
        int explosion = data.get(EXPLOSION).asInt();
        ObjectNode view = JsonNodeFactory.instance.objectNode();
        view.set(HEIGHT, data.get(HEIGHT));
        view.put(EXPLOSION, open || explosion > MAX_HEIGHT ? null : (Integer) explosion);
        view.set(OUTCOME, data.get(OUTCOME));

        return view;
    }

    @Override
    public String comparableRounds() {
        return COMPARABLE_ROUNDS;
    }

    /** Whoever leaves gets what they had, so there is no need to wait long for them. */
    @Override
    public Duration timeout() {
        return Duration.ofMinutes(2);
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        if (!input.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return new GameStep(toData(GROUND, drawExplosion(), null), 0, null);
    }

    /** The player is still in the rocket at that height, if it is still there. */
    @Override
    public GameStep keepUp(JsonNode data, int stakedChips, ObjectNode input) {
        int height = readHeight(input, data.get(HEIGHT).asInt());
        int explosion = data.get(EXPLOSION).asInt();

        return height >= explosion
            ? explode(explosion)
            : new GameStep(toData(height, explosion, null), 0, null);
    }

    @Override
    public GameStep act(JsonNode data, int stakedChips, String action, ObjectNode input) {
        if (!action.equals(JUMP)) {
            throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        }

        return jump(data, stakedChips, readHeight(input, Math.max(data.get(HEIGHT).asInt(), MIN_JUMP)));
    }

    /** Whoever leaves jumps where they were last known to be. From the ground, that gives the entry back. */
    @Override
    public GameStep expire(JsonNode data, int stakedChips) {
        return jump(data, stakedChips, data.get(HEIGHT).asInt());
    }

    private GameStep jump(JsonNode data, int stakedChips, int height) {
        int explosion = data.get(EXPLOSION).asInt();

        if (height >= explosion) {
            return explode(explosion);
        }

        return new GameStep(
            toData(height, explosion, height == MAX_HEIGHT ? "moon" : "jumped"),
            0,
            Math.toIntExact((long) stakedChips * height / 100));
    }

    private GameStep explode(int explosion) {
        return new GameStep(toData(explosion, explosion, "exploded"), 0, 0);
    }

    /** It gets past a height with a chance of RETURN divided by it. Past the moon they are all the same. */
    private int drawExplosion() {
        double drawn = Math.floor(RETURN / (1 - random.nextDouble())) + 1;

        return (int) Math.clamp(drawn, GROUND, MAX_HEIGHT + 1);
    }

    private int readHeight(ObjectNode input, int lowest) {
        JsonNode height = input.path(HEIGHT);

        if (input.size() != 1 || !height.isIntegralNumber() || !height.canConvertToInt()
            || height.asInt() < lowest || height.asInt() > MAX_HEIGHT) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return height.asInt();
    }

    private ObjectNode toData(int height, int explosion, String outcome) {
        return JsonNodeFactory.instance
            .objectNode()
            .put(HEIGHT, height)
            .put(EXPLOSION, explosion)
            .put(OUTCOME, outcome);
    }
}
