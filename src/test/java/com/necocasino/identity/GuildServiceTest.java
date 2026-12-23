package com.necocasino.identity;

import org.springframework.web.client.ResourceAccessException;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;

/** Discord being down never stops the boot. */
class GuildServiceTest {

    private static final DiscordGuild GUILD = new DiscordGuild("42", "Lobotomites", null);

    private final DiscordClient discordClient = mock(DiscordClient.class);
    private final GuildService guildService = new GuildService(discordClient);

    @Test
    void bootsWithDiscordDownAndRetriesLater() {
        when(discordClient.getGuild()).thenThrow(new ResourceAccessException("down")).thenReturn(GUILD);

        guildService.loadAtBoot();

        assertThat(guildService.getGuild()).isEqualTo(GUILD);
    }
}
