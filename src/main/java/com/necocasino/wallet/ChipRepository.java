package com.necocasino.wallet;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

/** Moves a player's chips. */
@Repository
public class ChipRepository {

    private static final String FIND =
        """
            SELECT chips
            FROM casino_players
            WHERE user_id = :userId
            """;

    private static final String LOCK = FIND + "FOR UPDATE";

    private static final String CREDIT =
        """
            UPDATE casino_players
            SET chips = chips + :chips
            WHERE user_id = :userId AND chips <= 2147483647 - :chips
            """;

    private static final String DEBIT =
        """
            UPDATE casino_players
            SET chips = chips - :chips
            WHERE user_id = :userId AND chips >= :chips
            """;

    private final JdbcClient db;

    public ChipRepository(JdbcClient db) {
        this.db = db;
    }

    public int find(String userId) {
        return read(FIND, userId);
    }

    /**
     * Holds the player until the transaction ends. Every write that moves chips starts here, so one player's requests run
     * one after another.
     */
    public void lock(String userId) {
        read(LOCK, userId);
    }

    /** Adds the chips only if the balance still fits in the column. */
    public boolean credit(String userId, int chips) {
        return db.sql(CREDIT).param("userId", userId).param("chips", chips).update() > 0;
    }

    /** Takes the chips only if the balance covers them. */
    public boolean debit(String userId, int chips) {
        return db.sql(DEBIT).param("userId", userId).param("chips", chips).update() > 0;
    }

    private int read(String sql, String userId) {
        return db
            .sql(sql)
            .param("userId", userId)
            .query(Integer.class)
            .optional()
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_AUTHENTICATED));
    }
}
