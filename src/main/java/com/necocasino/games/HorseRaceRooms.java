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
import java.util.List;
import java.util.Map;

/**
 * The horse race between friends, in a room with a code. Coming in is free: each one pays when they bet, all of them the
 * same, and whoever backed the winner splits it. Each bet is as likely to win, so sharing a horse is as good as being
 * alone on one. The first one there is the host, who says when it starts.
 */
@Component
class HorseRaceRooms implements TableRules {

    /** Friends can use a race to pass chips on, so there is less to pass than in a race against the house. */
    private static final int MAX_ENTRY_CHIPS = 10_000;
    /** With one, nobody could lose. */
    private static final int MIN_BACKED = 2;

    private static final String NEW = "new";
    private static final String BET = "bet";
    private static final String START = "start";

    private final HorseRaceTracks tracks;

    HorseRaceRooms(HorseRaceTracks tracks) {
        this.tracks = tracks;
    }

    Map<String, Object> describe() {
        return Map.of("maxEntryChips", MAX_ENTRY_CHIPS, "waitSeconds", TablePot.WAIT_SECONDS);
    }

    @Override
    public TableRequest readRequest(long entryChips, ObjectNode input) {
        if (!input.has("room")) {
            return null;
        }

        String room = input.get("room").asString("");
        boolean isNew = room.equals(NEW);

        if (input.size() != (isNew ? 2 : 1) || !isNew && !room.matches("[0-9]{5}")) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        if (isNew ? entryChips > MAX_ENTRY_CHIPS : entryChips != 0) {
            throw new ApiException(ErrorCode.ENTRY_OUT_OF_RANGE);
        }

        return isNew ? new TableRequest.NewRoom(newRoom(tracks.readMap(input))) : new TableRequest.Room(room);
    }

    @Override
    public int maxPlayers(Table table) {
        return tracks.horses(mapOf(table));
    }

    @Override
    public int seatChips(Table table) {
        return 0;
    }

    @Override
    public ObjectNode newSeat(Table table) {
        return JsonNodeFactory.instance.objectNode().putNull("horse");
    }

    @Override
    public ObjectNode again(Table table) {
        return newRoom(mapOf(table));
    }

    /** Only the host starts it. */
    @Override
    public Table afterSeatsChange(Table table, Instant now) {
        return table;
    }

    @Override
    public TableStep act(Table table, int seat, String action, ObjectNode input, Instant now) {
        if (table.started()) {
            throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        }

        return switch (action) {
            case BET -> bet(table, seat, input);
            case START -> new TableStep(start(table, seat, input), 0);
            default -> throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        };
    }

    @Override
    public Integer prize(Table table, int seat) {
        if (!table.started()) {
            return null;
        }

        int winner = HorseRaceTracks.winner(table.data());
        long winners = table.seats().stream().filter(other -> horseOf(other).asInt() == winner).count();

        return horseOf(table.seats().get(seat)).asInt() == winner ? Math.toIntExact(pot(table) / winners) : 0;
    }

    @Override
    public boolean waitsToBeSeen() {
        return true;
    }

    @Override
    public JsonNode view(Table table, int seat, Instant now) {
        return view(table, seat, seat < 0 ? "left" : table.started() ? "racing" : "waiting", table.data());
    }

    @Override
    public JsonNode lastView(Table table, int seat, Instant now) {
        return view(table, seat, "over", HorseRaceTracks.withoutPaths(table.data()));
    }

    /** Before the start it is long, because passing on the code means leaving the page, and a hidden one can't ask. */
    @Override
    public Duration patience(Table table) {
        return Duration.ofMinutes(table.started() ? 2 : 5);
    }

    private TableStep bet(Table table, int seat, ObjectNode input) {
        int horse = tracks.readHorse(input, mapOf(table));

        if (input.size() != 1) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        List<Seat> seats = new ArrayList<>(table.seats());
        boolean isFirst = !hasBet(seats.get(seat));
        seats.set(seat, seats.get(seat).with(JsonNodeFactory.instance.objectNode().put("horse", horse)));

        return new TableStep(table.withSeats(seats), isFirst ? table.entryChips() : 0);
    }

    /** Whoever hasn't bet loses the seat, or one of them could stop the others from ever starting. */
    private Table start(Table table, int seat, ObjectNode input) {
        List<Seat> runners = table.seats().stream().filter(this::hasBet).toList();
        List<Integer> bets = runners.stream().map(runner -> horseOf(runner).asInt()).toList();

        if (seat != 0 || bets.stream().distinct().count() < MIN_BACKED) {
            throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        }

        if (!input.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        ObjectNode data = table.data().deepCopy();
        tracks.run(mapOf(table), bets, data);

        return table.withSeats(runners).start(data, null);
    }

    private JsonNode view(Table table, int seat, String phase, ObjectNode data) {
        ObjectNode view = JsonNodeFactory.instance.objectNode();
        view.put("phase", phase);
        view.put("code", table.code());
        view.put("map", mapOf(table));
        view.put("entryChips", table.entryChips());
        view.put("potChips", pot(table));
        ArrayNode players = view.putArray("players");
        table.seats().forEach(
            other -> players.addObject().put("name", other.name()).set("horse", horseOf(other)));
        view.put("you", seat < 0 ? null : seat);

        // Someone left out has nothing to see.
        boolean hasRace = seat >= 0 && table.started();
        view.set("horses", hasRace ? data.get("horses") : JsonNodeFactory.instance.nullNode());
        view.set("race", hasRace ? data.get("race") : JsonNodeFactory.instance.nullNode());

        return view;
    }

    private ObjectNode newRoom(String mapId) {
        return JsonNodeFactory.instance.objectNode().put("map", mapId);
    }

    private String mapOf(Table table) {
        return table.data().get("map").asString();
    }

    private int pot(Table table) {
        return TablePot.of(table.entryChips(), (int) table.seats().stream().filter(this::hasBet).count());
    }

    private boolean hasBet(Seat seat) {
        return !horseOf(seat).isNull();
    }

    private JsonNode horseOf(Seat seat) {
        return seat.data().get("horse");
    }
}
