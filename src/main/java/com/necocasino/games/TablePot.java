package com.necocasino.games;

/** What the games between players have in common: the house never plays, and keeps a little of what they put in. */
final class TablePot {

    /** How long a game waits before it asks for news again. */
    static final double WAIT_SECONDS = 1.5;

    private static final int SHARE_PER_THOUSAND = 975;

    private TablePot() {
    }

    static int of(int entryChips, int entries) {
        return Math.toIntExact((long) entryChips * entries * SHARE_PER_THOUSAND / 1000);
    }
}
