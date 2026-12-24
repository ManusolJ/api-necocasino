package com.necocasino.wallet;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

/** Gives free chips, once a day, to a player who is running out of them. */
@Service
public class DailyGiftService {

    private final Clock clock;
    private final WalletService walletService;
    private final ChipRepository chipRepository;
    private final LedgerRepository ledgerRepository;
    private final IdempotencyService idempotencyService;

    public DailyGiftService(
        Clock clock,
        WalletService walletService,
        ChipRepository chipRepository,
        LedgerRepository ledgerRepository,
        IdempotencyService idempotencyService) {
        this.clock = clock;
        this.walletService = walletService;
        this.chipRepository = chipRepository;
        this.ledgerRepository = ledgerRepository;
        this.idempotencyService = idempotencyService;
    }

    /** Excluded players can claim it too: they can play, and they can't turn the chips into points. */
    @Transactional
    public ExchangeResponse claim(String userId, UUID key) {
        chipRepository.lock(userId);

        return idempotencyService.once(userId, key, LedgerKind.DAILY_GIFT.code(), ExchangeResponse.class, () -> {
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            CasinoWallet.DailyGift gift = walletService.dailyGift(userId, chipRepository.find(userId), now);

            if (gift.claimed()) {
                throw new ApiException(ErrorCode.DAILY_GIFT_CLAIMED);
            }

            if (!gift.available()) {
                throw new ApiException(ErrorCode.TOO_MANY_CHIPS);
            }

            if (!chipRepository.credit(userId, gift.giftChips())) {
                throw new IllegalStateException("The daily gift doesn't fit in the balance of " + userId);
            }

            CasinoLedgerEntry entry = ledgerRepository.recordDailyGift(userId, gift.giftChips(), now);

            return new ExchangeResponse(walletService.getWallet(userId, now), entry);
        });
    }
}
