package com.necocasino.wallet;

import org.springframework.validation.annotation.Validated;

import org.springframework.boot.context.properties.ConfigurationProperties;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.ZoneId;

/** The exchange's rates, the daily cash-out limit, and the time zone its day ends in (`app.exchange.*`). */
@Validated
@ConfigurationProperties("app.exchange")
public record ExchangeProperties(
    @Positive int buyChipsPerPoint,
    @Positive int cashOutChipsPerPoint,
    @Positive int cashOutLimitPoints,
    @NotNull ZoneId timeZone
) {
}
