package com.necocasino.stats;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.Comparator;

/** What a leaderboard ranks its players by. */
enum LeaderboardOrder {

    RATIO(Comparator.comparingDouble(Standing::ratio).thenComparing(Standing::decided)),
    CHIPS(Comparator.comparingLong(Standing::stakedChips));

    private final Comparator<Standing> comparator;

    LeaderboardOrder(Comparator<Standing> ascending) {
        this.comparator = ascending.reversed().thenComparing(Standing::userId);
    }

    /** The order named by the `by` query parameter; absent means the win ratio. */
    static LeaderboardOrder of(String parameter) {
        return switch (parameter) {
            case null -> RATIO;
            case "ratio" -> RATIO;
            case "chips" -> CHIPS;
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    /** Best first; whoever ties at everything else keeps a fixed place. */
    Comparator<Standing> comparator() {
        return comparator;
    }

    /** A ratio says nothing after a few rounds, so it needs a minimum; chips don't. */
    boolean ranks(Standing standing, int minRounds) {
        return this == CHIPS || standing.decided() >= minRounds;
    }
}
