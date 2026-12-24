package com.necocasino.games;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The games that are only between players, where they all pick in secret and then the turn is played, until someone takes
 * the pot. They sit with whoever plays for the same entry. This looks after the seats, the clock and the money, and each
 * game says what a pick is and what happens with them. In the games repo, TableGame is the other half.
 */
abstract class TurnTableRules implements GameRules, TableRules {

    private static final List<Integer> ENTRIES = List.of(100, 1000, 10_000);

    /** From the moment there are enough players until the game starts, if the table doesn't fill up before. */
    private static final Duration START = Duration.ofSeconds(20);
    /** For a pick made at the last moment to arrive. The players aren't told. */
    private static final Duration GRACE = Duration.ofSeconds(2);

    private static final String PICK = "pick";

    private final int minPlayers;
    private final int maxPlayers;
    private final Duration pick;
    private final Duration show;

    /** To show a turn is what the game takes before anyone can pick for the next. */
    TurnTableRules(int minPlayers, int maxPlayers, Duration pick, Duration show) {
        this.minPlayers = minPlayers;
        this.maxPlayers = maxPlayers;
        this.pick = pick;
        this.show = show;
    }

    /** The rules only this game has. */
    abstract Map<String, Object> describeGame();

    /** What a table starts with, besides the turn and the winners. */
    abstract ObjectNode newTable();

    /** What a new player starts with, besides the pick. */
    abstract ObjectNode newPlayer(Table table);

    /** The input's name for a pick. */
    abstract String pickName();

    /** Whether the player can pick that now. */
    abstract boolean canPick(Table table, int seat, JsonNode value);

    /** Whether the player has lost and the others go on. */
    abstract boolean isOut(Seat seat);

    /** Plays the turn with everyone's picks, which are null for the ones who haven't made one. */
    abstract Turn play(Table table, int turn);

    /** Adds what everyone can see of the table, and of a player, to the view. */
    abstract void show(Table table, ObjectNode view);

    abstract void show(Seat seat, ObjectNode player);

    /** What a turn leaves: a state for each player, the table's own, and the winners once it is over. */
    record Turn(
        List<ObjectNode> players,
        ObjectNode table,
        List<Integer> winners
    ) {
    }

    @Override
    public final Map<String, Object> describe() {
        Map<String, Object> rules = new HashMap<>(describeGame());
        rules.put("minPlayers", minPlayers);
        rules.put("maxPlayers", maxPlayers);
        rules.put("pickSeconds", pick.toSeconds());
        rules.put("waitSeconds", TablePot.WAIT_SECONDS);

        return rules;
    }

    @Override
    public final List<Integer> entries() {
        return ENTRIES;
    }

    @Override
    public final JsonNode view(JsonNode data) {
        return data;
    }

    @Override
    public final GameStep open(int entryChips, ObjectNode input) {
        throw new IllegalStateException(kind() + " is always played at a table");
    }

    @Override
    public final TableRules tables() {
        return this;
    }

