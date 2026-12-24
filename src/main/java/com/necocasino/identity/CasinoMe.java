package com.necocasino.identity;

/** The logged-in player, the guild they play from, and whether they run the casino. */
public record CasinoMe(
    User user,
    Guild guild,
    boolean admin
) {

    static CasinoMe of(Player player, DiscordGuild guild, boolean admin) {
        return new CasinoMe(
            new User(player.userId(), player.displayName(), player.avatarUrl()),
            new Guild(guild.id(), guild.name(), DiscordCdn.iconUrl(guild.id(), guild.icon())),
            admin);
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
