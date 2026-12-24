package com.necocasino.tables;

import org.springframework.stereotype.Service;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.games.GameService;
import com.necocasino.games.GameStep;
import com.necocasino.games.Seat;
import com.necocasino.games.Table;
import com.necocasino.games.TableRequest;
import com.necocasino.games.TableRules;
import com.necocasino.games.TableStep;
import com.necocasino.identity.Player;
import com.necocasino.identity.PlayerRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * Seats players at tables and moves their games on. Every write already holds the player's lock and takes the table's
 * after it. It never touches anyone else's round or chips: each player finds out in their own request, or when their
 * round expires, so two of them can't wait for each other.
 */
@Service
public class TableService {

    /** Asks how things are, and changes nothing. */
    public static final String WAIT = "wait";

    private static final String LEAVE = "leave";
    private static final String FINISH = "finish";

    private static final int CODES = 100_000;
    private static final Duration ROOM_AGE = Duration.ofHours(1);

    private final RandomGenerator random;
    private final GameService gameService;
    private final TableRepository tableRepository;
    private final PlayerRepository playerRepository;

    public TableService(
        RandomGenerator random,
        GameService gameService,
        TableRepository tableRepository,
        PlayerRepository playerRepository) {
        this.random = random;
        this.gameService = gameService;
        this.tableRepository = tableRepository;
        this.playerRepository = playerRepository;
    }

    /** Gives the player a seat, at a new table if there is no other for them. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Table sit(String userId, String game, int entryChips, TableRequest request, Instant now) {
        tableRepository.lockSearch(game);

        Table table = switch (request) {
            case TableRequest.Open open -> findOpen(game, entryChips, now)
                .orElseGet(() -> tableRepository.insert(game, null, entryChips, open.data(), now));
            case TableRequest.NewRoom room ->
                tableRepository.insert(game, drawCode(game, now), entryChips, room.data(), now);
            case TableRequest.Room room -> findRoom(userId, game, room.code(), now);
        };

        TableRules rules = rulesOf(table);
        String name = playerRepository.findProfile(userId).map(Player::displayName).orElseThrow();
        Table seated = table.with(new Seat(userId, name, rules.newSeat(table)));

        return save(table, rules.afterSeatsChange(seated, now));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public SeatStep act(
        int tableId, String userId, int stakedChips, String action, ObjectNode input, Instant now) {
        Table table = hold(tableId, now);
        TableRules rules = rulesOf(table);
        int seat = table.seatOf(userId);
        GameStep missed = decide(table, seat, stakedChips, false, now);

        if (missed.prizeChips() != null) {
            return new SeatStep(table, missed);
        }

        switch (action) {
            case LEAVE -> {
                refuse(table.started(), ErrorCode.ACTION_NOT_ALLOWED);
                refuse(!input.isEmpty(), ErrorCode.INVALID_INPUT);
                Table left = save(table, rules.afterSeatsChange(table.without(Set.of(userId)), now));

                return new SeatStep(left, decide(left, -1, stakedChips, false, now));
            }
            case FINISH -> {
                refuse(rules.prize(table, seat) == null, ErrorCode.ACTION_NOT_ALLOWED);
                refuse(!input.isEmpty(), ErrorCode.INVALID_INPUT);

                return new SeatStep(table, decide(table, seat, stakedChips, true, now));
            }
            default -> {
                TableStep moved = rules.act(table, seat, action, input, now);
                Table after = save(table, moved.table());
                GameStep step = decide(after, after.seatOf(userId), stakedChips, false, now);

                return new SeatStep(
                    after,
                    new GameStep(step.data(), moved.chargeChips(), step.prizeChips(), step.refund()));
            }
        }
    }

    /** Brings the table up to date. Someone who has gone won't say `finish`, so what they won is theirs already. */
    @Transactional(propagation = Propagation.MANDATORY)
    public SeatStep catchUp(int tableId, String userId, int stakedChips, boolean gone, Instant now) {
        Table table = hold(tableId, now);

        return new SeatStep(table, decide(table, table.seatOf(userId), stakedChips, gone, now));
    }

