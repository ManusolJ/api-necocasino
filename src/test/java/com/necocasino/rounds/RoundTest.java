package com.necocasino.rounds;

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

import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.jayway.jsonpath.JsonPath;

import com.necocasino.FakeCoin;
import com.necocasino.IntegrationTest;
import com.necocasino.TurnGame;
import com.necocasino.error.ApiException;

import java.time.Duration;
import java.time.Instant;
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

/** A round charges and pays exactly once, however it ends. Each test plays as a new player. */
@IntegrationTest
class RoundTest {

    private static final String COIN_TOSS = "coin_toss";
    private static final String HEADS = "{\"call\": \"heads\"}";
    private static final ObjectNode NO_INPUT = JsonNodeFactory.instance.objectNode();

    private final String userId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private FakeCoin coin;

    @Autowired
    private RoundSweep roundSweep;

    @Autowired
    private RoundService roundService;

    @BeforeEach
    void setUp() {
        db.sql(
            """
                INSERT INTO casino_games
                VALUES ('test_turns', 'Turnos', '', '', 'chance', 'medium', 1, 1, 100, 50000, false, now())
                ON CONFLICT DO NOTHING
                """)
            .update();
        addPlayer(userId, 1000);
    }

    @Test
    void paysAWonTossAndRecordsBothMovements() throws Exception {
        coin.landOnHeads();

        String response = body(open(COIN_TOSS, 101, HEADS).andExpect(status().isOk()));

        assertThat(JsonPath.<String>read(response, "$.round.state")).isEqualTo("settled");
        assertThat(JsonPath.<Integer>read(response, "$.round.prizeChips")).isEqualTo(196);
        assertThat(JsonPath.<String>read(response, "$.round.view.side")).isEqualTo("heads");
        assertThat(JsonPath.<Integer>read(response, "$.chips")).isEqualTo(1095);
        assertThat(chips()).isEqualTo(1095);
        mvc
            .perform(get("/api/history?group=rounds").with(user(userId)))
            .andExpect(jsonPath("$.entries[0].kind").value("round_prize"))
            .andExpect(jsonPath("$.entries[0].chipsDelta").value(196))
            .andExpect(jsonPath("$.entries[0].game").value(COIN_TOSS))
            .andExpect(jsonPath("$.entries[1].kind").value("round_charge"))
            .andExpect(jsonPath("$.entries[1].chipsDelta").value(-101))
            .andExpect(jsonPath("$.entries[1].roundId").value(JsonPath.<Integer>read(response, "$.round.id")));
    }

    @Test
    void recordsNoPrizeForALostToss() throws Exception {
        coin.landOnTails();

        open(COIN_TOSS, 100, HEADS)
            .andExpect(jsonPath("$.round.state").value("settled"))
            .andExpect(jsonPath("$.round.prizeChips").value(0))
            .andExpect(jsonPath("$.chips").value(900));

        assertThat(movements()).containsExactly(-100);
    }

    @ParameterizedTest
    @CsvSource({
            "100000, coin_toss, 99, 422, entry_out_of_range",
            "100000, coin_toss, 50001, 422, entry_out_of_range",
            "100000, coin_toss, 4294967396, 422, entry_out_of_range",
            "149, coin_toss, 150, 409, insufficient_chips",
            "1000, roulette, 100, 404, game_not_found"})
    void movesNothingWhenTheEntryIsRefused(
        int chips, String kind, long entryChips, int status, String code) throws Exception {
        db.sql("UPDATE casino_players SET chips = ? WHERE user_id = ?").params(chips, userId).update();

        expectRefusal(open(kind, entryChips, HEADS), status, code);

        assertThat(chips()).isEqualTo(chips);
        assertThat(movements()).isEmpty();
        assertThat(rounds()).isZero();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/api/games/coin_toss/rounds | {\"entryChips\": 100}",
            "/api/games/coin_toss/rounds | {\"entryChips\": 100, \"input\": null}",
            "/api/games/coin_toss/rounds | {\"entryChips\": 100, \"input\": \"heads\"}",
            "/api/rounds/1/actions | {\"action\": \"stand\", \"input\": {}}"})
    void refusesAMalformedBody(String path, String body) throws Exception {
        expectRefusal(send(path, body, UUID.randomUUID()), 400, "invalid_body");
    }

    @Test
    void answersARepeatedKeyWithTheFirstToss() throws Exception {
        UUID key = UUID.randomUUID();
        coin.landOnHeads();
        String first = body(open(COIN_TOSS, 100, HEADS, key));
        coin.landOnTails();
        String second = body(open(COIN_TOSS, 100, HEADS, key));

        assertThat(JsonPath.<Object>read(second, "$")).isEqualTo(JsonPath.<Object>read(first, "$"));
        assertThat(rounds()).isEqualTo(1);
        expectRefusal(open(COIN_TOSS, 100, "{\"call\": \"tails\"}", key), 409, "idempotency_key_reused");
    }

