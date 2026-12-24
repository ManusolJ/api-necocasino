package com.necocasino.rounds;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.necocasino.games.GameStep;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/** Stores the rounds and the moves made in them. */
@Repository
public class RoundRepository {

    private static final String INSERT =
        """
            INSERT INTO casino_rounds
                (user_id, game, table_id, state, data, staked_chips, prize_chips, opened_at, expires_at, settled_at)
            VALUES
                (:userId, :game, :tableId, :state, CAST(:data AS jsonb), :stakedChips, :prizeChips, :openedAt, :expiresAt,
                 :settledAt)
            RETURNING *
            """;

    private static final String UPDATE =
        """
            UPDATE casino_rounds
            SET seq = :seq,
                data = CAST(:data AS jsonb),
                state = :state,
                expires_at = :expiresAt,
                settled_at = :settledAt,
                prize_chips = :prizeChips,
                staked_chips = :stakedChips
            WHERE id = :id
            """;

    private static final String INSERT_ACTION =
        """
            INSERT INTO casino_round_actions (round_id, seq, action, input, charge_chips, created_at)
            VALUES (:roundId, :seq, :action, CAST(:input AS jsonb), :chargeChips, :createdAt)
            """;

    private static final String FIND =
        """
            SELECT *
            FROM casino_rounds
            WHERE id = :id AND user_id = :userId
            """;

    private static final String FIND_OPEN =
        """
            SELECT *
            FROM casino_rounds
            WHERE user_id = :userId AND game = :game AND state = 'open'
            """;

    private static final String FIND_EXPIRED =
        """
            SELECT *
            FROM casino_rounds
            WHERE state = 'open' AND expires_at <= :now
            """;

    private static final String FIND_EXPIRED_OF_PLAYER = FIND_EXPIRED + "AND user_id = :userId";

    private final JdbcClient db;
    private final JsonMapper jsonMapper;

    public RoundRepository(JdbcClient db, JsonMapper jsonMapper) {
        this.db = db;
        this.jsonMapper = jsonMapper;
    }

    Round insert(
        String userId, String game, Integer tableId, int entryChips, GameStep step, Instant now, Duration timeout) {
        Integer prizeChips = step.prizeChips();

        return db
            .sql(INSERT)
            .param("userId", userId)
            .param("game", game)
            .param("tableId", tableId)
            .param("state", prizeChips == null ? Round.OPEN : Round.SETTLED)
            .param("data", step.data().toString())
            .param("stakedChips", Math.addExact(entryChips, step.chargeChips()))
            .param("prizeChips", prizeChips)
            .param("openedAt", toColumn(now))
            .param("expiresAt", toColumn(now.plus(timeout)))
            .param("settledAt", prizeChips == null ? null : toColumn(now))
            .query(this::toRound)
            .single();
    }

    void update(Round round) {
        db.sql(UPDATE)
            .param("id", round.id())
            .param("seq", round.seq())
            .param("data", round.data().toString())
            .param("state", round.state())
            .param("expiresAt", toColumn(round.expiresAt()))
            .param("settledAt", toColumn(round.settledAt()))
            .param("prizeChips", round.prizeChips())
            .param("stakedChips", round.stakedChips())
            .update();
    }

    /** Records the move applied at that seq. */
    void insertAction(int roundId, int seq, String action, JsonNode input, int chargeChips, Instant now) {
        db.sql(INSERT_ACTION)
            .param("roundId", roundId)
            .param("seq", seq)
            .param("action", action)
            .param("input", input.toString())
            .param("chargeChips", chargeChips)
            .param("createdAt", toColumn(now))
            .update();
    }

    /** The round, if it is that player's. */
    Optional<Round> find(String userId, int id) {
        return db.sql(FIND).param("id", id).param("userId", userId).query(this::toRound).optional();
    }

    Optional<Round> findOpen(String userId, String game) {
        return db.sql(FIND_OPEN).param("userId", userId).param("game", game).query(this::toRound).optional();
    }

    List<Round> findExpired(Instant now) {
        return db.sql(FIND_EXPIRED).param("now", toColumn(now)).query(this::toRound).list();
    }

    List<Round> findExpired(String userId, Instant now) {
        return db
            .sql(FIND_EXPIRED_OF_PLAYER)
            .param("now", toColumn(now))
            .param("userId", userId)
            .query(this::toRound)
            .list();
    }

    private Round toRound(ResultSet row, int rowNumber) throws SQLException {
        return new Round(
            row.getInt("id"),
            row.getString("user_id"),
            row.getString("game"),
            row.getObject("table_id", Integer.class),
            row.getInt("seq"),
            jsonMapper.readTree(row.getString("data")),
            row.getInt("staked_chips"),
            row.getObject("prize_chips", Integer.class),
            Round.VOIDED.equals(row.getString("state")),
            toInstant(row, "opened_at"),
            toInstant(row, "expires_at"),
            toInstant(row, "settled_at"));
    }

    private static Instant toInstant(ResultSet row, String column) throws SQLException {
        OffsetDateTime value = row.getObject(column, OffsetDateTime.class);

        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime toColumn(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
