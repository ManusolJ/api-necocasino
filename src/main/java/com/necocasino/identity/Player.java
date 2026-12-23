package com.necocasino.identity;

/** Who a player is on the site, as of their last login. */
public record Player(
    String userId,
    String displayName,
    String avatarUrl
) {

    /** Named by the guild nickname, else the global name, else the username. */
    static Player from(DiscordMember member) {
        DiscordMember.User user = member.user();

        return new Player(user.id(), displayName(member), DiscordCdn.avatarUrl(user.id(), user.avatar()));
    }

    private static String displayName(DiscordMember member) {
        if (member.nick() != null) {
            return member.nick();
        }

        if (member.user().globalName() != null) {
            return member.user().globalName();
        }

        return member.user().username();
    }
}
