package com.necocasino.stats;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.Positive;

/** The won or lost rounds a player needs in the week to be ranked by win ratio (`app.leaderboard.*`). */
@Validated
@ConfigurationProperties("app.leaderboard")
public record LeaderboardProperties(
    @Positive int minRounds
) {
}
