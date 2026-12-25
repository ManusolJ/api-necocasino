package com.necocasino.ratelimit;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.Positive;

/** How often one player, or one visitor for the logins, may do something (`app.rate-limit.*`). */
@Validated
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(
    @Positive int loginsPerMinute,
    @Positive int exchangesPerMinute,
    @Positive int farmRequestsPerSecond,
    @Positive int roundRequestsPerSecond,
    @Positive int roundWaitsPerSecond
) {
}
