package com.necocasino.stats;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

/** The week's best players, and where the one asking stands; me is null when they haven't played. */
public record Leaderboard(
    Instant resetsAt,
    int minRounds,
    List<Entry> entries,
    Me me
) {

    private static final int MAX_ENTRIES = 10;

    static Leaderboard of(
        List<Standing> standings, LeaderboardOrder order, int minRounds, String userId, Instant resetsAt) {
        List<Standing> ranked = standings
            .stream()
            .filter(standing -> order.ranks(standing, minRounds))
            .sorted(order.comparator())
            .toList();

        List<Entry> entries = IntStream
            .range(0, Math.min(ranked.size(), MAX_ENTRIES))
            .mapToObj(index -> Entry.of(index + 1, ranked.get(index), userId))
            .toList();

        Me me = standings
            .stream()
            .filter(standing -> standing.userId().equals(userId))
            .findFirst()
            .map(standing -> Me.of(ranked.indexOf(standing), standing))
            .orElse(null);

        return new Leaderboard(resetsAt, minRounds, entries, me);
    }

    /** A ranked player as everyone sees them; me marks the one asking. */
    public record Entry(
        int rank,
        String displayName,
        String avatarUrl,
        int wins,
        int losses,
        long stakedChips,
        boolean me
    ) {

        private static Entry of(int rank, Standing standing, String userId) {
            return new Entry(
                rank,
                standing.displayName(),
                standing.avatarUrl(),
                standing.wins(),
                standing.losses(),
                standing.stakedChips(),
                standing.userId().equals(userId));
        }
    }

    /** The player asking; rank is null until they have played enough rounds. */
    public record Me(
        Integer rank,
        int wins,
        int losses,
        long stakedChips
    ) {

        private static Me of(int index, Standing standing) {
            return new Me(
                index < 0 ? null : index + 1,
                standing.wins(),
                standing.losses(),
                standing.stakedChips());
        }
    }
}
