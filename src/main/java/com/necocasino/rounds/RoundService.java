package com.necocasino.rounds;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.games.Game;
import com.necocasino.games.GameRules;
import com.necocasino.games.GameService;
import com.necocasino.games.GameStep;
import com.necocasino.games.Table;
import com.necocasino.games.TableRequest;
import com.necocasino.history.LedgerKind;
import com.necocasino.history.LedgerRepository;
import com.necocasino.idempotency.IdempotencyService;
import com.necocasino.tables.SeatStep;
import com.necocasino.tables.TableService;
import com.necocasino.wallet.ChipRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

/**
 * Plays every game's rounds: the game decides, this moves the chips and saves the state. Each write is one transaction
 * holding the player's lock, so nothing else can touch the round or the balance meanwhile.
 */
@Service
public class RoundService {

    private final Clock clock;
    private final GameService gameService;
    private final ChipRepository chipRepository;
    private final RoundRepository roundRepository;
    private final LedgerRepository ledgerRepository;
    private final TableService tableService;
    private final IdempotencyService idempotencyService;

    public RoundService(
        Clock clock,
        GameService gameService,
        ChipRepository chipRepository,
        RoundRepository roundRepository,
        LedgerRepository ledgerRepository,
        TableService tableService,
        IdempotencyService idempotencyService) {
        this.clock = clock;
        this.gameService = gameService;
        this.chipRepository = chipRepository;
        this.roundRepository = roundRepository;
        this.ledgerRepository = ledgerRepository;
        this.tableService = tableService;
        this.idempotencyService = idempotencyService;
    }

    /** Charges the entry and starts a round, which some games settle at once. */
    @Transactional
    public RoundResponse open(String userId, UUID key, String kind, long entryChips, ObjectNode input) {
        String request = "open:" + kind + ":" + entryChips + ":" + input;

        chipRepository.lock(userId);

        return idempotencyService.once(userId, key, request, RoundResponse.class, () -> {
            Game game = gameService.get(userId, kind);

            if (roundRepository.findOpen(userId, kind).isPresent()) {
                throw new ApiException(ErrorCode.ROUND_ALREADY_OPEN);
            }

            GameRules rules = gameService.rulesOf(kind);
            TableRequest seat = rules.tables() == null ? null : rules.tables().readRequest(entryChips, input);

            if (!(seat instanceof TableRequest.Room) && !game.allowsEntry(entryChips)) {
                throw new ApiException(ErrorCode.ENTRY_OUT_OF_RANGE);
            }

            int entry = (int) entryChips;
            Instant now = now();

            if (seat != null) {
                return sit(userId, kind, entry, seat, now);
            }

            GameStep step = rules.open(entry, input);
            Round round = roundRepository.insert(userId, kind, null, entry, step, now, rules.timeout());

            return moveChips(round, null, round.stakedChips(), now);
        });
    }

    /** Applies the player's move to their round. */
    @Transactional
    public RoundResponse act(String userId, UUID key, int roundId, int seq, String action, ObjectNode input) {
        String request = "act:" + roundId + ":" + seq + ":" + action + ":" + input;

        chipRepository.lock(userId);

        return idempotencyService.once(userId, key, request, RoundResponse.class, () -> {
            Round round = find(userId, roundId);
            Instant now = now();

            if (!round.isOpen()) {
                throw new RoundConflictException(ErrorCode.ROUND_SETTLED, toCasinoRound(round, null, now));
            }

            if (round.seq() != seq) {
                Table table = round.isAtTable() ? tableService.find(round.tableId()) : null;
                throw new RoundConflictException(ErrorCode.ROUND_OUT_OF_SYNC, toCasinoRound(round, table, now));
            }

            if (round.isAtTable()) {
                SeatStep moved =
                    tableService.act(round.tableId(), userId, round.stakedChips(), action, input, now);
                Round played = round.afterAction(moved.step(), now, tableService.patience(moved.table()));

                return record(played, moved.table(), seq, action, input, moved.step().chargeChips(), now);
            }

            GameRules rules = gameService.rulesOf(round.game());
            GameStep step = rules.act(round.data(), round.stakedChips(), action, input);
            Round played = round.afterAction(step, now, rules.timeout());

            return record(played, null, seq, action, input, step.chargeChips(), now);
        });
    }