    public Table find(int tableId) {
        return tableRepository.find(tableId);
    }

    /** Whether nothing has to be written for that player to see the table as it is now. */
    public boolean isUpToDate(Table table, String userId, Instant now) {
        return !table.isDue(now) && decide(table, table.seatOf(userId), 0, false, now).prizeChips() == null;
    }

    public JsonNode view(Table table, String userId, Instant now) {
        return rulesOf(table).view(table, table.seatOf(userId), now);
    }

    public Duration patience(Table table) {
        return rulesOf(table).patience(table);
    }

    /** What sitting at that table has cost. */
    public int seatChips(Table table) {
        return rulesOf(table).seatChips(table);
    }

    @Scheduled(cron = "0 30 * * * *")
    public void prune() {
        tableRepository.pruneOlderThanADay();
    }

    /** Holds the table, without the players who have gone and with everything that was due. */
    private Table hold(int tableId, Instant now) {
        Table table = tableRepository.lock(tableId);
        TableRules rules = rulesOf(table);
        Table present = table;

        if (!table.started()) {
            Table without = table.without(tableRepository.findAbsent(tableId, now));
            present = without.equals(table) ? table : rules.afterSeatsChange(without, now);
        }

        return save(table, present.isDue(now) ? rules.afterDue(present, now) : present);
    }

    /** What the table means for the round of the player in that seat. Whoever isn't there any more gets it back. */
    private GameStep decide(Table table, int seat, int stakedChips, boolean gone, Instant now) {
        TableRules rules = rulesOf(table);

        if (seat < 0) {
            return new GameStep(rules.view(table, seat, now), 0, stakedChips, true);
        }

        Integer prize = rules.prize(table, seat);

        return prize == null || rules.waitsToBeSeen() && !gone
            ? new GameStep(JsonNodeFactory.instance.objectNode(), 0, null)
            : new GameStep(rules.lastView(table, seat, now), 0, prize);
    }

    private Optional<Table> findOpen(String game, int entryChips, Instant now) {
        for (int id : tableRepository.findWaiting(game, entryChips)) {
            Table table = hold(id, now);

            if (!table.started() && table.seats().size() < rulesOf(table).maxPlayers(table)) {
                return Optional.of(table);
            }
        }

        return Optional.empty();
    }

    /** The room that is waiting, or one like the last if the player was in it. */
    private Table findRoom(String userId, String game, String code, Instant now) {
        Table last = tableRepository
            .findRoom(game, code, now, ROOM_AGE)
            .orElseThrow(() -> new ApiException(ErrorCode.ROOM_NOT_FOUND));

        if (last.started()) {
            refuse(last.seatOf(userId) < 0, ErrorCode.ROOM_NOT_FOUND);

            return tableRepository.insert(game, code, last.entryChips(), rulesOf(last).again(last), now);
        }

        Table room = hold(last.id(), now);
        refuse(room.started(), ErrorCode.ROOM_NOT_FOUND);
        refuse(room.seats().size() >= rulesOf(room).maxPlayers(room), ErrorCode.ROOM_FULL);

        return room;
    }

    private String drawCode(String game, Instant now) {
        String code;

        do {
            code = "%05d".formatted(random.nextInt(CODES));
        } while (tableRepository.findRoom(game, code, now, ROOM_AGE).isPresent());

        return code;
    }

    private Table save(Table before, Table after) {
        if (!after.equals(before)) {
            tableRepository.update(after);
        }

        return after;
    }

    private TableRules rulesOf(Table table) {
        return gameService.rulesOf(table.game()).tables();
    }

    private void refuse(boolean refused, ErrorCode errorCode) {
        if (refused) {
            throw new ApiException(errorCode);
        }
    }
}
