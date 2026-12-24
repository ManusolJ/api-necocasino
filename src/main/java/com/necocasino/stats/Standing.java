package com.necocasino.stats;

/** What a player did in the week, before anyone is ranked. Wins and losses leave out the rounds a ratio can't count. */
record Standing(
    String userId,
    String displayName,
    String avatarUrl,
    int wins,
    int losses,
    long stakedChips
) {

    int decided() {
        return wins + losses;
    }

    double ratio() {
        return (double) wins / decided();
    }
}
