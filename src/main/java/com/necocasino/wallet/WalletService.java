package com.necocasino.wallet;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.necocasino.history.LedgerRepository;

import java.time.Instant;

/** Puts together what the wallet shows. */
@Service
public class WalletService {

    private final ChipRepository chipRepository;
    private final LedgerRepository ledgerRepository;
    private final ExchangeProperties exchangeProperties;
    private final DailyGiftProperties dailyGiftProperties;
    private final BotMemberRepository botMemberRepository;

    public WalletService(
        ChipRepository chipRepository,
        LedgerRepository ledgerRepository,
        ExchangeProperties exchangeProperties,
        DailyGiftProperties dailyGiftProperties,
        BotMemberRepository botMemberRepository) {
        this.chipRepository = chipRepository;
        this.ledgerRepository = ledgerRepository;
        this.exchangeProperties = exchangeProperties;
        this.dailyGiftProperties = dailyGiftProperties;
        this.botMemberRepository = botMemberRepository;
    }

    /** Read from one snapshot, so an exchange that lands meanwhile is either all in or all out. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CasinoWallet getWallet(String userId, Instant now) {
        int chips = chipRepository.find(userId);
        BotMember member = botMemberRepository.find(userId);

        return new CasinoWallet(
            chips,
            member.points(),
            new CasinoWallet.Exchange(
                exchangeProperties.buyChipsPerPoint(),
                exchangeProperties.cashOutChipsPerPoint(),
                member.excluded(),
                cashOut(userId, chips, member.known(), now)),
            dailyGift(userId, chips, now));
    }

    /** Points the player can still cash out today. */
    int remainingPoints(String userId, CashOutWindow window) {
        int used = ledgerRepository.sumCashedOutPoints(userId, window.startsAt());

        return Math.max(0, exchangeProperties.cashOutLimitPoints() - used);
    }

    /** Today's gift, as it stands for a player with that many chips. */
    CasinoWallet.DailyGift dailyGift(String userId, int chips, Instant now) {
        CashOutWindow window = CashOutWindow.at(now, exchangeProperties.timeZone());
        int belowChips = dailyGiftProperties.belowChips();
        boolean claimed = ledgerRepository.hasDailyGift(userId, window.startsAt());

        return new CasinoWallet.DailyGift(
            dailyGiftProperties.chips(),
            belowChips,
            claimed,
            !claimed && chips < belowChips,
            window.resetsAt());
    }

    private CasinoWallet.CashOut cashOut(String userId, int chips, boolean known, Instant now) {
        CashOutWindow window = CashOutWindow.at(now, exchangeProperties.timeZone());
        int limit = exchangeProperties.cashOutLimitPoints();
        int remaining = remainingPoints(userId, window);
        int affordable = known ? chips / exchangeProperties.cashOutChipsPerPoint() : 0;

        return new CasinoWallet.CashOut(
            limit,
            limit - remaining,
            remaining,
            Math.min(affordable, remaining),
            window.resetsAt());
    }
}
