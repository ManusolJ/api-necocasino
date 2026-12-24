package com.necocasino.games;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

/**
 * Everyone picks a tile, some tiles blow up for good, and whoever is on them falls. The last one standing wins. The ones
 * who fall last if nobody is left, or the ones on the only tile left, split the pot.
 */
@Component
public class LastStandingRules extends TurnTableRules {

    private static final int COLUMNS = 4;
    private static final int ROWS = 4;
    /** The tiles that blow up each turn. They leave one. */
    private static final List<Integer> BLASTS = List.of(4, 4, 3, 2, 1, 1);

    private static final String TILE = "tile";
    private static final String FELL_ON = "fellOn";

    private final RandomGenerator random;

    public LastStandingRules(RandomGenerator random) {
        super(2, 8, Duration.ofSeconds(15), Duration.ofSeconds(7));
        this.random = random;
    }

    @Override
    public String kind() {
        return "last_standing";
    }

    @Override
    Map<String, Object> describeGame() {
        return Map.of("columns", COLUMNS, "rows", ROWS, "blasts", BLASTS);
    }

    @Override
    ObjectNode newTable() {
        return tiles(IntStream.range(0, COLUMNS * ROWS).boxed().toList(), List.of());
    }

    /** On a tile nobody is on. */
    @Override
    ObjectNode newPlayer(Table table) {
        List<Integer> free = tilesOf(table);
        table.seats().forEach(seat -> free.remove((Integer) tileOf(seat)));

        return player(free.get(random.nextInt(free.size())), 0);
    }

    @Override
    String pickName() {
        return TILE;
    }

    @Override
    boolean canPick(Table table, int seat, JsonNode tile) {
        return tile.isIntegralNumber() && tile.canConvertToInt() && tilesOf(table).contains(tile.asInt());
    }

    @Override
    boolean isOut(Seat seat) {
        return fellOn(seat) > 0;
    }

    /** The tiles that blow up are drawn without looking at the picks. Whoever hasn't picked stays where she is. */
    @Override
    Turn play(Table table, int turn) {
        List<Integer> tiles = tilesOf(table);
        Collections.shuffle(tiles, random);
        List<Integer> blown = List.copyOf(tiles.subList(0, BLASTS.get(turn - 1)));
        List<Integer> left = tiles.stream().filter(tile -> !blown.contains(tile)).sorted().toList();

        List<ObjectNode> players = new ArrayList<>();
        List<Integer> standing = new ArrayList<>();
        List<Integer> fallen = new ArrayList<>();

        for (int i = 0; i < table.seats().size(); i++) {
            Seat seat = table.seats().get(i);
            int tile = hasPicked(seat) ? pickOf(seat).asInt() : tileOf(seat);
            boolean falls = !isOut(seat) && blown.contains(tile);

            if (falls) {
                fallen.add(i);
            } else if (!isOut(seat)) {
                standing.add(i);
            }

            players.add(player(tile, falls ? turn : fellOn(seat)));
        }

        boolean over = standing.size() <= 1 || left.size() == 1;
        List<Integer> last = standing.isEmpty() ? fallen : standing;

        return new Turn(players, tiles(left, blown), over ? last : List.of());
    }

    @Override
    void show(Table table, ObjectNode view) {
        view.set("tiles", table.data().get("tiles"));
        view.set("blown", table.data().get("blown"));
    }

    @Override
    void show(Seat seat, ObjectNode player) {
        player.put(TILE, tileOf(seat)).put(FELL_ON, fellOn(seat));
    }

    private ObjectNode tiles(List<Integer> left, List<Integer> blown) {
        ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.set("tiles", toJson(left));
        data.set("blown", toJson(blown));

        return data;
    }

    private ObjectNode player(int tile, int fellOn) {
        return JsonNodeFactory.instance.objectNode().put(TILE, tile).put(FELL_ON, fellOn);
    }

    private List<Integer> tilesOf(Table table) {
        return readNumbers(table.data().get("tiles"));
    }

    private int tileOf(Seat seat) {
        return seat.data().get(TILE).asInt();
    }

    private int fellOn(Seat seat) {
        return seat.data().get(FELL_ON).asInt();
    }
}