    /** The round as it is, if nothing has to be written for it: the answer to nearly every `wait` at a table. */
    @Transactional(readOnly = true)
    public Optional<RoundResponse> glance(String userId, int roundId, ObjectNode input) {
        Round round = find(userId, roundId);

        if (!round.isOpen()) {
            return Optional.of(respond(round, null, now()));
        }

        if (!round.isAtTable()) {
            return Optional.empty();
        }

        if (!input.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        Instant now = now();
        Table table = tableService.find(round.tableId());
        boolean hasTime = round.expiresAt().isAfter(now.plus(tableService.patience(table).dividedBy(2)));

        return hasTime && tableService.isUpToDate(table, userId, now)
            ? Optional.of(respond(round, table, now))
            : Optional.empty();
    }

    /** Moves the round on, or its table, which can settle it, and gives the player more time. */
    @Transactional
    public RoundResponse catchUp(String userId, int roundId, ObjectNode input) {
        chipRepository.lock(userId);

        Round round = find(userId, roundId);
        Instant now = now();

        if (!round.isOpen()) {
            return respond(round, null, now);
        }

        if (round.isAtTable()) {
            return catchUp(round, false, now);
        }

        GameRules rules = gameService.rulesOf(round.game());
        GameStep step = rules.keepUp(round.data(), round.stakedChips(), input);
        Round after = round.afterCatchingUp(step, now, rules.timeout());

        roundRepository.update(after);

        return moveChips(after, null, step.chargeChips(), now);
    }

    /** Ends a round the player left, unless they came back to it or it was settled meanwhile. */
    @Transactional
    public void expire(String userId, int roundId) {
        chipRepository.lock(userId);

        Instant now = now();
        Optional<Round> expired = roundRepository.find(userId, roundId).filter(round -> round.isExpired(now));

        if (expired.isEmpty()) {
            return;
        }

        Round round = expired.get();

        if (round.isAtTable()) {
            catchUp(round, true, now);
            return;
        }

        GameStep step = gameService.rulesOf(round.game()).expire(round.data(), round.stakedChips());
        Round settled = round.afterExpiring(step, now);

        roundRepository.update(settled);
        moveChips(settled, null, step.chargeChips(), now);
    }

    /** The round the player has open in that game, once its table is up to date. */
    @Transactional
    public OpenRound findOpen(String userId, String kind) {
        gameService.get(userId, kind);

        Optional<Round> open = roundRepository.findOpen(userId, kind);

        if (open.isEmpty() || !open.get().isAtTable()) {
            return new OpenRound(open.map(round -> toCasinoRound(round, null, now())).orElse(null));
        }

        chipRepository.lock(userId);

        Round found = find(userId, open.get().id());
        Instant now = now();
        CasinoRound round = (found.isOpen() ? catchUp(found, false, now) : respond(found, null, now)).round();

        return new OpenRound(round.state().equals(Round.OPEN) ? round : null);
    }

    /** Opens the player's round at a table. Its entry may be charged later. */
    private RoundResponse sit(String userId, String kind, int entryChips, TableRequest request, Instant now) {
        Table table = tableService.sit(userId, kind, entryChips, request, now);
        GameStep step = new GameStep(JsonNodeFactory.instance.objectNode(), 0, null);
        Round round = roundRepository.insert(
            userId,
            kind,
            table.id(),
            tableService.seatChips(table),
            step,
            now,
            tableService.patience(table));

        return moveChips(round, table, round.stakedChips(), now);
    }

    private RoundResponse catchUp(Round round, boolean gone, Instant now) {
        SeatStep moved = tableService.catchUp(round.tableId(), round.userId(), round.stakedChips(), gone, now);
        Round after = round.afterCatchingUp(moved.step(), now, tableService.patience(moved.table()));

        roundRepository.update(after);

        return moveChips(after, moved.table(), 0, now);
    }

    private RoundResponse record(
        Round played, Table table, int seq, String action, ObjectNode input, int chargeChips, Instant now) {
        roundRepository.update(played);
        roundRepository.insertAction(played.id(), seq, action, input, chargeChips, now);

        return moveChips(played, table, chargeChips, now);
    }

    private Round find(String userId, int roundId) {
        return roundRepository
            .find(userId, roundId)
            .orElseThrow(() -> new ApiException(ErrorCode.ROUND_NOT_FOUND));
    }

    /** Takes the charge and pays the prize, each with its row in the history. */
    private RoundResponse moveChips(Round round, Table table, int chargeChips, Instant now) {
        String userId = round.userId();

        if (chargeChips > 0) {
            if (!chipRepository.debit(userId, chargeChips)) {
                throw new ApiException(ErrorCode.INSUFFICIENT_CHIPS);
            }

            ledgerRepository.recordRound(userId, round.id(), LedgerKind.ROUND_CHARGE, -chargeChips, now);
        }

        if (round.prizeChips() != null && round.prizeChips() > 0) {
            if (!chipRepository.credit(userId, round.prizeChips())) {
                throw new IllegalStateException("The prize doesn't fit in the balance of " + userId);
            }

            LedgerKind ledgerKind = round.voided() ? LedgerKind.ROUND_REFUND : LedgerKind.ROUND_PRIZE;
            ledgerRepository.recordRound(userId, round.id(), ledgerKind, round.prizeChips(), now);
        }

        return respond(round, table, now);
    }

    private RoundResponse respond(Round round, Table table, Instant now) {
        return new RoundResponse(toCasinoRound(round, table, now), chipRepository.find(round.userId()));
    }

    /** The table is only for a round that is open at one: once settled, the round keeps its own last view. */
    private CasinoRound toCasinoRound(Round round, Table table, Instant now) {
        return CasinoRound.of(
            round,
            round.isOpen() && round.isAtTable()
                ? tableService.view(table, round.userId(), now)
                : gameService.rulesOf(round.game()).view(round.data()));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
