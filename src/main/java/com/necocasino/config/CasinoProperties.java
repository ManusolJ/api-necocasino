package com.necocasino.config;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.Set;

/** The site allowed to call the API, the one guild the casino serves and who runs it (`app.casino.*`). */
@Validated
@ConfigurationProperties("app.casino")
public record CasinoProperties(
    @NotBlank String guildId,
    @NotBlank String frontendUrl,
    @NotNull Set<String> adminIds
) {

    public boolean isAdmin(String userId) {
        return adminIds.contains(userId);
    }
}