    @Test
    void playsARoundWithTurnsToItsPrize() throws Exception {
        int round = openTurns();

        act(round, 0, "double")
            .andExpect(jsonPath("$.round.state").value("open"))
            .andExpect(jsonPath("$.round.seq").value(1))
            .andExpect(jsonPath("$.round.stakedChips").value(200))
            .andExpect(jsonPath("$.round.prizeChips").isEmpty())
            .andExpect(jsonPath("$.round.view.doubles").value(1))
            .andExpect(jsonPath("$.round.view.hidden").doesNotExist())
            .andExpect(jsonPath("$.chips").value(800));
        act(round, 1, "stand")
            .andExpect(jsonPath("$.round.state").value("settled"))
            .andExpect(jsonPath("$.chips").value(1200));

        assertThat(movements()).containsExactly(-100, -100, 400);
        assertThat(actions(round)).containsExactly("double", "stand");
        expectRefusal(act(round, 2, "stand"), 409, "round_settled")
            .andExpect(jsonPath("$.round.prizeChips").value(400));
    }

    @Test
    void answersARepeatedMoveWithTheFirstResponse() throws Exception {
        String path = "/api/rounds/" + openTurns() + "/actions";
        UUID key = UUID.randomUUID();

        String first = body(send(path, action(0, "double"), key).andExpect(status().isOk()));
        String second = body(send(path, action(0, "double"), key).andExpect(status().isOk()));

        assertThat(JsonPath.<Object>read(second, "$")).isEqualTo(JsonPath.<Object>read(first, "$"));
        assertThat(movements()).containsExactly(-100, -100);
    }

    @Test
    void refusesAMoveBasedOnAnOldRound() throws Exception {
        int round = openTurns();
        act(round, 0, "double");

        expectRefusal(act(round, 0, "double"), 409, "round_out_of_sync")
            .andExpect(jsonPath("$.round.seq").value(1));
        assertThat(chips()).isEqualTo(800);
    }

    @Test
    void leavesTheRoundAsItWasWhenAMoveIsRefused() throws Exception {
        int round = openTurns();
        db.sql("UPDATE casino_players SET chips = 99 WHERE user_id = ?").param(userId).update();

        expectRefusal(act(round, 0, "double"), 409, "insufficient_chips");
        expectRefusal(act(round, 0, "fold"), 422, "action_not_allowed");

        openRound(TurnGame.KIND)
            .andExpect(jsonPath("$.round.seq").value(0))
            .andExpect(jsonPath("$.round.stakedChips").value(100));
    }

    @Test
    void givesThePlayerMoreTimeAfterEachMove() throws Exception {
        int round = openTurns();
        db.sql("UPDATE casino_rounds SET expires_at = opened_at + interval '1 minute' WHERE id = ?")
            .param(round)
            .update();

        String response = body(act(round, 0, "double"));

        assertThat(Instant.parse(JsonPath.<String>read(response, "$.round.expiresAt")))
            .isAfter(Instant.parse(JsonPath.<String>read(response, "$.round.openedAt")).plus(Duration.ofMinutes(9)));
    }

    @Test
    void hidesARoundFromEveryoneElse() throws Exception {
        int round = openTurns();
        String stranger = UUID.randomUUID().toString();
        addPlayer(stranger, 1000);

        expectRefusal(
            mvc.perform(write("/api/rounds/" + round + "/actions", action(0, "stand"), UUID.randomUUID())
                .with(user(stranger))),
            404,
            "round_not_found");
    }

    @Test
    void keepsOneRoundOpenPerGame() throws Exception {
        int round = openTurns();

        expectRefusal(open(TurnGame.KIND, 100, "{}"), 409, "round_already_open");
        open(COIN_TOSS, 100, HEADS).andExpect(status().isOk());
        openRound(TurnGame.KIND).andExpect(jsonPath("$.round.id").value(round));
        openRound(COIN_TOSS).andExpect(status().isOk()).andExpect(jsonPath("$.round").isEmpty());
    }

    @Test
    void settlesALeftRoundBeforeTheNextRequest() throws Exception {
        int first = openTurns();
        letExpire(first);
        expectRefusal(act(first, 0, "stand"), 409, "round_settled")
            .andExpect(jsonPath("$.round.prizeChips").value(100));

        int second = openTurns();
        letExpire(second);
        letExpire(openTurns());
        openRound(TurnGame.KIND).andExpect(status().isOk()).andExpect(jsonPath("$.round").isEmpty());

        assertThat(movements()).containsExactly(-100, 100, -100, 100, -100, 100);
    }

    @Test
    void leavesARoundThePlayerCameBackTo() throws Exception {
        roundService.expire(userId, openTurns());

        assertThat(movements()).containsExactly(-100);
    }

    @Test
    void settlesALeftRoundOnceHoweverManyTry() throws Exception {
        letExpire(openTurns());

        race(10, () -> roundSweep.settleExpired());

        assertThat(movements()).containsExactly(-100, 100);
        assertThat(chips()).isEqualTo(1000);
    }

