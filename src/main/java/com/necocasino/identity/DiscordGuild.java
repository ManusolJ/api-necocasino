package com.necocasino.identity;

/** A guild as Discord sends it; icon is null when it has none. */
public record DiscordGuild(
    String id,
    String name,
    String icon
) {
}
