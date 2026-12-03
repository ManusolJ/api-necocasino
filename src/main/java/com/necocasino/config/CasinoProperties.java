package com.necocasino.config;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.NotBlank;

/** The site allowed to call the API and the one guild the casino serves (`app.casino.*`). */
@Validated
@ConfigurationProperties("app.casino")
public record CasinoProperties(
    @NotBlank String guildId,
    @NotBlank String frontendUrl
) {
}
