package com.necocasino.stats;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/** The week a leaderboard counts: Monday to Monday, at midnight in the exchange's time zone. */
record LeaderboardWeek(
    Instant startsAt,
    Instant resetsAt
) {

    static LeaderboardWeek at(Instant now, ZoneId timeZone) {
        LocalDate monday = LocalDate
            .ofInstant(now, timeZone)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        return new LeaderboardWeek(
            monday.atStartOfDay(timeZone).toInstant(),
            monday.plusWeeks(1).atStartOfDay(timeZone).toInstant());
    }
}
