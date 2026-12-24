package com.necocasino.identity;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import com.necocasino.IntegrationTest;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** When a player was last here, without a write for each thing they do. Each test plays as a new player. */
@IntegrationTest
class LastSeenTest {

    private final String userId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private TransactionTemplate transactions;

    @BeforeEach
    void setUp() {
        db.sql(
            """
                INSERT INTO casino_players
                    (user_id, display_name, avatar_url, created_at, profile_updated_at, last_seen_at)
                VALUES (?, 'Manu', '', 'epoch', 'epoch', 'epoch')
                """)
            .param(userId)
            .update();
    }

    @Test
    void notesAPlayerOnceHoweverMuchTheyDo() throws Exception {
        useTheCasino();
        assertThat(isSeenNow()).isTrue();

        forget();
        useTheCasino();
        assertThat(isSeenNow()).as("it is written once an hour").isFalse();
    }

    @Test
    void triesAgainWithoutWaitingWhenTheRowIsTaken() throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            transactions.executeWithoutResult(status -> {
                db.sql("SELECT FROM casino_players WHERE user_id = ? FOR UPDATE").param(userId).query().listOfRows();

                assertThat(executor.submit(() -> {
                    useTheCasino();

                    return true;
                })).succeedsWithin(2, TimeUnit.SECONDS);
            });
        }

        assertThat(isSeenNow()).isFalse();
        useTheCasino();
        assertThat(isSeenNow()).isTrue();
    }

    private void useTheCasino() throws Exception {
        mvc.perform(get("/api/wallet").with(user(userId))).andExpect(status().isOk());
    }

    private void forget() {
        db.sql("UPDATE casino_players SET last_seen_at = 'epoch' WHERE user_id = ?").param(userId).update();
    }

    private boolean isSeenNow() {
        return db
            .sql("SELECT last_seen_at > now() - interval '1 minute' FROM casino_players WHERE user_id = ?")
            .param(userId)
            .query(Boolean.class)
            .single();
    }
}
