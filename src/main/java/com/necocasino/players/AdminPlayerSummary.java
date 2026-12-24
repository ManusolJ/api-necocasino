package com.necocasino.players;

import java.time.Instant;

/** A player as the admins' list shows them. */
public record AdminPlayerSummary(
    String id,
    String displayName,
    String avatarUrl,
    int chips,
    boolean blocked,
    Instant lastLoginAt,
    Instant lastSeenAt
) {
}
