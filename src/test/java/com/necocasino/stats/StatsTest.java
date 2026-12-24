package com.necocasino.stats;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.necocasino.FakeDiscord;
import com.necocasino.IntegrationTest;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Which rounds count, for whom, and what players get to see of each other. */
@IntegrationTest
class StatsTest {

    private static final String RIVAL_ID = "someone-else";
    private static final String HIDDEN_GAME = "test_hidden";
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private StatsRepository statsRepository;

    @BeforeEach
    void setUp() {
        db.sql("TRUNCATE casino_rounds, casino_round_actions, casino_ledger").update();
        addGame(HIDDEN_GAME, true);
        addPlayer(FakeDiscord.USER_ID, "Manu");
        addPlayer(RIVAL_ID, "Rival");
    }

    @Test
    void countsOnlyThePlayersSettledRoundsByWhatTheyGotBack() throws Exception {
        settle(FakeDiscord.USER_ID, "blackjack", 100, 250);
        settle(FakeDiscord.USER_ID, "blackjack", 200, 200);
        settle(FakeDiscord.USER_ID, "blackjack", 100, 0);
        settle(FakeDiscord.USER_ID, "blackjack", 100, 50);
        settle(RIVAL_ID, "blackjack", 100, 200);
        settle(RIVAL_ID, "coin_toss", 100, 195);
        play(FakeDiscord.USER_ID, "blackjack", "open", "{}", 100, null, null);
        play(FakeDiscord.USER_ID, "blackjack", "voided", "{}", 100, 0, NOW);

        read("/api/stats", FakeDiscord.USER_ID)
            .andExpect(jsonPath("$.games.length()").value(1))
            .andExpect(jsonPath("$.games[0].kind").value("blackjack"))
            .andExpect(jsonPath("$.games[0].name").value("Blackjack"))
            .andExpect(jsonPath("$.games[0].wins").value(1))
            .andExpect(jsonPath("$.games[0].losses").value(2))
            .andExpect(jsonPath("$.games[0].pushes").value(1));
    }

    @Test
    void showsAHiddenGameOnlyToAdmins() throws Exception {
        settle(FakeDiscord.USER_ID, HIDDEN_GAME, 100, 200);
        settle(IntegrationTest.ADMIN_ID, HIDDEN_GAME, 100, 200);

        read("/api/stats", FakeDiscord.USER_ID).andExpect(jsonPath("$.games").isEmpty());
        read("/api/stats", IntegrationTest.ADMIN_ID).andExpect(jsonPath("$.games[0].kind").value(HIDDEN_GAME));
        read("/api/leaderboards?game=" + HIDDEN_GAME, FakeDiscord.USER_ID).andExpect(status().isNotFound());
        read("/api/leaderboards?game=" + HIDDEN_GAME, IntegrationTest.ADMIN_ID).andExpect(status().isOk());
        assertThat(statsRepository.findStandings(null, NOW)).isEmpty();
    }

    @Test
    void addsUpTheRoundsSettledSinceTheWeekStarted() {
        settle(RIVAL_ID, "coin_toss", 100, 195);
        settle(RIVAL_ID, "blackjack", 200, 0);
        play(RIVAL_ID, "coin_toss", "settled", "{}", 100, 195, NOW.minusMillis(1));

        assertThat(statsRepository.findStandings(null, NOW))
            .containsExactly(new Standing(RIVAL_ID, "Rival", "avatar", 1, 1, 300));
        assertThat(statsRepository.findStandings("coin_toss", NOW))
            .containsExactly(new Standing(RIVAL_ID, "Rival", "avatar", 1, 0, 100));
    }

    @Test
    void leavesBlockedPlayersOut() {
        settle(RIVAL_ID, "coin_toss", 100, 195);
        db.sql("UPDATE casino_players SET blocked_at = now() WHERE user_id = ?").param(RIVAL_ID).update();

        assertThat(statsRepository.findStandings(null, NOW)).isEmpty();

        db.sql("UPDATE casino_players SET blocked_at = NULL WHERE user_id = ?").param(RIVAL_ID).update();
    }

    @ParameterizedTest
    @CsvSource({
            "over, 50, 1",
            "over, 49, 0",
            "under, 50, 1",
            "under, 51, 0"})
    void leavesTheSafestDiceBetsOutOfTheRatioButNotOutOfTheChips(String direction, int target, int counted) {
        String data = "{\"target\": " + target + ", \"direction\": \"" + direction + "\", \"roll\": 50}";
        play(RIVAL_ID, "dice", "settled", data, 100, 195, NOW);
        play(RIVAL_ID, "dice", "settled", data, 100, 0, NOW);

        assertThat(statsRepository.findStandings("dice", NOW))
            .containsExactly(new Standing(RIVAL_ID, "Rival", "avatar", counted, counted, 200));
    }