    @Test
    void goesOnWithTheRestWhenARoundCannotBeSettled() throws Exception {
        String unlucky = UUID.randomUUID().toString();
        addPlayer(unlucky, 0);
        db.sql(
            """
                INSERT INTO casino_rounds (user_id, game, state, data, staked_chips, opened_at, expires_at)
                VALUES (?, 'coin_toss', 'open', '{}', 100, 'epoch', 'epoch')
                """)
            .param(unlucky)
            .update();
        letExpire(openTurns());

        roundSweep.settleExpired();
        db.sql("DELETE FROM casino_rounds WHERE user_id = ?").param(unlucky).update();

        assertThat(chips()).isEqualTo(1000);
    }

    @Test
    void opensOneOfManyRoundsAtOnce() throws Exception {
        int accepted =
            race(20, () -> roundService.open(userId, UUID.randomUUID(), TurnGame.KIND, 100, NO_INPUT));

        assertThat(accepted).isEqualTo(1);
        assertThat(movements()).containsExactly(-100);
    }

    @Test
    void appliesOneOfManyMovesAtOnce() throws Exception {
        int round = openTurns();

        int accepted =
            race(20, () -> roundService.act(userId, UUID.randomUUID(), round, 0, "double", NO_INPUT));

        assertThat(accepted).isEqualTo(1);
        assertThat(movements()).containsExactly(-100, -100);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/games/unknown/rounds", "/api/rounds/0/actions"})
    void slowsDownOnePlayerAndNobodyElse(String path) throws Exception {
        String body = "{\"entryChips\": 100, \"seq\": 0, \"action\": \"stand\", \"input\": {}}";
        String other = UUID.randomUUID().toString();
        addPlayer(other, 0);
        List<Integer> statuses = new ArrayList<>();

        for (int i = 0; i < 30; i++) {
            statuses.add(send(path, body, UUID.randomUUID()).andReturn().getResponse().getStatus());
        }

        assertThat(statuses).startsWith(404, 404, 404, 404, 404).contains(429);
        mvc.perform(write(path, body, UUID.randomUUID()).with(user(other))).andExpect(status().isNotFound());
    }

    private void addPlayer(String id, int chips) {
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, chips, created_at, profile_updated_at)
                VALUES (?, 'Manu', '', ?, now(), now())
                """)
            .params(id, chips)
            .update();
    }

    private int openTurns() throws Exception {
        return JsonPath.read(body(open(TurnGame.KIND, 100, "{}").andExpect(status().isOk())), "$.round.id");
    }

    private void letExpire(int roundId) {
        db.sql("UPDATE casino_rounds SET expires_at = opened_at WHERE id = ?").param(roundId).update();
    }

    private ResultActions open(String kind, long entryChips, String input) throws Exception {
        return open(kind, entryChips, input, UUID.randomUUID());
    }

    private ResultActions open(String kind, long entryChips, String input, UUID key) throws Exception {
        return send("/api/games/" + kind + "/rounds", opening(entryChips, input), key);
    }

    private ResultActions act(int roundId, int seq, String action) throws Exception {
        return send("/api/rounds/" + roundId + "/actions", action(seq, action), UUID.randomUUID());
    }

    private ResultActions openRound(String kind) throws Exception {
        return mvc.perform(get("/api/games/" + kind + "/rounds/open").with(user(userId)));
    }

    private ResultActions send(String path, String body, UUID key) throws Exception {
        return mvc.perform(write(path, body, key).with(user(userId)));
    }

    private MockHttpServletRequestBuilder write(
        String path, String body, UUID key) {
        return post(path)
            .with(csrf())
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    }

    private String opening(long entryChips, String input) {
        return "{\"entryChips\": " + entryChips + ", \"input\": " + input + "}";
    }

    private String action(int seq, String action) {
        return "{\"seq\": " + seq + ", \"action\": \"" + action + "\", \"input\": {}}";
    }

    private ResultActions expectRefusal(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.error.code").value(code));
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private int chips() {
        return db.sql("SELECT chips FROM casino_players WHERE user_id = ?").param(userId).query(Integer.class).single();
    }

    private int rounds() {
        return db
            .sql("SELECT count(*) FROM casino_rounds WHERE user_id = ?")
            .param(userId)
            .query(Integer.class)
            .single();
    }

    private List<String> actions(int roundId) {
        return db
            .sql("SELECT action FROM casino_round_actions WHERE round_id = ? ORDER BY seq")
            .param(roundId)
            .query(String.class)
            .list();
    }

    private List<Integer> movements() {
        return db
            .sql("SELECT chips_delta FROM casino_ledger WHERE user_id = ? ORDER BY id")
            .param(userId)
            .query(Integer.class)
            .list();
    }

    /** Runs the same thing many times at once, and tells how many weren't refused. */
    private int race(int attempts, Runnable attempt) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(attempts)) {
            List<Future<Boolean>> running = new ArrayList<>();

            for (int i = 0; i < attempts; i++) {
                running.add(executor.submit(() -> isAccepted(attempt)));
            }

            int accepted = 0;

            for (Future<Boolean> result : running) {
                accepted += result.get() ? 1 : 0;
            }

            return accepted;
        }
    }

    private boolean isAccepted(Runnable attempt) {
        try {
            attempt.run();

            return true;
        } catch (ApiException ex) {
            return false;
        }
    }
}
