package com.necocasino.wallet;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import com.necocasino.config.CasinoProperties;
import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.history.CasinoLedgerEntry;
import com.necocasino.history.LedgerKind;
import com.necocasino.history.LedgerRepository;
import com.necocasino.idempotency.IdempotencyService;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Trades the bot's points for chips and back, each exchange in one transaction across both apps' tables. */
@Service
public class ExchangeService {

    private final Clock clock;
    private final WalletService walletService;
    private final ChipRepository chipRepository;
    private final CasinoProperties casinoProperties;
    private final LedgerRepository ledgerRepository;
    private final IdempotencyService idempotencyService;
    private final ExchangeProperties exchangeProperties;
    private final BotMemberRepository botMemberRepository;

    public ExchangeService(
        Clock clock,
        WalletService walletService,
        ChipRepository chipRepository,
        CasinoProperties casinoProperties,
        LedgerRepository ledgerRepository,
        IdempotencyService idempotencyService,
        ExchangeProperties exchangeProperties,
        BotMemberRepository botMemberRepository) {
        this.clock = clock;
        this.walletService = walletService;
        this.chipRepository = chipRepository;
        this.casinoProperties = casinoProperties;
        this.ledgerRepository = ledgerRepository;
        this.idempotencyService = idempotencyService;
        this.exchangeProperties = exchangeProperties;
        this.botMemberRepository = botMemberRepository;
    }

    @Transactional
    public ExchangeResponse buy(String userId, UUID key, long requestedPoints) {
        int chipsPerPoint = exchangeProperties.buyChipsPerPoint();
        int points = checkAmount(requestedPoints, chipsPerPoint);
        int chips = points * chipsPerPoint;

        return exchange(userId, key, LedgerKind.BUY, points, now -> {
            if (!botMemberRepository.debitPoints(userId, points)) {
                throw new ApiException(ErrorCode.INSUFFICIENT_POINTS);
            }

            if (!chipRepository.credit(userId, chips)) {
                throw new ApiException(ErrorCode.INVALID_AMOUNT);
            }

            botMemberRepository.countGambledPoints(userId, points);

            return record(userId, LedgerKind.BUY, chips, -points, now);
        });
    }

    @Transactional
    public ExchangeResponse cashOut(String userId, UUID key, long requestedPoints) {
        int chipsPerPoint = exchangeProperties.cashOutChipsPerPoint();
        int points = checkAmount(requestedPoints, chipsPerPoint);
        int chips = points * chipsPerPoint;

        return exchange(userId, key, LedgerKind.CASH_OUT, points, now -> {
            if (!chipRepository.debit(userId, chips)) {
                throw new ApiException(ErrorCode.INSUFFICIENT_CHIPS);
            }

            if (points > walletService.remainingPoints(userId, CashOutWindow.at(now, exchangeProperties.timeZone()))) {
                throw new ApiException(ErrorCode.CASH_OUT_LIMIT_REACHED);
            }

            if (!botMemberRepository.creditPoints(userId, points)) {
                throw new IllegalStateException("The bot has no row for a player who holds chips: " + userId);
            }

            return record(userId, LedgerKind.CASH_OUT, -chips, points, now);
        });
    }

    private ExchangeResponse exchange(String userId, UUID key, LedgerKind kind, int points, Movement movement) {
        chipRepository.lock(userId);

        return idempotencyService.once(userId, key, kind.code() + ":" + points, ExchangeResponse.class, () -> {
            if (botMemberRepository.find(userId).excluded()) {
                throw new ApiException(ErrorCode.EXCLUDED);
            }

            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            CasinoLedgerEntry entry = movement.apply(now);

            return new ExchangeResponse(walletService.getWallet(userId, now), entry);
        });
    }

    private CasinoLedgerEntry record(String userId, LedgerKind kind, int chipsDelta, int pointsDelta, Instant now) {
        return ledgerRepository
            .recordExchange(userId, casinoProperties.guildId(), kind, chipsDelta, pointsDelta, now);
    }

    /** The points as an int, once they are known to be at least one and their chips to fit in a balance. */
    private int checkAmount(long points, int chipsPerPoint) {
        if (points < 1 || points > Integer.MAX_VALUE / chipsPerPoint) {
            throw new ApiException(ErrorCode.INVALID_AMOUNT);
        }

        return (int) points;
    }

    /** One direction of the exchange: moves both balances and returns what it recorded. */
    @FunctionalInterface
    private interface Movement {

        CasinoLedgerEntry apply(Instant now);
    }
}
