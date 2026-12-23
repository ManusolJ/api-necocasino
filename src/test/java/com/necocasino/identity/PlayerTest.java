package com.necocasino.identity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What a player is called and shown as when they never set a nickname, a name or an avatar. */
class PlayerTest {

    private static final String USER_ID = "80351110224678912";

    @Test
    void fallsBackFromNicknameToGlobalNameToUsername() {
        assertThat(playerNamed("Manolo", "Manu").displayName()).isEqualTo("Manolo");
        assertThat(playerNamed(null, "Manu").displayName()).isEqualTo("Manu");
        assertThat(playerNamed(null, null).displayName()).isEqualTo("manu");
    }

    @Test
    void fallsBackToTheDefaultAvatarDiscordShows() {
        assertThat(playerNamed(null, null).avatarUrl()).isEqualTo("https://cdn.discordapp.com/embed/avatars/5.png");
    }

    private Player playerNamed(String nick, String globalName) {
        return Player.from(new DiscordMember(nick, new DiscordMember.User(USER_ID, "manu", globalName, null)));
    }
}
