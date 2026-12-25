package com.necocasino.farm;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.necocasino.FakeCoin;
import com.necocasino.IntegrationTest;
import com.necocasino.Race;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Working a farm, from the first visit to the last plot. Each test plays as a new player. */
@IntegrationTest
class FarmTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    private final String userId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private FakeCoin coin;

    @Autowired
    private FarmService farmService;

    @BeforeEach
    void setUp() {
        db.sql("""
            TRUNCATE casino_players, casino_ledger, casino_idempotency_keys, casino_farms, casino_farm_crops,
                     casino_farm_items
            """).update();
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, created_at, profile_updated_at)
                VALUES (?, 'Manu', '', now(), now())
                """)
            .param(userId)
            .update();
        coin.landOnTails();
    }

    @AfterEach
    void tearDown() {
        coin.landOnHeads();
    }

    @Test
    void showsAnUntouchedFarmWithoutCreatingIt() throws Exception {
        farm()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plots", hasSize(4)))
            .andExpect(jsonPath("$.plots[0].crop").value(nullValue()))
            .andExpect(jsonPath("$.crops", hasSize(5)))
            .andExpect(jsonPath("$.crops[0].item").value("milk"))
            .andExpect(jsonPath("$.crops[0].minutes").value(60))
            .andExpect(jsonPath("$.recipes[0].item").value("pilk"))
            .andExpect(jsonPath("$.recipes[0].ingredients[0]").value("pepsi"))
            .andExpect(jsonPath("$.expansion.chips").value(500))
            .andExpect(jsonPath("$.expansion.hours").value(1))
            .andExpect(jsonPath("$.visit.available").value(true))
            .andExpect(jsonPath("$.visit.streak").value(1))
            .andExpect(jsonPath("$.market.remainingChips").value(2000));

        assertThat(count("casino_farms")).isZero();
    }

    @Test
    void needsAPlayer() throws Exception {
        mvc.perform(get("/api/farm")).andExpect(status().isUnauthorized());
    }

    @Test
    void paysForClockingInOnceADay() throws Exception {
        visit()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.chips").value(50))
            .andExpect(jsonPath("$.chipsDelta").value(50))
            .andExpect(jsonPath("$.gained[0].item").value("brick"))
            .andExpect(jsonPath("$.farm.visit.available").value(false))
            .andExpect(jsonPath("$.farm.visit.streak").value(1))
            .andExpect(jsonPath("$.farm.market.remainingChips").value(1950));

        visit().andExpect(status().isConflict()).andExpect(refusal("farm_already_visited"));
        assertThat(chips()).isEqualTo(50);
        assertThat(ledgerKinds()).containsExactly("farm_visit");
    }

    @Test
    void paysMoreTheLongerTheStreak() throws Exception {
        LocalDate yesterday = LocalDate.now(MADRID).minusDays(1);
        ownFarm(4);
        db.sql("UPDATE casino_farms SET visit_streak = 6, last_visit_on = ?").param(yesterday).update();

        visit().andExpect(jsonPath("$.chipsDelta").value(300)).andExpect(jsonPath("$.farm.visit.streak").value(7));
    }

    @Test
    void growsWhatIsPlantedUntilItsTimeHasPassed() throws Exception {
        plant("milk", 1, 2)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.farm.plots[0].crop").value("milk"))
            .andExpect(jsonPath("$.farm.plots[1].crop").value("milk"))
            .andExpect(jsonPath("$.farm.plots[2].crop").value(nullValue()));

        harvest(1, 2).andExpect(status().isConflict()).andExpect(refusal("crop_not_ready"));

        letTimePass("59 minutes 50 seconds");
        harvest(1, 2).andExpect(refusal("crop_not_ready"));

        letTimePass("10 seconds");
        harvest(1, 2)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.gained[0].item").value("milk"))
            .andExpect(jsonPath("$.gained[0].amount").value(2))
            .andExpect(jsonPath("$.doubled", hasSize(0)))
            .andExpect(jsonPath("$.farm.plots[0].crop").value(nullValue()));

        assertThat(items("milk")).isEqualTo(2);
    }

    @Test
    void givesTwoToTheLucky() throws Exception {
        coin.landOnHeads();
        plant("pepsi", 3);
        letTimePass("2 hours");

        harvest(3).andExpect(jsonPath("$.gained[0].amount").value(2)).andExpect(jsonPath("$.doubled[0]").value(3));
    }

    @Test
    void harvestsWhatIsReadyAndLeavesTheRest() throws Exception {
        plant("milk", 1);
        plant("pepsi", 2);
        letTimePass("1 hour");

        harvest(1, 2)
            .andExpect(jsonPath("$.gained", hasSize(1)))
            .andExpect(jsonPath("$.farm.plots[1].crop").value("pepsi"));
    }

    @Test
    void plantsOnlyWhereThereIsRoom() throws Exception {
        plant("milk", 1);

        plant("pepsi", 1).andExpect(status().isConflict()).andExpect(refusal("plot_not_empty"));
        plant("pepsi", 1, 2)
            .andExpect(jsonPath("$.farm.plots[0].crop").value("milk"))
            .andExpect(jsonPath("$.farm.plots[1].crop").value("pepsi"));
        plant("pepsi", 5).andExpect(status().isUnprocessableContent()).andExpect(refusal("invalid_input"));
        plant("weed", 3).andExpect(refusal("invalid_input"));
    }

    @ParameterizedTest
    @CsvSource({"cheese, 5, 6", "monster, 7, 8"})
    void teachesTheBestCropsToTheBiggestFarms(String crop, int tooFew, int enough) throws Exception {
        ownFarm(tooFew);
        plant(crop, 1).andExpect(status().isConflict()).andExpect(refusal("crop_locked"));

        db.sql("UPDATE casino_farms SET plots = ?").param(enough).update();
        plant(crop, 1).andExpect(status().isOk());
    }

    @Test
    void mixesPilk() throws Exception {
        own("milk", 3);
        own("pepsi", 2);

        send("/mix", itemBody("pilk", 2))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.gained[0].item").value("pilk"))
            .andExpect(jsonPath("$.gained[0].amount").value(2));

        assertThat(items("milk")).isEqualTo(1);
        assertThat(items("pepsi")).isZero();
        assertThat(items("pilk")).isEqualTo(2);
    }

    @Test
    void takesNoIngredientWhenOneIsMissing() throws Exception {
        own("pepsi", 1);

        send("/mix", itemBody("pilk", 1)).andExpect(status().isConflict()).andExpect(refusal("not_enough_items"));

        assertThat(items("pepsi")).isEqualTo(1);
    }

    @Test
    void buysWhatThePlayerBrings() throws Exception {
        own("pilk", 3);

        send("/sell", itemBody("pilk", 2))
            .andExpect(jsonPath("$.chips").value(150))
            .andExpect(jsonPath("$.chipsDelta").value(150))
            .andExpect(jsonPath("$.farm.market.remainingChips").value(1850));

        assertThat(items("pilk")).isEqualTo(1);
        assertThat(ledgerKinds()).containsExactly("farm_sale");
        send("/sell", itemBody("pilk", 2)).andExpect(refusal("not_enough_items"));
    }

    @Test
    void paysTheMonsterAsTheDayDeserves() throws Exception {
        boolean friday = LocalDate.now(MADRID).getDayOfWeek() == DayOfWeek.FRIDAY;
        own("monster", 1);

        farm().andExpect(jsonPath("$.friday").value(friday));
        send("/sell", itemBody("monster", 1)).andExpect(jsonPath("$.chipsDelta").value(friday ? 160 : 80));
    }

    @Test
    void stopsBuyingAtTheDailyLimit() throws Exception {
        own("pilk", 40);

        send("/sell", itemBody("pilk", 27)).andExpect(status().isConflict()).andExpect(refusal("farm_limit_reached"));
        send("/sell", itemBody("pilk", 26)).andExpect(status().isOk());
        send("/sell", itemBody("pilk", 1)).andExpect(refusal("farm_limit_reached"));
        assertThat(chips()).isEqualTo(1950);
        assertThat(items("pilk")).isEqualTo(14);

        db.sql("UPDATE casino_ledger SET created_at = created_at - interval '1 day'").update();
        send("/sell", itemBody("pilk", 1)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"0", "-1", "1001"})
    void refusesSillyAmounts(int amount) throws Exception {
        own("milk", 5);

        send("/sell", itemBody("milk", amount)).andExpect(status().isBadRequest());
        send("/mix", itemBody("pilk", amount)).andExpect(status().isBadRequest());
    }

    @Test
    void buildsAPlotWhenItsTimeHasPassed() throws Exception {
        startWith(600);
        own("brick", 3);

        send("/build", "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.chips").value(100))
            .andExpect(jsonPath("$.chipsDelta").value(-500))
            .andExpect(jsonPath("$.farm.plots", hasSize(4)))
            .andExpect(jsonPath("$.farm.buildingEndsAt").isNotEmpty());
        assertThat(items("brick")).isEqualTo(1);
        assertThat(ledgerKinds()).containsExactly("farm_build");

        send("/build", "").andExpect(status().isConflict()).andExpect(refusal("already_building"));

        letTimePass("1 hour");
        farm()
            .andExpect(jsonPath("$.plots", hasSize(5)))
            .andExpect(jsonPath("$.buildingEndsAt").value(nullValue()))
            .andExpect(jsonPath("$.expansion.chips").value(1000));
        plant("milk", 5).andExpect(status().isOk());
    }

    @Test
    void buildsNothingForWhoeverCannotPay() throws Exception {
        startWith(499);
        own("brick", 2);
        send("/build", "").andExpect(status().isConflict()).andExpect(refusal("insufficient_chips"));
        assertThat(items("brick")).isEqualTo(2);

        startWith(500);
        db.sql("UPDATE casino_farm_items SET amount = 1").update();
        send("/build", "").andExpect(refusal("not_enough_items"));
        assertThat(chips()).isEqualTo(500);
    }

    @Test
    void runsOutOfLand() throws Exception {
        startWith(100_000);
        ownFarm(12);
        own("brick", 100);

        farm().andExpect(jsonPath("$.expansion").value(nullValue()));
        send("/build", "").andExpect(status().isConflict()).andExpect(refusal("farm_full"));
    }

    @Test
    void answersARepeatedKeyWithTheFirstResponse() throws Exception {
        own("milk", 5);
        UUID key = UUID.randomUUID();

        String first = send("/sell", key, itemBody("milk", 1)).andReturn().getResponse().getContentAsString();
        String second = send("/sell", key, itemBody("milk", 1)).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(chips()).isEqualTo(20);
        send("/sell", key, itemBody("milk", 2)).andExpect(refusal("idempotency_key_reused"));
    }

    @Test
    void neverHarvestsOrPaysTwiceInARace() throws Exception {
        plant("milk", 1);
        letTimePass("1 hour");

        assertThat(Race.run(20, () -> farmService.harvest(userId, UUID.randomUUID(), List.of(1)))).isEqualTo(1);
        assertThat(Race.run(20, () -> farmService.visit(userId, UUID.randomUUID()))).isEqualTo(1);
        assertThat(Race.run(20, () -> farmService.sell(userId, UUID.randomUUID(), "milk", 1))).isEqualTo(1);
        assertThat(chips()).isEqualTo(70);
    }

    private ResultActions farm() throws Exception {
        return mvc.perform(get("/api/farm").with(user(userId)));
    }

    private ResultActions visit() throws Exception {
        return send("/visit", "");
    }

    private ResultActions plant(String crop, Integer... plots) throws Exception {
        return send("/plant", "{\"crop\": \"%s\", \"plots\": %s}".formatted(crop, List.of(plots)));
    }

    private ResultActions harvest(Integer... plots) throws Exception {
        return send("/harvest", "{\"plots\": %s}".formatted(List.of(plots)));
    }

    private String itemBody(String item, int amount) {
        return "{\"item\": \"%s\", \"amount\": %d}".formatted(item, amount);
    }

    private ResultActions send(String path, String body) throws Exception {
        return send(path, UUID.randomUUID(), body);
    }

    private ResultActions send(String path, UUID key, String body) throws Exception {
        return mvc.perform(post("/api/farm" + path)
            .with(user(userId))
            .with(csrf())
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultMatcher refusal(String code) {
        return jsonPath("$.error.code").value(code);
    }

    /** Moves everything the farm is waiting for closer. */
    private void letTimePass(String interval) {
        db.sql("""
            UPDATE casino_farm_crops
            SET planted_at = planted_at - CAST(? AS interval), ready_at = ready_at - CAST(? AS interval)
            """).params(interval, interval).update();
        db.sql("UPDATE casino_farms SET building_ends_at = building_ends_at - CAST(? AS interval)")
            .param(interval)
            .update();
    }

    private void startWith(int chips) {
        db.sql("UPDATE casino_players SET chips = ?").param(chips).update();
    }

    private void ownFarm(int plots) {
        db.sql("INSERT INTO casino_farms (user_id, plots, created_at) VALUES (?, ?, now())")
            .params(userId, plots)
            .update();
    }

    private void own(String item, int amount) {
        db.sql("INSERT INTO casino_farm_items (user_id, item, amount) VALUES (?, ?, ?)")
            .params(userId, item, amount)
            .update();
    }

    private int items(String item) {
        return db
            .sql("SELECT amount FROM casino_farm_items WHERE item = ?")
            .param(item)
            .query(Integer.class)
            .single();
    }

    private int chips() {
        return db.sql("SELECT chips FROM casino_players").query(Integer.class).single();
    }

    private int count(String table) {
        return db.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }

    private List<String> ledgerKinds() {
        return db.sql("SELECT kind FROM casino_ledger ORDER BY id").query(String.class).list();
    }
}
