package com.necocasino.identity;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A guild member as Discord sends it; nick, globalName and avatar are null when the user never set them. */
public record DiscordMember(
    String nick,
    User user
) {

    /** The account behind the member. */
    public record User(
        String id,
        String username,
        @JsonProperty("global_name") String globalName,
        String avatar
    ) {
    }
}
