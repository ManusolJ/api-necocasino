package com.necocasino.wallet;

/** The player as the bot knows them: their points, which can be negative, and whether an admin excluded them. */
record BotMember(
    int points,
    boolean excluded
) {
}
