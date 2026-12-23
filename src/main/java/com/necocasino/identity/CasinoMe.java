package com.necocasino.identity;

/** The logged-in player and the guild they play from. */
public record CasinoMe(
    User user,
    Guild guild
) {

    static CasinoMe of(Player player, DiscordGuild guild) {
        return new CasinoMe(
            new User(player.userId(), player.displayName(), player.avatarUrl()),
            new Guild(guild.id(), guild.name(), DiscordCdn.iconUrl(guild.id(), guild.icon())));
    }

    /** The player's Discord profile. */
    public record User(
        String id,
        String displayName,
        String avatarUrl
    ) {
    }

    /** The casino's guild; iconUrl is null when it has no icon. */
    public record Guild(
        String id,
        String name,
        String iconUrl
    ) {
    }
}
