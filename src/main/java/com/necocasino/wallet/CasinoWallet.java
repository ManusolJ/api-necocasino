package com.necocasino.wallet;

import java.time.Instant;

/** What the player holds, and what the exchange and the daily gift allow them right now. */
public record CasinoWallet(
    int chips,
    int points,
    Exchange exchange,
    DailyGift dailyGift
) {

    /** The rates; excluded means an admin shut the player out of the bot, which blocks both ways. */
    public record Exchange(
        int buyChipsPerPoint,
        int cashOutChipsPerPoint,
        boolean excluded,
        CashOut cashOut
    ) {
    }

    /** Today's cash-out window; maxPoints is the most the player can cash out now. */
    public record CashOut(
        int limitPoints,
        int usedPoints,
        int remainingPoints,
        int maxPoints,
        Instant resetsAt
    ) {
    }

    /** Today's gift, for whoever holds fewer than belowChips; available means the player can claim it now. */
    public record DailyGift(
        int giftChips,
        int belowChips,
        boolean claimed,
        boolean available,
        Instant resetsAt
    ) {
    }
}
