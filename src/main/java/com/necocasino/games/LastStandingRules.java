package com.necocasino.games;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

/**
 * Everyone picks a tile in secret, some tiles blow up, and the last one standing takes the pot. It is only between
 * players, who sit with whoever plays for the same entry. The ones left when nobody is standing, or on the only tile
 * left, split it.
 */
@Component
public class LastStandingRules implements GameRules, TableRules {

    private static final int COLUMNS = 4;
    private static final int ROWS = 4;
    private static final int MIN_PLAYERS = 2;
    private static final int MAX_PLAYERS = 8;
    private static final List<Integer> ENTRIES = List.of(100, 1000, 10_000);
    /** The tiles that blow up each turn. They leave one. */
    private static final List<Integer> BLASTS = List.of(4, 4, 3, 2, 1, 1);

    /** From the second player until the game starts, if the table doesn't fill up before. */
    private static final Duration START = Duration.ofSeconds(20);
    private static final Duration PICK = Duration.ofSeconds(15);
    /** What the game takes to show a turn, before anyone can pick for the next. */
    private static final Duration SHOW = Duration.ofSeconds(7);
    /** For a pick made at the last moment to arrive. The players aren't told. */
    private static final Duration GRACE = Duration.ofSeconds(2);

    private static final String PICK_TILE = "pick";

    private final RandomGenerator random;

    public LastStandingRules(RandomGenerator random) {
        this.random = random;
    }

    @Override
    public String kind() {
        return "last_standing";
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of(
            "minPlayers", MIN_PLAYERS,
            "maxPlayers", MAX_PLAYERS,
            "entries", ENTRIES,
            "columns", COLUMNS,
            "rows", ROWS,
            "blasts", BLASTS,
            "pickSeconds", PICK.toSeconds(),
            "waitSeconds", TablePot.WAIT_SECONDS);
    }

    @Override
    public JsonNode view(JsonNode data) {
        return data;
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        throw new IllegalStateException("The last one standing is always played at a table");
    }

    @Override
    public TableRules tables() {
        return this;
    }

