package com.necocasino.wallet;

import com.necocasino.history.CasinoLedgerEntry;

/** The wallet after an exchange, and the movement it left in the history. */
public record ExchangeResponse(
    CasinoWallet wallet,
    CasinoLedgerEntry entry
) {
}
