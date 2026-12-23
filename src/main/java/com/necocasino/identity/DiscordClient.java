package com.necocasino.identity;

import org.springframework.stereotype.Component;

import org.springframework.http.HttpHeaders;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;

import com.necocasino.config.CasinoProperties;

import java.util.Optional;

/** Reads the casino's guild from Discord as the bot; timeouts come from `spring.http.clients.*`. */
@Component
public class DiscordClient {

    private final RestClient restClient;
    private final CasinoProperties casinoProperties;

    public DiscordClient(
        RestClient.Builder builder, DiscordProperties discordProperties, CasinoProperties casinoProperties) {
        this.casinoProperties = casinoProperties;
        this.restClient = builder
            .baseUrl(discordProperties.apiUrl())
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bot " + discordProperties.botToken())
            .defaultHeader(HttpHeaders.USER_AGENT, "DiscordBot (%s, 1.0)".formatted(casinoProperties.frontendUrl()))
            .build();
    }

    /** The user as a member of the guild, or empty when they aren't in it. */
    public Optional<DiscordMember> findMember(String userId) {
        try {
            return Optional.ofNullable(restClient
                .get()
                .uri("/guilds/{guildId}/members/{userId}", casinoProperties.guildId(), userId)
                .retrieve()
                .body(DiscordMember.class));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        }
    }

    public DiscordGuild getGuild() {
        return restClient
            .get()
            .uri("/guilds/{guildId}", casinoProperties.guildId())
            .retrieve()
            .body(DiscordGuild.class);
    }
}
