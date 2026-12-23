package com.necocasino.wallet;

import java.time.Instant;

/** What the player holds, and what the exchange allows them right now. */
public record CasinoWallet(
    int chips,
    int points,
    Exchange exchange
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
}
