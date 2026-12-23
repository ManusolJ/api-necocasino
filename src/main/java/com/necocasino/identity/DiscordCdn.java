package com.necocasino.identity;

/** Builds the URLs of Discord's images. */
final class DiscordCdn {

    private static final String BASE_URL = "https://cdn.discordapp.com";
    private static final int DEFAULT_AVATARS = 6;

    private DiscordCdn() {
    }

    /** The user's avatar, or the default one Discord shows for their id. */
    static String avatarUrl(String userId, String avatar) {
        if (avatar == null) {
            long index = (Long.parseUnsignedLong(userId) >>> 22) % DEFAULT_AVATARS;

            return "%s/embed/avatars/%d.png".formatted(BASE_URL, index);
        }

        return "%s/avatars/%s/%s.png?size=64".formatted(BASE_URL, userId, avatar);
    }

    /** The guild's icon, or null when it has none. */
    static String iconUrl(String guildId, String icon) {
        if (icon == null) {
            return null;
        }

        return "%s/icons/%s/%s.png?size=64".formatted(BASE_URL, guildId, icon);
    }
}
