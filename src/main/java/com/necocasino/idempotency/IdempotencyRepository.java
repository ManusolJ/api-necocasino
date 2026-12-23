package com.necocasino.idempotency;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Optional;
import java.util.UUID;

/** Stores the response each key was answered with, for a day. */
@Repository
public class IdempotencyRepository {

    private static final String FIND =
        """
            SELECT request, response
            FROM casino_idempotency_keys
            WHERE user_id = :userId AND key = :key
            """;

    private static final String INSERT =
        """
            INSERT INTO casino_idempotency_keys (user_id, key, request, response, created_at)
            VALUES (:userId, :key, :request, CAST(:response AS jsonb), now())
            """;

    private static final String DELETE_OLD =
        """
            DELETE FROM casino_idempotency_keys
            WHERE created_at < now() - interval '24 hours'
            """;

    private final JdbcClient db;

    public IdempotencyRepository(JdbcClient db) {
        this.db = db;
    }

    Optional<StoredResponse> find(String userId, UUID key) {
        return db
            .sql(FIND)
            .param("userId", userId)
            .param("key", key.toString())
            .query(StoredResponse.class)
            .optional();
    }

    void save(String userId, UUID key, StoredResponse stored) {
        db.sql(INSERT)
            .param("userId", userId)
            .param("key", key.toString())
            .param("request", stored.request())
            .param("response", stored.response())
            .update();
    }

    int pruneOlderThanADay() {
        return db.sql(DELETE_OLD).update();
    }
}
