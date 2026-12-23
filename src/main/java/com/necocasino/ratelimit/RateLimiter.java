package com.necocasino.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.github.bucket4j.Bucket;

import java.time.Duration;

/** Lets each key through a number of times per period. */
class RateLimiter {

    private static final int MAX_KEYS = 10_000;

    private final int requests;
    private final Duration period;
    private final Cache<String, Bucket> buckets;

    /** A key unused for a whole period has its full allowance back, so it can be forgotten. */
    RateLimiter(int requests, Duration period) {
        this.requests = requests;
        this.period = period;
        this.buckets = Caffeine.newBuilder().maximumSize(MAX_KEYS).expireAfterAccess(period).build();
    }

    boolean allows(String key) {
        return buckets.get(key, unused -> newBucket()).tryConsume(1);
    }

    private Bucket newBucket() {
        return Bucket.builder().addLimit(limit -> limit.capacity(requests).refillGreedy(requests, period)).build();
    }
}
