package com.necocasino.stats;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Who is ranked, in what order, and what the player asking is told about themselves. */
class LeaderboardTest {

    private static final int MIN_ROUNDS = 20;

    @Test
    void ranksByRatioOnlyWhoeverHasPlayedEnough() {
        Leaderboard leaderboard = rank(
            LeaderboardOrder.RATIO,
            "lucky",
            standing("steady", 12, 8, 100),
            standing("lucky", 19, 0, 900),
            standing("best", 15, 5, 100));

        assertThat(names(leaderboard)).containsExactly("best", "steady");
        assertThat(leaderboard.me()).isEqualTo(new Leaderboard.Me(null, 19, 0, 900));
    }

    @Test
    void putsWhoeverPlayedMoreFirstWhenTheRatioIsTheSame() {
        Leaderboard leaderboard = rank(
            LeaderboardOrder.RATIO,
            "nobody",
            standing("a", 10, 20, 100),
            standing("b", 20, 40, 100));

        assertThat(names(leaderboard)).containsExactly("b", "a");
        assertThat(leaderboard.me()).isNull();
    }

    @Test
    void ranksByChipsWithoutAMinimum() {
        Leaderboard leaderboard = rank(
            LeaderboardOrder.CHIPS,
            "once",
            standing("often", 30, 30, 6_000),
            standing("once", 0, 0, 3_000_000_000L));

        assertThat(names(leaderboard)).containsExactly("once", "often");
        assertThat(leaderboard.me().rank()).isEqualTo(1);
    }

    @Test
    void tellsAPlayerBelowTheTopTheirPlace() {
        Standing[] twelve = IntStream
            .rangeClosed(1, 12)
            .mapToObj(place -> standing("player" + place, 0, 1, 1000 - place))
            .toArray(Standing[]::new);

        Leaderboard leaderboard = rank(LeaderboardOrder.CHIPS, "player12", twelve);

        assertThat(leaderboard.entries()).hasSize(10).noneMatch(Leaderboard.Entry::me);
        assertThat(leaderboard.me().rank()).isEqualTo(12);
    }

    private Leaderboard rank(LeaderboardOrder order, String userId, Standing... standings) {
        return Leaderboard.of(List.of(standings), order, MIN_ROUNDS, userId, Instant.EPOCH);
    }

    private Standing standing(String userId, int wins, int losses, long stakedChips) {
        return new Standing(userId, userId, "", wins, losses, stakedChips);
    }

    private List<String> names(Leaderboard leaderboard) {
        return leaderboard.entries().stream().map(Leaderboard.Entry::displayName).toList();
    }
}
