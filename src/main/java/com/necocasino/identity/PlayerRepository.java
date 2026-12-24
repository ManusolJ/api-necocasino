package com.necocasino.identity;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Optional;

/** Stores each player's profile; their chips are never touched here. */
@Repository
public class PlayerRepository {

    private static final String UPSERT_PROFILE =
        """
            INSERT INTO casino_players (user_id, display_name, avatar_url, created_at, profile_updated_at, last_seen_at)
            VALUES (:userId, :displayName, :avatarUrl, now(), now(), now())
            ON CONFLICT (user_id) DO UPDATE
            SET display_name = EXCLUDED.display_name,
                avatar_url = EXCLUDED.avatar_url,
                profile_updated_at = EXCLUDED.profile_updated_at,
                last_seen_at = EXCLUDED.last_seen_at
            """;

    private static final String FIND_PROFILE =
        """
            SELECT user_id, display_name, avatar_url
            FROM casino_players
            WHERE user_id = :userId
            """;

    private static final String SAVE_LAST_SEEN =
        """
            UPDATE casino_players
            SET last_seen_at = now()
            WHERE user_id = (SELECT user_id FROM casino_players WHERE user_id = :userId FOR UPDATE SKIP LOCKED)
            """;

    private static final String IS_BLOCKED =
        """
            SELECT EXISTS (
                SELECT FROM casino_players
                WHERE user_id = :userId AND blocked_at IS NOT NULL
            )
            """;

    private final JdbcClient db;

    public PlayerRepository(JdbcClient db) {
        this.db = db;
    }

    public void saveProfile(Player player) {
        db.sql(UPSERT_PROFILE)
            .param("userId", player.userId())
            .param("displayName", player.displayName())
            .param("avatarUrl", player.avatarUrl())
            .update();
    }

    /** Notes that the player is here now. False when another request of theirs holds the row: it doesn't wait for it. */
    boolean saveLastSeen(String userId) {
        return db.sql(SAVE_LAST_SEEN).param("userId", userId).update() > 0;
    }

    /** Whether an admin keeps them out; false for someone new. */
    boolean isBlocked(String userId) {
        return db.sql(IS_BLOCKED).param("userId", userId).query(Boolean.class).single();
    }

    public Optional<Player> findProfile(String userId) {
        return db.sql(FIND_PROFILE).param("userId", userId).query(Player.class).optional();
    }
}
