package com.necocasino;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import org.testcontainers.postgresql.PostgreSQLContainer;

/** The bot's side of the database, written as its owner: what the API's role isn't allowed to do. */
public class BotDatabase {

    private final JdbcClient db;

    BotDatabase(PostgreSQLContainer postgres) {
        db = JdbcClient.create(
            new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    }

    /** Starts over with one member of the test guild. */
    public void resetTo(String userId, int points) {
        db.sql("TRUNCATE guild_settings CASCADE").update();
        db.sql("INSERT INTO guild_settings (guild_id) VALUES (?)").param(FakeDiscord.GUILD_ID).update();

        for (String table : new String[]{"user_data", "user_state", "user_stats"}) {
            db.sql("INSERT INTO " + table + " (guild_id, user_id) VALUES (?, ?)")
                .params(FakeDiscord.GUILD_ID, userId)
                .update();
        }

        db.sql("UPDATE user_state SET points = ?").param(points).update();
    }

    public void exclude() {
        db.sql("UPDATE user_data SET excluded_at = now()").update();
    }

    public int points() {
        return read("SELECT points FROM user_state");
    }

    public int gambledPoints() {
        return read("SELECT gambled_points FROM user_stats");
    }

    public int historicalPoints() {
        return read("SELECT historical_points FROM user_stats");
    }

    private int read(String sql) {
        return db.sql(sql).query(Integer.class).single();
    }
}