    @ParameterizedTest
    @CsvSource({"'[0, 1, 2, 3, 4, 5]', 1", "'[0, 1, 2, 3]', 0", "'[0, 1, 2, 3, 4, 5], \"code\": \"01234\"', 0"})
    void leavesTheRacesWithFewerHorsesOrWithFriendsOutOfTheRatioButNotOutOfTheChips(String horses, int counted) {
        addGame("horse_race", false);
        play(RIVAL_ID, "horse_race", "settled", "{\"horses\": " + horses + "}", 100, 390, NOW);

        assertThat(statsRepository.findStandings("horse_race", NOW))
            .containsExactly(new Standing(RIVAL_ID, "Rival", "avatar", counted, 0, 100));
    }

    @Test
    void leavesEveryRocketOutOfTheRatioButNotOutOfTheChips() {
        addGame("moon_rocket", false);
        String jumped = "{\"height\": 101, \"explosion\": 300, \"outcome\": \"jumped\"}";
        String exploded = "{\"height\": 150, \"explosion\": 150, \"outcome\": \"exploded\"}";
        play(RIVAL_ID, "moon_rocket", "settled", jumped, 100, 101, NOW);
        play(RIVAL_ID, "moon_rocket", "settled", exploded, 100, 0, NOW);

        assertThat(statsRepository.findStandings("moon_rocket", NOW))
            .containsExactly(new Standing(RIVAL_ID, "Rival", "avatar", 0, 0, 200));
    }

    @Test
    void marksEachPlayerOnThisWeeksLeaderboard() throws Exception {
        settle(FakeDiscord.USER_ID, "coin_toss", 300, 0);
        settle(RIVAL_ID, "coin_toss", 100, 195);
        play(RIVAL_ID, "coin_toss", "settled", "{}", 9000, 0, NOW.minus(8, ChronoUnit.DAYS));

        read("/api/leaderboards?by=chips", FakeDiscord.USER_ID)
            .andExpect(jsonPath("$.minRounds").value(20))
            .andExpect(jsonPath("$.resetsAt").isNotEmpty())
            .andExpect(jsonPath("$.entries[0].displayName").value("Manu"))
            .andExpect(jsonPath("$.entries[0].me").value(true))
            .andExpect(jsonPath("$.entries[1].me").value(false))
            .andExpect(jsonPath("$.me.rank").value(1));

        read("/api/leaderboards?by=chips", RIVAL_ID)
            .andExpect(jsonPath("$.entries[0].me").value(false))
            .andExpect(jsonPath("$.entries[1].me").value(true))
            .andExpect(jsonPath("$.me.rank").value(2))
            .andExpect(jsonPath("$.me.stakedChips").value(100));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?by=wins", "?game=coin_toss&by=chips", "?game=%00"})
    void refusesAnUnknownQuery(String query) throws Exception {
        read("/api/leaderboards" + query, FakeDiscord.USER_ID)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error.code").value("invalid_query"));
    }

    private ResultActions read(String path, String userId) throws Exception {
        return mvc.perform(get(path).with(user(userId)));
    }

    private void addPlayer(String userId, String displayName) {
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, created_at, profile_updated_at)
                VALUES (?, ?, 'avatar', now(), now())
                ON CONFLICT (user_id) DO UPDATE SET display_name = EXCLUDED.display_name, avatar_url = EXCLUDED.avatar_url
                """)
            .params(userId, displayName)
            .update();
    }

    private void addGame(String kind, boolean hidden) {
        db.sql(
            """
                INSERT INTO casino_games
                VALUES (?, 'Un juego', '', '', 'chance', 'medium', 1, 1, 100, 50000, false, now(), ?)
                ON CONFLICT DO NOTHING
                """)
            .params(kind, hidden)
            .update();
    }

    private void settle(String userId, String game, int stakedChips, int prizeChips) {
        play(userId, game, "settled", "{}", stakedChips, prizeChips, NOW);
    }

    private void play(
        String userId, String game, String state, String data, int stakedChips, Integer prizeChips, Instant settledAt) {
        db.sql(
            """
                INSERT INTO casino_rounds
                    (user_id, game, state, data, staked_chips, prize_chips, opened_at, expires_at, settled_at)
                VALUES
                    (:userId, :game, :state, CAST(:data AS jsonb), :stakedChips, :prizeChips, now(), now() + interval '1 day',
                     :settledAt)
                """)
            .param("userId", userId)
            .param("game", game)
            .param("state", state)
            .param("data", data)
            .param("stakedChips", stakedChips)
            .param("prizeChips", prizeChips)
            .param("settledAt", settledAt == null ? null : settledAt.atOffset(ZoneOffset.UTC))
            .update();
    }
}
