package com.necocasino.identity;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.NotBlank;

/** Discord's API and the credentials of the bot's application (`app.discord.*`). */
@Validated
@ConfigurationProperties("app.discord")
public record DiscordProperties(
    @NotBlank String apiUrl,
    @NotBlank String clientId,
    @NotBlank String clientSecret,
    @NotBlank String botToken
) {
}
