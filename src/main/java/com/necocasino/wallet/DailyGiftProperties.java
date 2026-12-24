package com.necocasino.wallet;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.Positive;

/** The chips given once a day, and the balance a player must be below to claim them (`app.daily-gift.*`). */
@Validated
@ConfigurationProperties("app.daily-gift")
public record DailyGiftProperties(
    @Positive int chips,
    @Positive int belowChips
) {
}
