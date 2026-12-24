package com.necocasino.tables;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.games.Seat;
import com.necocasino.games.Table;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Stores the tables players share. */
@Repository
public class TableRepository {

    private static final String INSERT =
        """
            INSERT INTO casino_tables (game, code, entry_chips, seats, data, created_at)
            VALUES (:game, :code, :entryChips, '[]', CAST(:data AS jsonb), :createdAt)
            RETURNING *
            """;

    private static final String UPDATE =
        """
            UPDATE casino_tables
            SET started = :started,
                seats = CAST(:seats AS jsonb),
                data = CAST(:data AS jsonb),
                due_at = :dueAt
            WHERE id = :id
            """;

    private static final String FIND =
        """
            SELECT *
            FROM casino_tables
            WHERE id = :id
            """;

    private static final String LOCK = FIND + "FOR UPDATE";

    private static final String FIND_WAITING =
        """
            SELECT id
            FROM casino_tables
            WHERE game = :game AND entry_chips = :entryChips AND NOT started AND code IS NULL
            ORDER BY id
            """;

    private static final String FIND_ROOM =
        """
            SELECT *
            FROM casino_tables
            WHERE game = :game AND code = :code AND (created_at > :since OR NOT started)
            ORDER BY id DESC
            LIMIT 1
            """;

    private static final String FIND_ABSENT =
        """
            SELECT user_id
            FROM casino_rounds
            WHERE table_id = :id AND state = 'open' AND expires_at <= :now
            """;

    /**
     * The seats are there for whoever sits down meanwhile: Postgres checks the table again once they let go of it, but
     * doesn't look for their round.
     */
    private static final String DELETE_OLD =
        """
            DELETE FROM casino_tables t
            WHERE created_at < now() - interval '24 hours'
                AND (started OR seats = '[]')
                AND NOT EXISTS (SELECT FROM casino_rounds r WHERE r.table_id = t.id AND r.state = 'open')
            """;

    private static final TypeReference<List<Seat>> SEATS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final JsonMapper jsonMapper;

    public TableRepository(JdbcClient db, JsonMapper jsonMapper) {
        this.db = db;
        this.jsonMapper = jsonMapper;
    }

    /** Makes the players who are looking for a table of that game go one by one, or two would open one each. */
    void lockSearch(String game) {
        db.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
            .param("key", "casino_tables:" + game)
            .query((row, rowNumber) -> true)
            .single();
    }

    Table insert(String game, String code, int entryChips, ObjectNode data, Instant now) {
        return db
            .sql(INSERT)
            .param("game", game)
            .param("code", code)
            .param("entryChips", entryChips)
            .param("data", data.toString())
            .param("createdAt", toColumn(now))
            .query(this::toTable)
            .single();
    }

    void update(Table table) {
        db.sql(UPDATE)
            .param("id", table.id())
            .param("started", table.started())
            .param("seats", jsonMapper.writeValueAsString(table.seats()))
            .param("data", table.data().toString())
            .param("dueAt", toColumn(table.dueAt()))
            .update();
    }

    Table find(int id) {
        return db.sql(FIND).param("id", id).query(this::toTable).single();
    }

    /** Holds the table until the transaction ends. */
    Table lock(int id) {
        return db.sql(LOCK).param("id", id).query(this::toTable).single();
    }

    /** The tables anyone can sit at, the oldest first. */
    List<Integer> findWaiting(String game, int entryChips) {
        return db
            .sql(FIND_WAITING)
            .param("game", game)
            .param("entryChips", entryChips)
            .query(Integer.class)
            .list();
    }

    /** The last room with that code. Once it has started, it is found only until it is that old. */
    Optional<Table> findRoom(String game, String code, Instant now, Duration age) {
        return db
            .sql(FIND_ROOM)
            .param("game", game)
            .param("code", code)
            .param("since", toColumn(now.minus(age)))
            .query(this::toTable)
            .optional();
    }

    /** The players at that table whose round has run out of time. */
    Set<String> findAbsent(int id, Instant now) {
        return db.sql(FIND_ABSENT).param("id", id).param("now", toColumn(now)).query(String.class).set();
    }

    int pruneOlderThanADay() {
        return db.sql(DELETE_OLD).update();
    }

    private Table toTable(ResultSet row, int rowNumber) throws SQLException {
        OffsetDateTime dueAt = row.getObject("due_at", OffsetDateTime.class);

        return new Table(
            row.getInt("id"),
            row.getString("game"),
            row.getString("code"),
            row.getInt("entry_chips"),
            row.getBoolean("started"),
            jsonMapper.readValue(row.getString("seats"), SEATS),
            (ObjectNode) jsonMapper.readTree(row.getString("data")),
            dueAt == null ? null : dueAt.toInstant());
    }

    private static OffsetDateTime toColumn(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
