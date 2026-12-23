package com.necocasino.wallet;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/** The cash-out day follows Madrid's clock, not UTC's, through both clock changes. */
class CashOutWindowTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    @Test
    void startsTheNewDayAtMidnightInMadrid() {
        assertThat(windowAt("2026-10-06T21:59:59Z").resetsAt()).isEqualTo("2026-10-06T22:00:00Z");
        assertThat(windowAt("2026-10-06T22:00:00Z").startsAt()).isEqualTo("2026-10-06T22:00:00Z");
    }

    @Test
    void lastsAsLongAsTheDayWhenTheClocksChange() {
        assertThat(windowAt("2026-03-29T12:00:00Z"))
            .isEqualTo(window("2026-03-28T23:00:00Z", "2026-03-29T22:00:00Z"));
        assertThat(windowAt("2026-10-25T12:00:00Z"))
            .isEqualTo(window("2026-10-24T22:00:00Z", "2026-10-25T23:00:00Z"));
    }

    private CashOutWindow windowAt(String now) {
        return CashOutWindow.at(Instant.parse(now), MADRID);
    }

    private CashOutWindow window(String startsAt, String resetsAt) {
        return new CashOutWindow(Instant.parse(startsAt), Instant.parse(resetsAt));
    }
}
