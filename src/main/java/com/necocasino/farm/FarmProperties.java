package com.necocasino.farm;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;

import java.util.List;

/**
 * The most a farm pays in a day, and what clocking in pays on each day of the streak (`app.farm.*`). Clocking in is
 * always paid, and counts towards the limit of the sales.
 */
@Validated
@ConfigurationProperties("app.farm")
public record FarmProperties(
    @Positive int dailyLimitChips,
    @Positive int visitBricks,
    @NotEmpty List<@Positive Integer> visitChips
) {
}
