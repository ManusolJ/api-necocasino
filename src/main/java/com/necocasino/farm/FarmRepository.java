package com.necocasino.farm;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** Keeps the farms: their plots, what grows in them and what is in the fridge. */
@Repository
public class FarmRepository {

    private static final String FIND =
        """
            SELECT plots, building_ends_at, visit_streak, last_visit_on
            FROM casino_farms
            WHERE user_id = :userId
            """;

    private static final String CREATE =
        """
            INSERT INTO casino_farms (user_id, plots, created_at)
            VALUES (:userId, :plots, :now)
            ON CONFLICT DO NOTHING
            """;

    private static final String SAVE =
        """
            UPDATE casino_farms
            SET plots = :plots, building_ends_at = :buildingEndsAt, visit_streak = :visitStreak,
                last_visit_on = :lastVisitOn
            WHERE user_id = :userId
            """;

    private static final String FIND_CROPS =
        """
            SELECT plot, crop, planted_at, ready_at
            FROM casino_farm_crops
            WHERE user_id = :userId
            ORDER BY plot
            """;

    private static final String PLANT =
        """
            INSERT INTO casino_farm_crops (user_id, plot, crop, planted_at, ready_at)
            VALUES (:userId, :plot, :crop, :plantedAt, :readyAt)
            ON CONFLICT DO NOTHING
            """;

    private static final String HARVEST =
        """
            DELETE FROM casino_farm_crops
            WHERE user_id = :userId AND plot IN (:plots) AND ready_at <= :now
            RETURNING plot, crop, planted_at, ready_at
            """;

    private static final String FIND_ITEMS =
        """
            SELECT item, amount
            FROM casino_farm_items
            WHERE user_id = :userId
            """;

    private static final String ADD_ITEM =
        """
            INSERT INTO casino_farm_items (user_id, item, amount)
            VALUES (:userId, :item, :amount)
            ON CONFLICT (user_id, item) DO UPDATE SET amount = casino_farm_items.amount + excluded.amount
            """;

    private static final String TAKE_ITEM =
        """
            UPDATE casino_farm_items
            SET amount = amount - :amount
            WHERE user_id = :userId AND item = :item AND amount >= :amount
            """;

    private final JdbcClient db;

    public FarmRepository(JdbcClient db) {
        this.db = db;
    }

    Optional<Farm> find(String userId) {
        return db.sql(FIND).param("userId", userId).query(Farm.class).optional();
    }

    void create(String userId, Instant now) {
        db.sql(CREATE)
            .param("userId", userId)
            .param("plots", Expansion.STARTING_PLOTS)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .update();
    }

    void save(String userId, Farm farm) {
        Instant buildingEndsAt = farm.buildingEndsAt();
        LocalDate lastVisitOn = farm.lastVisitOn();

        db.sql(SAVE)
            .param("userId", userId)
            .param("plots", farm.plots())
            .param("buildingEndsAt", buildingEndsAt == null ? null : buildingEndsAt.atOffset(ZoneOffset.UTC))
            .param("visitStreak", farm.visitStreak())
            .param("lastVisitOn", lastVisitOn)
            .update();
    }

    List<PlantedCrop> findCrops(String userId) {
        return db.sql(FIND_CROPS).param("userId", userId).query(PlantedCrop.class).list();
    }

    /** Plants only if the plot is empty. */
    boolean plant(String userId, PlantedCrop planted) {
        return db
            .sql(PLANT)
            .param("userId", userId)
            .param("plot", planted.plot())
            .param("crop", planted.crop())
            .param("plantedAt", planted.plantedAt().atOffset(ZoneOffset.UTC))
            .param("readyAt", planted.readyAt().atOffset(ZoneOffset.UTC))
            .update() > 0;
    }

    /** Empties the plots that are ready, and returns what was in them. */
    List<PlantedCrop> harvest(String userId, List<Integer> plots, Instant now) {
        return db
            .sql(HARVEST)
            .param("userId", userId)
            .param("plots", plots)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .query(PlantedCrop.class)
            .list();
    }

    Map<String, Integer> findItems(String userId) {
        return db
            .sql(FIND_ITEMS)
            .param("userId", userId)
            .query(ItemAmount.class)
            .stream()
            .collect(Collectors.toMap(ItemAmount::item, ItemAmount::amount));
    }

    void addItem(String userId, FarmItem item, int amount) {
        db.sql(ADD_ITEM).param("userId", userId).param("item", item.code()).param("amount", amount).update();
    }

    /** Takes the items only if there are enough. */
    boolean takeItem(String userId, FarmItem item, int amount) {
        return db
            .sql(TAKE_ITEM)
            .param("userId", userId)
            .param("item", item.code())
            .param("amount", amount)
            .update() > 0;
    }
}
