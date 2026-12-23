package com.necocasino.wallet;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.necocasino.BotDatabase;
import com.necocasino.FakeDiscord;
import com.necocasino.IntegrationTest;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Points and chips change hands exactly once, within the rules, or not at all. */
@IntegrationTest
class ExchangeTest {

    private static final String BUY = "/api/wallet/buy";
    private static final String CASH_OUT = "/api/wallet/cash-out";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private BotDatabase bot;

    @BeforeEach
    void setUp() {
        db.sql("TRUNCATE casino_players, casino_ledger, casino_idempotency_keys").update();
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, created_at, profile_updated_at)
                VALUES (?, 'Manu', '', now(), now())
                """)
            .param(FakeDiscord.USER_ID)
            .update();
    }

    @Test
    void buysChips() throws Exception {
        startWith(340, 0);

        exchange(BUY, 50)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.wallet.chips").value(5000))
            .andExpect(jsonPath("$.wallet.points").value(290))
            .andExpect(jsonPath("$.entry.kind").value("buy"))
            .andExpect(jsonPath("$.entry.chipsDelta").value(5000))
            .andExpect(jsonPath("$.entry.pointsDelta").value(-50));

        assertThat(bot.points()).isEqualTo(290);
        assertThat(bot.gambledPoints()).isEqualTo(50);
    }

    @Test
    void cashesOutWithoutTouchingTheLifetimeCounters() throws Exception {
        startWith(10, 4000);

        exchange(CASH_OUT, 20)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.wallet.chips").value(1000))
            .andExpect(jsonPath("$.wallet.points").value(30))
            .andExpect(jsonPath("$.wallet.exchange.cashOut.usedPoints").value(20))
            .andExpect(jsonPath("$.wallet.exchange.cashOut.remainingPoints").value(80))
            .andExpect(jsonPath("$.wallet.exchange.cashOut.maxPoints").value(6))
            .andExpect(jsonPath("$.entry.chipsDelta").value(-3000));

        assertThat(bot.points()).isEqualTo(30);
        assertThat(bot.gambledPoints()).isZero();
        assertThat(bot.historicalPoints()).isZero();
    }

    @Test
    void answersARepeatedKeyWithTheFirstResponse() throws Exception {
        startWith(100, 0);
        UUID key = UUID.randomUUID();

        String first = exchange(BUY, 10, key).andReturn().getResponse().getContentAsString();
        String second = exchange(BUY, 10, key).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(bot.points()).isEqualTo(90);
        assertThat(ledgerRows()).isEqualTo(1);
    }

    @Test
    void refusesAKeyReusedForAnotherRequest() throws Exception {
        startWith(100, 10_000);
        UUID key = UUID.randomUUID();
        exchange(BUY, 10, key);

        expectRefusal(exchange(BUY, 11, key), 409, "idempotency_key_reused");
        expectRefusal(exchange(CASH_OUT, 10, key), 409, "idempotency_key_reused");
        assertThat(ledgerRows()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
            "/api/wallet/buy, 5, 0, 6, 409, insufficient_points",
            "/api/wallet/buy, -5, 0, 1, 409, insufficient_points",
            "/api/wallet/cash-out, 0, 1499, 10, 409, insufficient_chips",
            "/api/wallet/cash-out, 0, 100000, 101, 409, cash_out_limit_reached",
            "/api/wallet/buy, 5, 2147483600, 1, 422, invalid_amount"})
    void movesNothingWhenTheBalanceOrTheLimitFallsShort(
        String path, int points, int chips, int amount, int status, String code) throws Exception {
        startWith(points, chips);

        expectRefusal(exchange(path, amount), status, code);

        assertThat(bot.points()).isEqualTo(points);
        assertThat(chips()).isEqualTo(chips);
        assertThat(ledgerRows()).isZero();
    }

    @Test
    void blocksAnExcludedPlayerBothWays() throws Exception {
        startWith(100, 10_000);
        bot.exclude();

        expectRefusal(exchange(BUY, 1), 403, "excluded");
        expectRefusal(exchange(CASH_OUT, 1), 403, "excluded");
        mvc
            .perform(get("/api/wallet").with(user(FakeDiscord.USER_ID)))
            .andExpect(jsonPath("$.exchange.excluded").value(true));
    }

    @Test
    void countsTodaysCashOutsFromEveryGuildAndForgetsYesterdays() throws Exception {
        startWith(0, 100_000);
        Instant midnight = CashOutWindow.at(Instant.now(), ZoneId.of("Europe/Madrid")).startsAt();
        recordCashOut("another-guild", 90, midnight);
        recordCashOut(FakeDiscord.GUILD_ID, 100, midnight.minus(Duration.ofSeconds(1)));

        expectRefusal(exchange(CASH_OUT, 11), 409, "cash_out_limit_reached");
        exchange(CASH_OUT, 10).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({
            "{\"points\": 0}, 422, invalid_amount",
            "{\"points\": 21474837}, 422, invalid_amount",
            "{\"points\": 4294967297}, 422, invalid_amount",
            "{\"points\": 1.5}, 400, invalid_body",
            "{}, 400, invalid_body"})
    void refusesAnAmountThatIsNotWholePoints(String body, int status, String code) throws Exception {
        startWith(100, 0);

        expectRefusal(send(BUY, body, UUID.randomUUID().toString()), status, code);
    }

    @Test
    void refusesAWriteWithoutAUsableKey() throws Exception {
        startWith(100, 0);

        expectRefusal(send(BUY, "{\"points\": 1}", "not-a-uuid"), 400, "invalid_body");
        expectRefusal(send(BUY, "{\"points\": 1}", ""), 400, "invalid_body");
        assertThat(bot.points()).isEqualTo(100);
    }

    @Test
    void neverSpendsTheSamePointsTwiceInARace() throws Exception {
        startWith(30, 0);

        List<Integer> statuses = race(20, () -> exchange(BUY, 10));

        assertThat(statuses).filteredOn(status -> status == 200).hasSize(3);
        assertThat(bot.points()).isZero();
        assertThat(chips()).isEqualTo(3000);
        assertThat(ledgerRows()).isEqualTo(3);
    }

    @Test
    void neverPassesTheDailyLimitInARace() throws Exception {
        startWith(0, 1_000_000);

        List<Integer> statuses = race(20, () -> exchange(CASH_OUT, 30));

        assertThat(statuses).filteredOn(status -> status == 200).hasSize(3);
        assertThat(bot.points()).isEqualTo(90);
    }

    @Test
    void appliesADoubleClickOnce() throws Exception {
        startWith(100, 0);
        UUID key = UUID.randomUUID();

        assertThat(race(10, () -> exchange(BUY, 10, key))).containsOnly(200);
        assertThat(bot.points()).isEqualTo(90);
    }

    private void startWith(int points, int chips) {
        bot.resetTo(FakeDiscord.USER_ID, points);
        db.sql("UPDATE casino_players SET chips = ?").param(chips).update();
    }

    private ResultActions exchange(String path, int points) throws Exception {
        return exchange(path, points, UUID.randomUUID());
    }

    private ResultActions exchange(String path, int points, UUID key) throws Exception {
        return send(path, "{\"points\": " + points + "}", key.toString());
    }

    private ResultActions send(String path, String body, String key) throws Exception {
        return mvc.perform(post(path)
            .with(user(FakeDiscord.USER_ID))
            .with(csrf())
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void expectRefusal(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.error.code").value(code));
    }

    private void recordCashOut(String guildId, int points, Instant at) {
        db.sql(
            """
                INSERT INTO casino_ledger (user_id, guild_id, kind, chips_delta, points_delta, created_at)
                VALUES (?, ?, 'cash_out', 0, ?, ?)
                """)
            .params(FakeDiscord.USER_ID, guildId, points, at.atOffset(ZoneOffset.UTC))
            .update();
    }

    private int chips() {
        return db.sql("SELECT chips FROM casino_players").query(Integer.class).single();
    }

    private int ledgerRows() {
        return db.sql("SELECT count(*) FROM casino_ledger").query(Integer.class).single();
    }

    private List<Integer> race(int attempts, Attempt attempt) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(attempts)) {
            List<Future<Integer>> running = new ArrayList<>();

            for (int i = 0; i < attempts; i++) {
                running.add(executor.submit(() -> attempt.run().andReturn().getResponse().getStatus()));
            }

            List<Integer> statuses = new ArrayList<>();

            for (Future<Integer> result : running) {
                statuses.add(result.get());
            }

            return statuses;
        }
    }

    /** One of the requests in a race. */
    @FunctionalInterface
    private interface Attempt {

        ResultActions run() throws Exception;
    }
}
