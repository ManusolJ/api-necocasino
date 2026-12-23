package com.necocasino.games;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** The catalogue, and who likes each game. */
@Repository
public class GameRepository {

    private static final String FIND_ALL =
        """
            SELECT g.*,
                   (SELECT count(*) FROM casino_game_likes l WHERE l.game = g.kind) AS like_count,
                   EXISTS (SELECT 1 FROM casino_game_likes l WHERE l.game = g.kind AND l.user_id = :userId) AS liked
            FROM casino_games g
            """;

    private static final String FIND = FIND_ALL + "WHERE g.kind = :kind";

    private static final String LIKE =
        """
            INSERT INTO casino_game_likes (user_id, game, created_at)
            VALUES (:userId, :kind, now())
            ON CONFLICT DO NOTHING
            """;

    private static final String UNLIKE =
        """
            DELETE FROM casino_game_likes
            WHERE user_id = :userId AND game = :kind
            """;

    private final JdbcClient db;

    public GameRepository(JdbcClient db) {
        this.db = db;
    }

    List<Game> findAll(String userId) {
        return db.sql(FIND_ALL).param("userId", userId).query(GameRepository::toGame).list();
    }

    Optional<Game> find(String userId, String kind) {
        return db
            .sql(FIND)
            .param("userId", userId)
            .param("kind", kind)
            .query(GameRepository::toGame)
            .optional();
    }

    void like(String userId, String kind) {
        db.sql(LIKE).param("userId", userId).param("kind", kind).update();
    }

    void unlike(String userId, String kind) {
        db.sql(UNLIKE).param("userId", userId).param("kind", kind).update();
    }

    private static Game toGame(ResultSet row, int rowNumber) throws SQLException {
        CasinoGameSummary summary = new CasinoGameSummary(
            row.getString("kind"),
            row.getString("name"),
            row.getString("short_description"),
            row.getString("type"),
            row.getObject("added_at", OffsetDateTime.class).toInstant(),
            new CasinoGameSummary.Players(row.getInt("min_players"), row.getInt("max_players")),
            row.getString("risk"),
            row.getBoolean("featured"),
            row.getInt("like_count"),
            row.getBoolean("liked"));

        return new Game(
            summary,
            row.getString("description"),
            row.getInt("min_entry_chips"),
            row.getInt("max_entry_chips"));
    }
}
