package com.necocasino.stats;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/** The week changes on Monday by Madrid's clock, not UTC's, through both clock changes. */
class LeaderboardWeekTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    @Test
    void startsTheNewWeekOnMondayAtMidnightInMadrid() {
        assertThat(weekAt("2026-12-27T22:59:59Z"))
            .isEqualTo(week("2026-12-20T23:00:00Z", "2026-12-27T23:00:00Z"));
        assertThat(weekAt("2026-12-27T23:00:00Z"))
            .isEqualTo(week("2026-12-27T23:00:00Z", "2027-01-03T23:00:00Z"));
    }

    @Test
    void lastsAsLongAsTheWeekWhenTheClocksChange() {
        assertThat(weekAt("2026-03-25T12:00:00Z"))
            .isEqualTo(week("2026-03-22T23:00:00Z", "2026-03-29T22:00:00Z"));
        assertThat(weekAt("2026-10-21T12:00:00Z"))
            .isEqualTo(week("2026-10-18T22:00:00Z", "2026-10-25T23:00:00Z"));
    }

    private LeaderboardWeek weekAt(String now) {
        return LeaderboardWeek.at(Instant.parse(now), MADRID);
    }

    private LeaderboardWeek week(String startsAt, String resetsAt) {
        return new LeaderboardWeek(Instant.parse(startsAt), Instant.parse(resetsAt));
    }
}
