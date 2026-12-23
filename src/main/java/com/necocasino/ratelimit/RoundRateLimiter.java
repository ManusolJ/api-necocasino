package com.necocasino.ratelimit;

import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.github.bucket4j.Bucket;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Duration;

/** Slows down a player who plays faster than a person can. */
@Component
public class RoundRateLimiter {

    private static final int MAX_PLAYERS = 10_000;

    private final RateLimitProperties rateLimitProperties;

    private final Cache<String, Bucket> buckets = Caffeine
        .newBuilder()
        .maximumSize(MAX_PLAYERS)
        .expireAfterAccess(Duration.ofMinutes(1))
        .build();

    public RoundRateLimiter(RateLimitProperties rateLimitProperties) {
        this.rateLimitProperties = rateLimitProperties;
    }

    public void check(String userId) {
        if (!buckets.get(userId, user -> newBucket()).tryConsume(1)) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
    }

    private Bucket newBucket() {
        int requests = rateLimitProperties.roundRequestsPerSecond();

        return Bucket
            .builder()
            .addLimit(limit -> limit.capacity(requests).refillGreedy(requests, Duration.ofSeconds(1)))
            .build();
    }
}
