package com.necocasino.wallet;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The day a cash-out or a gift counts towards: midnight to midnight in the exchange's time zone. */
record CashOutWindow(
    Instant startsAt,
    Instant resetsAt
) {

    static CashOutWindow at(Instant now, ZoneId timeZone) {
        LocalDate today = LocalDate.ofInstant(now, timeZone);

        return new CashOutWindow(
            today.atStartOfDay(timeZone).toInstant(),
            today.plusDays(1).atStartOfDay(timeZone).toInstant());
    }
}
