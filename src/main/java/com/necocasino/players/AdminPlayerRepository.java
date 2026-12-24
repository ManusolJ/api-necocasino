package com.necocasino.players;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/** The players' accounts, and what admins have done to them. Balances are never changed here. */
@Repository
public class AdminPlayerRepository {

    private static final String FIND_ALL =
        """
            SELECT user_id AS id, display_name, avatar_url, chips, blocked_at IS NOT NULL AS blocked,
                   profile_updated_at AS last_login_at, last_seen_at
            FROM casino_players
            """;

    private static final String FIND =
        """
            SELECT user_id AS id, display_name, avatar_url, blocked_at IS NOT NULL AS blocked, created_at,
                   profile_updated_at AS last_login_at, last_seen_at
            FROM casino_players
            WHERE user_id = :userId
            """;

    private static final String FIND_OPEN_ROUNDS =
        """
            SELECT r.id, r.game, g.name AS game_name, r.staked_chips, r.opened_at, r.expires_at
            FROM casino_rounds r
            JOIN casino_games g ON g.kind = r.game
            WHERE r.user_id = :userId AND r.state = 'open'
            ORDER BY r.id DESC
            """;

    private static final String FIND_ACTIONS =
        """
            SELECT a.id, a.kind, a.admin_id, p.display_name AS admin_name, a.chips_delta, a.points_delta, a.reason,
                   a.created_at
            FROM casino_admin_actions a
            LEFT JOIN casino_players p ON p.user_id = a.admin_id
            WHERE a.user_id = :userId
            ORDER BY a.id DESC
            LIMIT 20
            """;

    private static final String INSERT_ACTION =
        """
            INSERT INTO casino_admin_actions (admin_id, user_id, kind, chips_delta, points_delta, reason, created_at)
            VALUES (:adminId, :userId, :kind, :chipsDelta, :pointsDelta, :reason, :createdAt)
            """;

    private static final String BLOCK =
        """
            UPDATE casino_players
            SET blocked_at = :now
            WHERE user_id = :userId AND blocked_at IS NULL
            """;

    private static final String UNBLOCK =
        """
            UPDATE casino_players
            SET blocked_at = NULL
            WHERE user_id = :userId AND blocked_at IS NOT NULL
            """;

    private static final String END_SESSIONS =
        """
            DELETE FROM spring_session
            WHERE principal_name = :userId
            """;

    private final JdbcClient db;

    public AdminPlayerRepository(JdbcClient db) {
        this.db = db;
    }

    List<AdminPlayerSummary> findAll() {
        return db.sql(FIND_ALL).query(AdminPlayerSummary.class).list();
    }

    Optional<PlayerAccount> find(String userId) {
        return db.sql(FIND).param("userId", userId).query(PlayerAccount.class).optional();
    }

    List<AdminOpenRound> findOpenRounds(String userId) {
        return db.sql(FIND_OPEN_ROUNDS).param("userId", userId).query(AdminOpenRound.class).list();
    }

    /** The last things admins did to that player, newest first. */
    List<AdminAction> findActions(String userId) {
        return db.sql(FIND_ACTIONS).param("userId", userId).query(AdminAction.class).list();
    }

    void recordAction(
        String adminId,
        String userId,
        AdminActionKind kind,
        int chipsDelta,
        int pointsDelta,
        String reason,
        Instant createdAt) {
        db.sql(INSERT_ACTION)
            .param("adminId", adminId)
            .param("userId", userId)
            .param("kind", kind.code())
            .param("chipsDelta", chipsDelta)
            .param("pointsDelta", pointsDelta)
            .param("reason", reason)
            .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
            .update();
    }

    /** False when they were blocked already. */
    boolean block(String userId, Instant now) {
        return db.sql(BLOCK).param("userId", userId).param("now", now.atOffset(ZoneOffset.UTC)).update() > 0;
    }

    /** False when they weren't blocked. */
    boolean unblock(String userId) {
        return db.sql(UNBLOCK).param("userId", userId).update() > 0;
    }

    /**
     * Logs the player out everywhere. Spring Session's own repository would do it in another transaction, on a second
     * connection.
     */
    void endSessions(String userId) {
        db.sql(END_SESSIONS).param("userId", userId).update();
    }
}