    @Override
    public TableRequest readRequest(long entryChips, ObjectNode input) {
        if (!input.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        if (ENTRIES.stream().noneMatch(entry -> entry == entryChips)) {
            throw new ApiException(ErrorCode.ENTRY_OUT_OF_RANGE);
        }

        ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.set("tiles", toJson(IntStream.range(0, COLUMNS * ROWS).boxed().toList()));
        data.putArray("blown");
        data.put("turn", 0);
        data.putArray("winners");

        return new TableRequest.Open(data);
    }

    @Override
    public int maxPlayers(Table table) {
        return MAX_PLAYERS;
    }

    /** On a tile nobody is on. */
    @Override
    public ObjectNode newSeat(Table table) {
        List<Integer> free = readList(table, "tiles");
        table.seats().forEach(seat -> free.remove((Integer) tileOf(seat)));

        return newSeat(free.get(random.nextInt(free.size())), 0);
    }

    @Override
    public Table afterSeatsChange(Table table, Instant now) {
        int players = table.seats().size();

        if (players == MAX_PLAYERS) {
            return start(table, now);
        }

        if (players < MIN_PLAYERS) {
            return table.withDueAt(null);
        }

        return table.dueAt() == null ? table.withDueAt(now.plus(START)) : table;
    }

    @Override
    public Table afterDue(Table table, Instant now) {
        return table.started() ? playTurn(table, now) : start(table, now);
    }

    @Override
    public TableStep act(Table table, int seat, String action, ObjectNode input, Instant now) {
        if (!action.equals(PICK_TILE) || !table.started()) {
            throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        }

        int turn = readInt(input, "turn");
        int tile = readInt(input, "tile");
        int played = turnsOf(table);

        if (input.size() != 2 || turn > played || turn == played && !readList(table, "tiles").contains(tile)) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        // Too late for that turn, or already picked: nothing changes.
        if (turn < played || hasPicked(table.seats().get(seat))) {
            return new TableStep(table, 0);
        }

        List<Seat> seats = new ArrayList<>(table.seats());
        seats.set(seat, seats.get(seat).with(seats.get(seat).data().deepCopy().put("pick", tile)));
        Table picked = table.withSeats(seats);
        boolean everyone = seats.stream().allMatch(other -> fellOn(other) > 0 || hasPicked(other));

        return new TableStep(everyone ? playTurn(picked, now) : picked, 0);
    }

    /** The pot between the winners; nothing for the ones who fell, who needn't wait for the end. */
    @Override
    public Integer prize(Table table, int seat) {
        List<Integer> winners = readList(table, "winners");

        if (winners.contains(seat)) {
            return pot(table) / winners.size();
        }

        return winners.isEmpty() && fellOn(table.seats().get(seat)) == 0 ? null : 0;
    }

    /** Nobody's pick is here but the player's own. The others only show whether they have picked. */
    @Override
    public JsonNode view(Table table, int seat, Instant now) {
        String phase = phase(table, seat);
        ObjectNode view = JsonNodeFactory.instance.objectNode().put("phase", phase);
        ArrayNode players = view.putArray("players");

        for (Seat other : table.seats()) {
            players
                .addObject()
                .put("name", other.name())
                .put("tile", tileOf(other))
                .put("fellOn", fellOn(other))
                .put("hasPicked", hasPicked(other));
        }

        view.put("you", seat < 0 ? null : seat);
        view.set(
            "yourPick",
            seat < 0 ? JsonNodeFactory.instance.nullNode() : table.seats().get(seat).data().get("pick"));
        view.set("tiles", table.data().get("tiles"));
        view.set("blown", table.data().get("blown"));
        view.set("turn", table.data().get("turn"));
        view.put("secondsLeft", phase.equals("over") || phase.equals("left") ? null : secondsLeft(table, now));
        view.put("potChips", pot(table));
        view.set("winners", table.data().get("winners"));

        return view;
    }

    /** A minute is enough to go on without whoever left. Before the start it is much less, or they would play too. */
    @Override
    public Duration patience(Table table) {
        return Duration.ofSeconds(table.started() ? 60 : 15);
    }

    private String phase(Table table, int seat) {
        if (seat < 0) {
            return "left";
        }

        if (!table.started()) {
            return "waiting";
        }

        return prize(table, seat) == null ? "picking" : "over";
    }

    private Double secondsLeft(Table table, Instant now) {
        if (table.dueAt() == null) {
            return null;
        }

        Instant until = table.started() ? table.dueAt().minus(GRACE) : table.dueAt();

        return Math.max(Duration.between(now, until).toMillis(), 0) / 1000.0;
    }

    private Table start(Table table, Instant now) {
        return table.start(table.data(), now.plus(PICK).plus(GRACE));
    }

    /** The tiles that blow up are drawn without looking at the picks. Whoever hasn't picked stays where she is. */
    private Table playTurn(Table table, Instant now) {
        int turn = turnsOf(table) + 1;
        List<Integer> tiles = readList(table, "tiles");
        Collections.shuffle(tiles, random);
        List<Integer> blown = List.copyOf(tiles.subList(0, BLASTS.get(turn - 1)));
        List<Integer> left = tiles.stream().filter(tile -> !blown.contains(tile)).sorted().toList();

        List<Seat> seats = new ArrayList<>();

        for (Seat seat : table.seats()) {
            int tile = hasPicked(seat) ? seat.data().get("pick").asInt() : tileOf(seat);
            boolean falls = fellOn(seat) == 0 && blown.contains(tile);
            seats.add(seat.with(newSeat(tile, falls ? turn : fellOn(seat))));
        }

        List<Integer> standing = findSeats(seats, fellOn -> fellOn == 0);
        boolean over = standing.size() <= 1 || left.size() == 1;
        List<Integer> last = standing.isEmpty() ? findSeats(seats, fellOn -> fellOn == turn) : standing;

        ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.set("tiles", toJson(left));
        data.set("blown", toJson(blown));
        data.put("turn", turn);
        data.set("winners", toJson(over ? last : List.of()));

        return table
            .withSeats(seats)
            .start(data, over ? null : now.plus(PICK).plus(SHOW).plus(GRACE));
    }

    private int pot(Table table) {
        return TablePot.of(table.entryChips(), table.seats().size());
    }

    private ObjectNode newSeat(int tile, int fellOn) {
        return JsonNodeFactory.instance.objectNode().put("tile", tile).put("fellOn", fellOn).putNull("pick");
    }

    private int turnsOf(Table table) {
        return table.data().get("turn").asInt();
    }

    private int tileOf(Seat seat) {
        return seat.data().get("tile").asInt();
    }

    private int fellOn(Seat seat) {
        return seat.data().get("fellOn").asInt();
    }

    private boolean hasPicked(Seat seat) {
        return !seat.data().get("pick").isNull();
    }

    private List<Integer> findSeats(List<Seat> seats, IntPredicate fellOn) {
        return IntStream.range(0, seats.size()).filter(i -> fellOn.test(fellOn(seats.get(i)))).boxed().toList();
    }

    private int readInt(ObjectNode input, String name) {
        JsonNode value = input.path(name);

        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.asInt() < 0) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return value.asInt();
    }

    private List<Integer> readList(Table table, String name) {
        List<Integer> numbers = new ArrayList<>();
        table.data().get(name).forEach(number -> numbers.add(number.asInt()));

        return numbers;
    }

    private ArrayNode toJson(List<Integer> numbers) {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        numbers.forEach(array::add);

        return array;
    }
}
