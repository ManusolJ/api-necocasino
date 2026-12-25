package com.necocasino.history;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/** The append-only record of every chip movement. */
@Repository
public class LedgerRepository {

    private static final String INSERT_EXCHANGE =
        """
            INSERT INTO casino_ledger (user_id, guild_id, kind, chips_delta, points_delta, created_at)
            VALUES (:userId, :guildId, :kind, :chipsDelta, :pointsDelta, :createdAt)
            RETURNING id
            """;

    private static final String INSERT_ROUND =
        """
            INSERT INTO casino_ledger (user_id, round_id, kind, chips_delta, created_at)
            VALUES (:userId, :roundId, :kind, :chipsDelta, :createdAt)
            """;

    private static final String INSERT_DAILY_GIFT =
        """
            INSERT INTO casino_ledger (user_id, kind, chips_delta, created_at)
            VALUES (:userId, 'daily_gift', :chipsDelta, :createdAt)
            RETURNING id
            """;

    private static final String INSERT_FARM =
        """
            INSERT INTO casino_ledger (user_id, kind, chips_delta, created_at)
            VALUES (:userId, :kind, :chipsDelta, :createdAt)
            """;

    private static final String SUM_FARMED =
        """
            SELECT COALESCE(SUM(chips_delta), 0)
            FROM casino_ledger
            WHERE user_id = :userId AND kind IN ('farm_sale', 'farm_visit') AND created_at >= :since
            """;

    private static final String SUM_CASHED_OUT =
        """
            SELECT COALESCE(SUM(points_delta), 0)
            FROM casino_ledger
            WHERE user_id = :userId AND kind = 'cash_out' AND created_at >= :since
            """;

    private static final String HAS_DAILY_GIFT =
        """
            SELECT EXISTS (
                SELECT FROM casino_ledger
                WHERE user_id = :userId AND kind = 'daily_gift' AND created_at >= :since
            )
            """;

    private static final String FIND_PAGE =
        """
            SELECT l.id, l.kind, l.chips_delta, l.points_delta, l.round_id, r.game, g.name AS game_name,
                   l.created_at
            FROM casino_ledger l
            LEFT JOIN casino_rounds r ON r.id = l.round_id
            LEFT JOIN casino_games g ON g.kind = r.game
            WHERE l.user_id = :userId AND l.id < :before AND l.kind IN (:kinds)
            ORDER BY l.id DESC
            LIMIT :limit
            """;

    private final JdbcClient db;

    public LedgerRepository(JdbcClient db) {
        this.db = db;
    }

    /** Records a buy, a cash-out or an admin's adjustment, and returns it as the site reads it. */
    public CasinoLedgerEntry recordExchange(
        String userId, String guildId, LedgerKind kind, int chipsDelta, int pointsDelta, Instant createdAt) {
        int id = db
            .sql(INSERT_EXCHANGE)
            .param("userId", userId)
            .param("guildId", guildId)
            .param("kind", kind.code())
            .param("chipsDelta", chipsDelta)
            .param("pointsDelta", pointsDelta)
            .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
            .query(Integer.class)
            .single();

        return new CasinoLedgerEntry(id, kind.code(), chipsDelta, pointsDelta, null, null, null, createdAt);
    }

    /** Records a round's charge or prize. */
    public void recordRound(String userId, int roundId, LedgerKind kind, int chipsDelta, Instant createdAt) {
        db.sql(INSERT_ROUND)
            .param("userId", userId)
            .param("roundId", roundId)
            .param("kind", kind.code())
            .param("chipsDelta", chipsDelta)
            .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
            .update();
    }

    /** Records a daily gift and returns it as the site reads it. */
    public CasinoLedgerEntry recordDailyGift(String userId, int chipsDelta, Instant createdAt) {
        int id = db
            .sql(INSERT_DAILY_GIFT)
            .param("userId", userId)
            .param("chipsDelta", chipsDelta)
            .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
            .query(Integer.class)
            .single();

        return new CasinoLedgerEntry(id, LedgerKind.DAILY_GIFT.code(), chipsDelta, 0, null, null, null, createdAt);
    }

    /** Records what the farm paid or cost. */
    public void recordFarm(String userId, LedgerKind kind, int chipsDelta, Instant createdAt) {
        db.sql(INSERT_FARM)
            .param("userId", userId)
            .param("kind", kind.code())
            .param("chipsDelta", chipsDelta)
            .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
            .update();
    }

    /** Chips the farm has paid the player since then; what it cost doesn't count. */
    public int sumFarmedChips(String userId, Instant since) {
        return db
            .sql(SUM_FARMED)
            .param("userId", userId)
            .param("since", since.atOffset(ZoneOffset.UTC))
            .query(Integer.class)
            .single();
    }

    /** Points the player has cashed out since then, whatever guild they went to. */
    public int sumCashedOutPoints(String userId, Instant since) {
        return db
            .sql(SUM_CASHED_OUT)
            .param("userId", userId)
            .param("since", since.atOffset(ZoneOffset.UTC))
            .query(Integer.class)
            .single();
    }

    /** Whether the player has claimed a daily gift since then. */
    public boolean hasDailyGift(String userId, Instant since) {
        return db
            .sql(HAS_DAILY_GIFT)
            .param("userId", userId)
            .param("since", since.atOffset(ZoneOffset.UTC))
            .query(Boolean.class)
            .single();
    }

    List<CasinoLedgerEntry> findPage(String userId, int before, HistoryGroup group, int limit) {
        return db
            .sql(FIND_PAGE)
            .param("userId", userId)
            .param("before", before)
            .param("kinds", group.kinds().stream().map(LedgerKind::code).toList())
            .param("limit", limit)
            .query(CasinoLedgerEntry.class)
            .list();
    }
}
