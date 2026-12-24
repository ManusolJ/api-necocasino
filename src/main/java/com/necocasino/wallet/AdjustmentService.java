package com.necocasino.wallet;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.necocasino.config.CasinoProperties;
import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.history.LedgerKind;
import com.necocasino.history.LedgerRepository;

import java.time.Instant;

/** Moves a player's balances because an admin says so. */
@Service
public class AdjustmentService {

    private static final int MAX_DELTA = 1_000_000;

    private final ChipRepository chipRepository;
    private final CasinoProperties casinoProperties;
    private final LedgerRepository ledgerRepository;
    private final BotMemberRepository botMemberRepository;

    public AdjustmentService(
        ChipRepository chipRepository,
        CasinoProperties casinoProperties,
        LedgerRepository ledgerRepository,
        BotMemberRepository botMemberRepository) {
        this.chipRepository = chipRepository;
        this.casinoProperties = casinoProperties;
        this.ledgerRepository = ledgerRepository;
        this.botMemberRepository = botMemberRepository;
    }

    /** Moves both balances or none. The caller's transaction must already hold the player's lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void adjust(String userId, long chipsDelta, long pointsDelta, Instant now) {
        int chips = checkDelta(chipsDelta);
        int points = checkDelta(pointsDelta);

        if (chips == 0 && points == 0) {
            throw new ApiException(ErrorCode.INVALID_AMOUNT);
        }

        moveChips(userId, chips);
        movePoints(userId, points);
        ledgerRepository
            .recordExchange(userId, casinoProperties.guildId(), LedgerKind.ADJUSTMENT, chips, points, now);
    }

    private void moveChips(String userId, int delta) {
        if (delta < 0 && !chipRepository.debit(userId, -delta)) {
            throw new ApiException(ErrorCode.INSUFFICIENT_CHIPS);
        }

        if (delta > 0 && !chipRepository.credit(userId, delta)) {
            throw new ApiException(ErrorCode.INVALID_AMOUNT);
        }
    }

    private void movePoints(String userId, int delta) {
        if (delta < 0 && !botMemberRepository.debitPoints(userId, -delta)) {
            throw new ApiException(ErrorCode.INSUFFICIENT_POINTS);
        }

        if (delta > 0 && !botMemberRepository.creditPoints(userId, delta)) {
            throw new ApiException(ErrorCode.NO_BOT_ACCOUNT);
        }
    }

    private int checkDelta(long delta) {
        if (delta < -MAX_DELTA || delta > MAX_DELTA) {
            throw new ApiException(ErrorCode.INVALID_AMOUNT);
        }

        return (int) delta;
    }
}
