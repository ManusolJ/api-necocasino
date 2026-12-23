package com.necocasino.identity;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Optional;

/** Stores each player's profile; their chips are never touched here. */
@Repository
public class PlayerRepository {

    private static final String UPSERT_PROFILE =
        """
            INSERT INTO casino_players (user_id, display_name, avatar_url, created_at, profile_updated_at)
            VALUES (:userId, :displayName, :avatarUrl, now(), now())
            ON CONFLICT (user_id) DO UPDATE
            SET display_name = EXCLUDED.display_name,
                avatar_url = EXCLUDED.avatar_url,
                profile_updated_at = EXCLUDED.profile_updated_at
            """;

    private static final String FIND_PROFILE =
        """
            SELECT user_id, display_name, avatar_url
            FROM casino_players
            WHERE user_id = :userId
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

    public Optional<Player> findProfile(String userId) {
        return db.sql(FIND_PROFILE).param("userId", userId).query(Player.class).optional();
    }
}
