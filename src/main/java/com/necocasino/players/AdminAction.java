package com.necocasino.players;

import java.time.Instant;

/** What an admin did to a player's account, and why; adminName is null for one who has never logged in. */
public record AdminAction(
    int id,
    String kind,
    String adminId,
    String adminName,
    int chipsDelta,
    int pointsDelta,
    String reason,
    Instant createdAt
) {
}
