package com.necocasino.players;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.necocasino.BotDatabase;
import com.necocasino.IntegrationTest;
import com.necocasino.Race;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What admins see and change of a player. That a blocked one can't come in is in LoginTest. */
@IntegrationTest
class AdminPlayerTest {

    private static final String PLAYERS = "/api/admin/players";
    private static final String REASON = "{\"reason\": \"Trampas\"}";

    private final String userId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private BotDatabase bot;

    @Autowired
    private AdminPlayerService adminPlayerService;

    @BeforeEach
    void setUp() {
        db.sql("TRUNCATE casino_players, casino_ledger, casino_idempotency_keys, casino_admin_actions").update();
        addPlayer(userId, "Ángel", 1000, 1);
        addPlayer(IntegrationTest.ADMIN_ID, "Neco", 50, 31);
        bot.resetTo(userId, 100);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "'' | Ángel, Neco, Zoe",
            "?sort=chips | Zoe, Ángel, Neco",
            "?sort=recent | Neco, Zoe, Ángel",
            "?q=ANGEL | Ángel",
            "?q=e&sort=name | Ángel, Neco, Zoe",
            "?q=" + IntegrationTest.ADMIN_ID + " | Neco",
            "?q=5555 | ''"})
    void findsPlayersByNameOrId(String query, String names) throws Exception {
        addPlayer("zoe", "Zoe", 5000, 3);
        List<String> expected = names.isEmpty() ? List.of() : List.of(names.split(", "));

        read(query)
            .andExpect(jsonPath("$.players[*].displayName").value(equalTo(expected)))
            .andExpect(jsonPath("$.total").value(expected.size()));
    }

    @Test
    void countsTheOnesThatDoNotFitInTheList() throws Exception {
        read("?limit=1").andExpect(jsonPath("$.players.length()").value(1)).andExpect(jsonPath("$.total").value(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?sort=points", "?limit=0", "?limit=51"})
    void refusesAListItDoesNotHave(String query) throws Exception {
        expectRefusal(read(query), 400, "invalid_query");
    }

    @Test
    void showsAnAccountWithWhatIsOpen() throws Exception {
        int round = db
            .sql(
                """
                    INSERT INTO casino_rounds (user_id, game, state, data, staked_chips, opened_at, expires_at)
                    VALUES (?, 'blackjack', 'open', '{"dealer": ["AS", "KS"]}', 500, now(), now() + interval '1 hour')
                    RETURNING id
                    """)
            .param(userId)
            .query(Integer.class)
            .single();

        read("/" + userId)
            .andExpect(jsonPath("$.id").value(userId))
            .andExpect(jsonPath("$.admin").value(false))
            .andExpect(jsonPath("$.blocked").value(false))
            .andExpect(jsonPath("$.lastLoginAt").value("1970-01-01T00:00:00Z"))
            .andExpect(jsonPath("$.lastSeenAt").value("2026-12-01T00:00:00Z"))
            .andExpect(jsonPath("$.wallet.chips").value(1000))
            .andExpect(jsonPath("$.wallet.points").value(100))
            .andExpect(jsonPath("$.openRounds[0].id").value(round))
            .andExpect(jsonPath("$.openRounds[0].gameName").value("Blackjack"))
            .andExpect(jsonPath("$.openRounds[0].stakedChips").value(500))
            .andExpect(jsonPath("$.openRounds[0].data").doesNotExist());
        read("/" + IntegrationTest.ADMIN_ID).andExpect(jsonPath("$.admin").value(true));

        db.sql("DELETE FROM casino_rounds WHERE id = ?").param(round).update();
    }

    @Test
    void givesAndTakesAndSaysWhoDidIt() throws Exception {
        adjust(-300, 25)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.wallet.chips").value(700))
            .andExpect(jsonPath("$.wallet.points").value(125))
            .andExpect(jsonPath("$.wallet.exchange.cashOut.usedPoints").value(0))
            .andExpect(jsonPath("$.wallet.dailyGift.claimed").value(false))
            .andExpect(jsonPath("$.actions[0].kind").value("adjustment"))
            .andExpect(jsonPath("$.actions[0].adminId").value(IntegrationTest.ADMIN_ID))
            .andExpect(jsonPath("$.actions[0].adminName").value("Neco"))
            .andExpect(jsonPath("$.actions[0].chipsDelta").value(-300))
            .andExpect(jsonPath("$.actions[0].pointsDelta").value(25))
            .andExpect(jsonPath("$.actions[0].reason").value("Un error"));

        assertThat(chips()).isEqualTo(700);
        assertThat(bot.points()).isEqualTo(125);
        assertThat(bot.historicalPoints()).isZero();
        read("/" + userId + "/history")
            .andExpect(jsonPath("$.entries.length()").value(1))
            .andExpect(jsonPath("$.entries[0].kind").value("adjustment"))
            .andExpect(jsonPath("$.entries[0].chipsDelta").value(-300))
            .andExpect(jsonPath("$.entries[0].pointsDelta").value(25))
            .andExpect(jsonPath("$.entries[0].reason").doesNotExist());
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0, 422, invalid_amount",
            "1000001, 0, 422, invalid_amount",
            "0, -1000001, 422, invalid_amount",
            "4294967297, 0, 422, invalid_amount",
            "-1001, 5, 409, insufficient_chips",
            "5, -101, 409, insufficient_points"})
    void movesNothingWhenItCannotMoveBoth(long chips, long points, int status, String code) throws Exception {
        expectRefusal(adjust(chips, points), status, code);

        expectNothingMoved();
    }

    @Test
    void refusesChipsThatDoNotFitInTheBalance() throws Exception {
        db.sql("UPDATE casino_players SET chips = 2147483647 WHERE user_id = ?").param(userId).update();

        expectRefusal(adjust(1, 0), 422, "invalid_amount");
    }

    @Test
    void refusesPointsForAPlayerTheBotHasNeverSeen() throws Exception {
        bot.forgetEveryone();

        expectRefusal(adjust(5, 5), 409, "no_bot_account");
        assertThat(chips()).isEqualTo(1000);
        adjust(5, 0).andExpect(status().isOk()).andExpect(jsonPath("$.wallet.chips").value(1005));
    }

    @Test
    void appliesADoubleClickOnce() throws Exception {
        UUID key = UUID.randomUUID();

        assertThat(Race.run(10, () -> adjust(key, -100))).isEqualTo(10);

        assertThat(chips()).isEqualTo(900);
        assertThat(actions()).isEqualTo(1);
    }

    @Test
    void neverTakesMoreThanThereIsInARace() throws Exception {
        assertThat(Race.run(10, () -> adjust(UUID.randomUUID(), -300))).isEqualTo(3);

        assertThat(chips()).isEqualTo(100);
        assertThat(actions()).isEqualTo(3);
    }

    @Test
    void recordsEachBlockOnce() throws Exception {
        for (int i = 0; i < 2; i++) {
            block(userId).andExpect(status().isOk()).andExpect(jsonPath("$.blocked").value(true));
        }

        read("").andExpect(jsonPath("$.players[0].blocked").value(true));

        for (int i = 0; i < 2; i++) {
            write(delete(PLAYERS + "/" + userId + "/block"), REASON).andExpect(jsonPath("$.blocked").value(false));
        }

        read("/" + userId).andExpect(jsonPath("$.actions[*].kind").value(contains("unblock", "block")));
        assertThat(chips()).isEqualTo(1000);
    }

    @Test
    void neverBlocksAnAdmin() throws Exception {
        expectRefusal(block(IntegrationTest.ADMIN_ID), 409, "player_is_admin");

        read("/" + IntegrationTest.ADMIN_ID).andExpect(jsonPath("$.blocked").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\" \"", "\"a\\u0000b\""})
    void needsAReason(String reason) throws Exception {
        String body = "{\"chipsDelta\": 1, \"pointsDelta\": 0, \"reason\": " + reason + "}";

        expectRefusal(sendAdjustment(body), 400, "invalid_body");
        expectRefusal(write(put(PLAYERS + "/" + userId + "/block"), body), 400, "invalid_body");
        expectRefusal(write(delete(PLAYERS + "/" + userId + "/block"), body), 400, "invalid_body");
        expectNothingMoved();
    }

    @Test
    void limitsHowLongAReasonIs() throws Exception {
        for (int length : new int[]{200, 201}) {
            write(put(PLAYERS + "/" + userId + "/block"), "{\"reason\": \"" + "a".repeat(length) + "\"}")
                .andExpect(status().is(length == 200 ? 200 : 400));
        }
    }

    @Test
    void answers404ForSomeoneWhoHasNeverLoggedIn() throws Exception {
        expectRefusal(read("/nobody"), 404, "player_not_found");
        expectRefusal(read("/nobody/history"), 404, "player_not_found");
        expectRefusal(block("nobody"), 404, "player_not_found");
        expectRefusal(
            write(delete(PLAYERS + "/nobody/block"), REASON),
            404,
            "player_not_found");
        expectRefusal(
            write(
                post(PLAYERS + "/nobody/adjustments").header("Idempotency-Key", UUID.randomUUID()),
                "{\"chipsDelta\": 1, \"pointsDelta\": 0, \"reason\": \"Un error\"}"),
            404,
            "player_not_found");
    }

    @Test
    void refusesEveryoneElse() throws Exception {
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[]{
                get(PLAYERS), get(PLAYERS + "/" + userId), get(PLAYERS + "/" + userId + "/history"),
                post(PLAYERS + "/" + userId + "/adjustments"), put(PLAYERS + "/" + userId + "/block"),
                delete(PLAYERS + "/" + userId + "/block")}) {
            expectRefusal(mvc.perform(request.with(user(userId)).with(csrf())), 403, "not_admin");
        }
    }

    private void addPlayer(String id, String name, int chips, int seenOnDay) {
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, chips, created_at, profile_updated_at, last_seen_at)
                VALUES (?, ?, '', ?, 'epoch', 'epoch', make_timestamptz(2026, 12, ?, 0, 0, 0, 'UTC'))
                """)
            .params(id, name, chips, seenOnDay)
            .update();
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get(PLAYERS + path).with(user(IntegrationTest.ADMIN_ID)));
    }

    private ResultActions write(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(
            request
                .with(user(IntegrationTest.ADMIN_ID))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions block(String id) throws Exception {
        return write(put(PLAYERS + "/" + id + "/block"), REASON);
    }

    private ResultActions adjust(long chips, long points) throws Exception {
        return sendAdjustment(
            "{\"chipsDelta\": %d, \"pointsDelta\": %d, \"reason\": \"Un error\"}".formatted(chips, points));
    }

    private ResultActions sendAdjustment(String body) throws Exception {
        return write(
            post(PLAYERS + "/" + userId + "/adjustments").header("Idempotency-Key", UUID.randomUUID()),
            body);
    }

    private void adjust(UUID key, int chips) {
        adminPlayerService.adjust(IntegrationTest.ADMIN_ID, userId, key, chips, 0, "Un error");
    }

    private void expectRefusal(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.error.code").value(code));
    }

    private void expectNothingMoved() {
        assertThat(chips()).isEqualTo(1000);
        assertThat(bot.points()).isEqualTo(100);
        assertThat(actions()).isZero();
        assertThat(db.sql("SELECT count(*) FROM casino_ledger").query(Integer.class).single()).isZero();
    }

    private int chips() {
        return db
            .sql("SELECT chips FROM casino_players WHERE user_id = ?")
            .param(userId)
            .query(Integer.class)
            .single();
    }

    private int actions() {
        return db.sql("SELECT count(*) FROM casino_admin_actions").query(Integer.class).single();
    }
}
