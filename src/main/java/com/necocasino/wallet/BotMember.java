package com.necocasino.wallet;

/**
 * The player as the bot knows them: their points, which can be negative, and whether an admin excluded them. One the bot
 * has never seen isn't known, and has nowhere to keep points.
 */
record BotMember(
    int points,
    boolean excluded,
    boolean known
) {
}
