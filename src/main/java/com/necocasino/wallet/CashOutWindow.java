package com.necocasino.wallet;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The day a cash-out, a gift or the farm's sales count towards: midnight to midnight in the exchange's time zone. */
public record CashOutWindow(
    Instant startsAt,
    Instant resetsAt
) {

    public static CashOutWindow at(Instant now, ZoneId timeZone) {
        LocalDate today = LocalDate.ofInstant(now, timeZone);

        return new CashOutWindow(
            today.atStartOfDay(timeZone).toInstant(),
            today.plusDays(1).atStartOfDay(timeZone).toInstant());
    }
}
