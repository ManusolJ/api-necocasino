package com.necocasino.farm;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** A farm as it is stored; buildingEndsAt is null when nothing is being built, and lastVisitOn before the first visit. */
record Farm(
    int plots,
    Instant buildingEndsAt,
    int visitStreak,
    LocalDate lastVisitOn
) {

    /** The farm of whoever has never touched it. */
    static Farm untouched() {
        return new Farm(Expansion.STARTING_PLOTS, null, 0, null);
    }

    /** The farm at that moment, with the plot that was being built if it is done. */
    Farm at(Instant now) {
        return buildingEndsAt == null || buildingEndsAt.isAfter(now)
            ? this
            : new Farm(plots + 1, null, visitStreak, lastVisitOn);
    }

    boolean isVisitedOn(LocalDate today) {
        return lastVisitOn != null && !lastVisitOn.isBefore(today);
    }

    /** The streak a visit today leaves: one more, or one less for each day missed. */
    int nextStreak(LocalDate today, int longest) {
        if (lastVisitOn == null) {
            return 1;
        }

        int missed = (int) Math.min(longest, ChronoUnit.DAYS.between(lastVisitOn, today) - 1);

        return missed <= 0 ? Math.min(longest, visitStreak + 1) : Math.max(1, visitStreak - missed);
    }
}
