package com.necocasino.players;

import java.time.Instant;

/** A row of `casino_players`, without the chips. */
record PlayerAccount(
    String id,
    String displayName,
    String avatarUrl,
    boolean blocked,
    Instant createdAt,
    Instant lastLoginAt,
    Instant lastSeenAt
) {
}
