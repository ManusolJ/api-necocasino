package com.necocasino.ratelimit;

import org.springframework.stereotype.Component;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Duration;

/** Slows down whoever goes faster than a person can. */
@Component
public class RateLimits {

    private final RateLimiter farm;
    private final RateLimiter logins;
    private final RateLimiter rounds;
    private final RateLimiter waits;
    private final RateLimiter exchanges;

    public RateLimits(RateLimitProperties properties) {
        this.farm = new RateLimiter(properties.farmRequestsPerSecond(), Duration.ofSeconds(1));
        this.logins = new RateLimiter(properties.loginsPerMinute(), Duration.ofMinutes(1));
        this.rounds = new RateLimiter(properties.roundRequestsPerSecond(), Duration.ofSeconds(1));
        this.waits = new RateLimiter(properties.roundWaitsPerSecond(), Duration.ofSeconds(1));
        this.exchanges = new RateLimiter(properties.exchangesPerMinute(), Duration.ofMinutes(1));
    }

    public boolean allowsLogin(String visitorIp) {
        return logins.allows(visitorIp);
    }

    public void checkRound(String userId) {
        check(rounds, userId);
    }

    /** Asking for news goes on its own, so it never uses up the player's moves. */
    public void checkWait(String userId) {
        check(waits, userId);
    }

    public void checkExchange(String userId) {
        check(exchanges, userId);
    }

    public void checkFarm(String userId) {
        check(farm, userId);
    }

    private void check(RateLimiter limiter, String userId) {
        if (!limiter.allows(userId)) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
    }
}
