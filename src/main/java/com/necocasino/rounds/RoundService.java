package com.necocasino.rounds;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.games.Game;
import com.necocasino.games.GameRules;
import com.necocasino.games.GameService;
import com.necocasino.games.GameStep;
import com.necocasino.history.LedgerKind;
import com.necocasino.history.LedgerRepository;
import com.necocasino.idempotency.IdempotencyService;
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
    private final IdempotencyService idempotencyService;

    public RoundService(
        Clock clock,
        GameService gameService,
        ChipRepository chipRepository,
        RoundRepository roundRepository,
        LedgerRepository ledgerRepository,
        IdempotencyService idempotencyService) {
        this.clock = clock;
        this.gameService = gameService;
        this.chipRepository = chipRepository;
        this.roundRepository = roundRepository;
        this.ledgerRepository = ledgerRepository;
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

            if (!game.allowsEntry(entryChips)) {
                throw new ApiException(ErrorCode.ENTRY_OUT_OF_RANGE);
            }

            int entry = (int) entryChips;
            Instant now = now();
            GameRules rules = gameService.rulesOf(kind);
            GameStep step = rules.open(entry, input);
            Round round = roundRepository.insert(userId, kind, entry, step, now, rules.timeout());

            return moveChips(round, round.stakedChips(), now);
        });
    }

    /** Applies the player's move to their round. */
    @Transactional
    public RoundResponse act(String userId, UUID key, int roundId, int seq, String action, ObjectNode input) {
        String request = "act:" + roundId + ":" + seq + ":" + action + ":" + input;

        chipRepository.lock(userId);

        return idempotencyService.once(userId, key, request, RoundResponse.class, () -> {
            Round round = roundRepository
                .find(userId, roundId)
                .orElseThrow(() -> new ApiException(ErrorCode.ROUND_NOT_FOUND));

            if (!round.isOpen()) {
                throw new RoundConflictException(ErrorCode.ROUND_SETTLED, toCasinoRound(round));
            }

            if (round.seq() != seq) {
                throw new RoundConflictException(ErrorCode.ROUND_OUT_OF_SYNC, toCasinoRound(round));
            }

            Instant now = now();
            GameRules rules = gameService.rulesOf(round.game());
            GameStep step = rules.act(round.data(), round.stakedChips(), action, input);
            Round played = round.afterAction(step, now, rules.timeout());

            roundRepository.update(played);
            roundRepository.insertAction(roundId, seq, action, input, step.chargeChips(), now);

            return moveChips(played, step.chargeChips(), now);
        });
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
        GameStep step = gameService.rulesOf(round.game()).expire(round.data(), round.stakedChips());
        Round settled = round.afterExpiring(step, now);

        roundRepository.update(settled);
        moveChips(settled, step.chargeChips(), now);
    }

    /** The round the player has open in that game. */
    @Transactional(readOnly = true)
    public OpenRound findOpen(String userId, String kind) {
        gameService.get(userId, kind);

        return new OpenRound(roundRepository.findOpen(userId, kind).map(this::toCasinoRound).orElse(null));
    }

    /** Takes the charge and pays the prize, each with its row in the history. */
    private RoundResponse moveChips(Round round, int chargeChips, Instant now) {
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

            ledgerRepository.recordRound(userId, round.id(), LedgerKind.ROUND_PRIZE, round.prizeChips(), now);
        }

        return new RoundResponse(toCasinoRound(round), chipRepository.find(userId));
    }

    private CasinoRound toCasinoRound(Round round) {
        return CasinoRound.of(round, gameService.rulesOf(round.game()).view(round.data()));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
