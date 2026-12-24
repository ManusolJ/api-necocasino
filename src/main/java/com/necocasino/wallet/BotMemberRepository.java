package com.necocasino.wallet;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import com.necocasino.config.CasinoProperties;

/**
 * The only place that touches the bot's tables. The bot writes the same rows, so points move in single guarded
 * statements, never by reading a balance and writing it back.
 */
@Repository
public class BotMemberRepository {

    private static final BotMember UNKNOWN = new BotMember(0, false, false);

    private static final String FIND =
        """
            SELECT s.points, d.excluded_at IS NOT NULL AS excluded, TRUE AS known
            FROM public.user_data d
            JOIN public.user_state s USING (guild_id, user_id)
            WHERE guild_id = :guildId AND user_id = :userId
            """;

    private static final String DEBIT_POINTS =
        """
            UPDATE public.user_state
            SET points = points - :points
            WHERE guild_id = :guildId AND user_id = :userId AND points >= :points
            """;

    private static final String CREDIT_POINTS =
        """
            UPDATE public.user_state
            SET points = points + :points
            WHERE guild_id = :guildId AND user_id = :userId
            """;

    private static final String COUNT_GAMBLED_POINTS =
        """
            UPDATE public.user_stats
            SET gambled_points = gambled_points + :points
            WHERE guild_id = :guildId AND user_id = :userId
            """;

    private final JdbcClient db;
    private final CasinoProperties casinoProperties;

    public BotMemberRepository(JdbcClient db, CasinoProperties casinoProperties) {
        this.db = db;
        this.casinoProperties = casinoProperties;
    }

    /** The member, or one with no points when the bot has never seen them. */
    BotMember find(String userId) {
        return db
            .sql(FIND)
            .param("guildId", casinoProperties.guildId())
            .param("userId", userId)
            .query(BotMember.class)
            .optional()
            .orElse(UNKNOWN);
    }

    /** Takes the points only if the balance covers them. */
    boolean debitPoints(String userId, int points) {
        return update(DEBIT_POINTS, userId, points);
    }

    /** False when the bot has no row for them, so there is nowhere to put the points. */
    boolean creditPoints(String userId, int points) {
        return update(CREDIT_POINTS, userId, points);
    }

    void countGambledPoints(String userId, int points) {
        update(COUNT_GAMBLED_POINTS, userId, points);
    }

    private boolean update(String sql, String userId, int points) {
        return db
            .sql(sql)
            .param("guildId", casinoProperties.guildId())
            .param("userId", userId)
            .param("points", points)
            .update() > 0;
    }
}
