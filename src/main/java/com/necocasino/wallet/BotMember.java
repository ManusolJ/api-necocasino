package com.necocasino.wallet;

/** The player as the bot knows them: their points, which can be negative, and whether they opted out. */
record BotMember(
    int points,
    boolean excluded
) {
}