    @Override
    public final TableRequest readRequest(long entryChips, ObjectNode input) {
        if (!input.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        if (ENTRIES.stream().noneMatch(entry -> entry == entryChips)) {
            throw new ApiException(ErrorCode.ENTRY_OUT_OF_RANGE);
        }

        return new TableRequest.Open(withTurn(newTable(), 0, List.of()));
    }

    @Override
    public final int maxPlayers(Table table) {
        return maxPlayers;
    }

    @Override
    public final ObjectNode newSeat(Table table) {
        return newPlayer(table).putNull(PICK);
    }

    @Override
    public final Table afterSeatsChange(Table table, Instant now) {
        int players = table.seats().size();

        if (players == maxPlayers) {
            return start(table, now);
        }

        if (players < minPlayers) {
            return table.withDueAt(null);
        }

        return table.dueAt() == null ? table.withDueAt(now.plus(START)) : table;
    }

    @Override
    public final Table afterDue(Table table, Instant now) {
        return table.started() ? playTurn(table, now) : start(table, now);
    }

    @Override
    public final TableStep act(Table table, int seat, String action, ObjectNode input, Instant now) {
        if (!action.equals(PICK) || !table.started()) {
            throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        }

        JsonNode turn = input.path("turn");
        JsonNode value = input.path(pickName());
        int played = turnsOf(table);

        if (input.size() != 2 || !turn.isIntegralNumber() || !turn.canConvertToInt() || value.isMissingNode()
            || turn.asInt() < 0 || turn.asInt() > played
            || turn.asInt() == played && !canPick(table, seat, value)) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        // Too late for that turn, or already picked: nothing changes.
        if (turn.asInt() < played || hasPicked(table.seats().get(seat))) {
            return new TableStep(table, 0);
        }

        List<Seat> seats = new ArrayList<>(table.seats());
        ObjectNode picked = seats.get(seat).data().deepCopy();
        picked.set(PICK, value);
        seats.set(seat, seats.get(seat).with(picked));
        Table after = table.withSeats(seats);

        return new TableStep(
            seats.stream().allMatch(other -> isOut(other) || hasPicked(other)) ? playTurn(after, now) : after,
            0);
    }

    /** The pot between the winners; nothing for the ones who are out, who needn't wait for the end. */
    @Override
    public final Integer prize(Table table, int seat) {
        List<Integer> winners = readNumbers(table.data().get("winners"));

        if (winners.contains(seat)) {
            return pot(table) / winners.size();
        }

        return winners.isEmpty() && !isOut(table.seats().get(seat)) ? null : 0;
    }

    /** Nobody's pick is here but the player's own. The others only show whether they have picked. */
    @Override
    public final JsonNode view(Table table, int seat, Instant now) {
        String phase = phase(table, seat);
        boolean isPlaying = phase.equals("waiting") || phase.equals("picking");
        ObjectNode view = JsonNodeFactory.instance.objectNode().put("phase", phase);
        ArrayNode players = view.putArray("players");

        for (Seat other : table.seats()) {
            ObjectNode player = players.addObject().put("name", other.name());
            show(other, player);
            player.put("hasPicked", hasPicked(other));
        }

        view.put("you", seat < 0 ? null : seat);
        view.set("yourPick", seat < 0 ? view.nullNode() : table.seats().get(seat).data().get(PICK));
        show(table, view);
        view.set("turn", table.data().get("turn"));
        view.put("secondsLeft", isPlaying ? secondsLeft(table, now) : null);
        view.put("potChips", pot(table));
        view.set("winners", table.data().get("winners"));

        return view;
    }

    /** A minute is enough to go on without whoever left. Before the start it is much less, or they would play too. */
    @Override
    public final Duration patience(Table table) {
        return Duration.ofSeconds(table.started() ? 60 : 15);
    }

    static JsonNode pickOf(Seat seat) {
        return seat.data().get(PICK);
    }

    static boolean hasPicked(Seat seat) {
        return !pickOf(seat).isNull();
    }

    static List<Integer> readNumbers(JsonNode array) {
        List<Integer> numbers = new ArrayList<>();
        array.forEach(number -> numbers.add(number.asInt()));

        return numbers;
    }

    static ArrayNode toJson(List<Integer> numbers) {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        numbers.forEach(array::add);

        return array;
    }

    private Table start(Table table, Instant now) {
        return table.start(table.data(), now.plus(pick).plus(GRACE));
    }

    private Table playTurn(Table table, Instant now) {
        int turn = turnsOf(table) + 1;
        Turn played = play(table, turn);
        List<Seat> seats = IntStream
            .range(0, table.seats().size())
            .mapToObj(i -> table.seats().get(i).with(played.players().get(i).putNull(PICK)))
            .toList();
        Instant next = played.winners().isEmpty() ? now.plus(pick).plus(show).plus(GRACE) : null;

        return table.withSeats(seats).start(withTurn(played.table(), turn, played.winners()), next);
    }

    private ObjectNode withTurn(ObjectNode data, int turn, List<Integer> winners) {
        data.put("turn", turn);
        data.set("winners", toJson(winners));

        return data;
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

    private int turnsOf(Table table) {
        return table.data().get("turn").asInt();
    }

    private int pot(Table table) {
        return TablePot.of(table.entryChips(), table.seats().size());
    }
}
