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
import org.junit.jupiter.params.provider.ValueSource;

import com.necocasino.BotDatabase;
import com.necocasino.FakeDiscord;
import com.necocasino.IntegrationTest;
import com.necocasino.Race;
import com.necocasino.idempotency.IdempotencyService;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Points and chips change hands exactly once, within the rules, or not at all. Each test plays as a new player. */
@IntegrationTest
class ExchangeTest {

    private static final String BUY = "/api/wallet/buy";
    private static final String CASH_OUT = "/api/wallet/cash-out";

    private final String userId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private BotDatabase bot;

    @Autowired
    private ExchangeService exchangeService;

    @Autowired
    private IdempotencyService idempotencyService;

    @BeforeEach
    void setUp() {
        db.sql("TRUNCATE casino_players, casino_ledger, casino_idempotency_keys").update();
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, created_at, profile_updated_at)
                VALUES (?, 'Manu', '', now(), now())
                """)
            .param(userId)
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
    void keepsAnAnswerForADay() throws Exception {
        startWith(100, 0);
        UUID key = UUID.randomUUID();
        exchange(BUY, 10, key);

        letKeysAge(Duration.ofHours(23));
        idempotencyService.prune();
        exchange(BUY, 10, key).andExpect(status().isOk());
        assertThat(bot.points()).isEqualTo(90);

        letKeysAge(Duration.ofHours(25));
        idempotencyService.prune();
        assertThat(keys()).isZero();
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
            .perform(get("/api/wallet").with(user(userId)))
            .andExpect(jsonPath("$.exchange.excluded").value(true));
    }

    @Test
    void keepsTheChipsOfAPlayerTheBotHasNeverSeen() throws Exception {
        startWith(0, 1000);
        bot.forgetEveryone();

        mvc
            .perform(get("/api/wallet").with(user(userId)))
            .andExpect(jsonPath("$.points").value(0))
            .andExpect(jsonPath("$.exchange.cashOut.maxPoints").value(0));
        expectRefusal(exchange(CASH_OUT, 6), 409, "no_bot_account");
        assertThat(chips()).isEqualTo(1000);
        assertThat(ledgerRows()).isZero();
    }

    @Test
    void givesUpOnPointsThatSomeoneElseHolds() throws Exception {
        startWith(100, 0);

        expectRefusal(bot.whileHoldingThePoints(() -> exchange(BUY, 10)), 503, "unavailable");

        assertThat(bot.points()).isEqualTo(100);
        assertThat(chips()).isZero();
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
    void refusesABodyLargerThanAnyTheSiteSends() throws Exception {
        startWith(100, 0);

        expectRefusal(send(BUY, "{\"points\": 1}" + " ".repeat(16 * 1024), UUID.randomUUID().toString()), 400,
            "invalid_body");
        assertThat(bot.points()).isEqualTo(100);
    }

    @ParameterizedTest
    @ValueSource(strings = {BUY, CASH_OUT})
    void slowsDownAPlayerWhoExchangesTooOften(String path) throws Exception {
        List<Integer> statuses = new ArrayList<>();

        for (int i = 0; i < 15; i++) {
            statuses.add(exchange(path, 0).andReturn().getResponse().getStatus());
        }

        assertThat(statuses.subList(0, 10)).containsOnly(422);
        assertThat(statuses).contains(429);
    }

    @Test
    void neverSpendsTheSamePointsTwiceInARace() throws Exception {
        startWith(30, 0);

        int accepted = Race.run(20, () -> exchangeService.buy(userId, UUID.randomUUID(), 10));

        assertThat(accepted).isEqualTo(3);
        assertThat(bot.points()).isZero();
        assertThat(chips()).isEqualTo(3000);
        assertThat(ledgerRows()).isEqualTo(3);
    }

    @Test
    void neverPassesTheDailyLimitInARace() throws Exception {
        startWith(0, 1_000_000);

        int accepted = Race.run(20, () -> exchangeService.cashOut(userId, UUID.randomUUID(), 30));

        assertThat(accepted).isEqualTo(3);
        assertThat(bot.points()).isEqualTo(90);
    }

    @Test
    void appliesADoubleClickOnce() throws Exception {
        startWith(100, 0);
        UUID key = UUID.randomUUID();

        assertThat(Race.run(10, () -> exchangeService.buy(userId, key, 10))).isEqualTo(10);
        assertThat(bot.points()).isEqualTo(90);
    }

    private void startWith(int points, int chips) {
        bot.resetTo(userId, points);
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
            .with(user(userId))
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
            .params(userId, guildId, points, at.atOffset(ZoneOffset.UTC))
            .update();
    }

    private void letKeysAge(Duration age) {
        db.sql("UPDATE casino_idempotency_keys SET created_at = ?")
            .param(Instant.now().minus(age).atOffset(ZoneOffset.UTC))
            .update();
    }

    private int keys() {
        return db.sql("SELECT count(*) FROM casino_idempotency_keys").query(Integer.class).single();
    }

    private int chips() {
        return db.sql("SELECT chips FROM casino_players").query(Integer.class).single();
    }

    private int ledgerRows() {
        return db.sql("SELECT count(*) FROM casino_ledger").query(Integer.class).single();
    }
}
