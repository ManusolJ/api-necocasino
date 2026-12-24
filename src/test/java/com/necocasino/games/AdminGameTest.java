package com.necocasino.games;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.jayway.jsonpath.JsonPath;

import com.necocasino.IntegrationTest;
import com.necocasino.TurnGame;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The admin panel's side of the catalogue. Each test is undone when it ends, as the games are shared. */
@Transactional
@IntegrationTest
class AdminGameTest {

    private static final String GAME =
        """
            {"name": "Nuevo", "shortDescription": "Corta.", "description": "Larga.", "type": "skill", "risk": "high",
             "players": {"min": 2, "max": 4}, "minEntryChips": 200, "maxEntryChips": 3000,
             "featured": true, "hidden": false}
            """;

    private final String playerId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @BeforeEach
    void setUp() {
        db.sql("DELETE FROM casino_ledger").update();
        db.sql("DELETE FROM casino_round_actions").update();
        db.sql("DELETE FROM casino_rounds").update();
        db.sql("DELETE FROM casino_players").update();
        db.sql("DELETE FROM casino_games WHERE kind = ?").param(TurnGame.KIND).update();
        addPlayer(playerId);
    }

    @Test
    void tellsTheSiteWhoIsAnAdmin() throws Exception {
        addPlayer(IntegrationTest.ADMIN_ID);

        read("/api/me", IntegrationTest.ADMIN_ID).andExpect(jsonPath("$.admin").value(true));
        read("/api/me", playerId).andExpect(jsonPath("$.admin").value(false));
    }

    @Test
    void addsAGameWhoseRulesHaveNoRow() throws Exception {
        read("/api/admin/games", IntegrationTest.ADMIN_ID)
            .andExpect(jsonPath("$.missing").value(hasItem(TurnGame.KIND)));

        save(TurnGame.KIND, GAME).andExpect(status().isOk());

        read("/api/admin/games", IntegrationTest.ADMIN_ID)
            .andExpect(jsonPath("$.missing").value(not(hasItem(TurnGame.KIND))))
            .andExpect(jsonPath("$.games[0].kind").value(TurnGame.KIND));
        read("/api/games/" + TurnGame.KIND, playerId)
            .andExpect(jsonPath("$.name").value("Nuevo"))
            .andExpect(jsonPath("$.shortDescription").value("Corta."))
            .andExpect(jsonPath("$.description").value("Larga."))
            .andExpect(jsonPath("$.type").value("skill"))
            .andExpect(jsonPath("$.risk").value("high"))
            .andExpect(jsonPath("$.players.min").value(2))
            .andExpect(jsonPath("$.players.max").value(4))
            .andExpect(jsonPath("$.minEntryChips").value(200))
            .andExpect(jsonPath("$.maxEntryChips").value(3000))
            .andExpect(jsonPath("$.featured").value(true));
    }

    @Test
    void changesAGameWithoutMakingItNew() throws Exception {
        Map<String, Object> expected = new HashMap<>(JsonPath.<Map<String, Object>>read(GAME, "$"));
        expected.put("kind", "coin_toss");
        expected.put("addedAt", JsonPath.read(body(read("/api/games/coin_toss", playerId)), "$.addedAt"));

        assertThat(JsonPath.<Map<String, Object>>read(body(save("coin_toss", GAME)), "$")).isEqualTo(expected);

        open("coin_toss", UUID.randomUUID())
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.error.code").value("entry_out_of_range"));
    }

    @Test
    void hidesAGameFromPlayersButNotFromAdmins() throws Exception {
        save("coin_toss", hidden()).andExpect(jsonPath("$.hidden").value(true));

        for (String userId : new String[]{playerId, IntegrationTest.ADMIN_ID}) {
            read("/api/games", userId).andExpect(jsonPath("$.games[*].kind").value(not(hasItem("coin_toss"))));
        }

        read("/api/games/coin_toss", playerId).andExpect(status().isNotFound());
        open("coin_toss", UUID.randomUUID())
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error.code").value("game_not_found"));
        read("/api/games/coin_toss", IntegrationTest.ADMIN_ID).andExpect(status().isOk());
    }

    @Test
    void letsPlayersFinishWhatTheyPaidForInAGameHiddenMeanwhile() throws Exception {
        UUID key = UUID.randomUUID();
        save(TurnGame.KIND, GAME.replace("200", "100"));
        String first = body(open(TurnGame.KIND, key).andExpect(status().isOk()));

        save(TurnGame.KIND, hidden()).andExpect(status().isOk());

        assertThat(JsonPath.<Object>read(body(open(TurnGame.KIND, key)), "$"))
            .isEqualTo(JsonPath.<Object>read(first, "$"));
        write(
            post("/api/rounds/" + JsonPath.read(first, "$.round.id") + "/actions")
                .header("Idempotency-Key", UUID.randomUUID()),
            playerId,
            "{\"seq\": 0, \"action\": \"stand\", \"input\": {}}")
            .andExpect(jsonPath("$.round.state").value("settled"))
            .andExpect(jsonPath("$.chips").value(1100));
        read("/api/history", playerId).andExpect(jsonPath("$.entries[0].gameName").value("Nuevo"));
    }

    @Test
    void refusesEveryoneElse() throws Exception {
        read("/api/admin/games", playerId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error.code").value("not_admin"));
        write(put("/api/admin/games/coin_toss"), playerId, GAME)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error.code").value("not_admin"));
        mvc.perform(get("/api/admin/games")).andExpect(status().isUnauthorized());

        read("/api/games/coin_toss", playerId).andExpect(jsonPath("$.name").value("Cara o cruz"));
    }

    @Test
    void refusesAGameWithoutRules() throws Exception {
        save("roulette", GAME)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error.code").value("game_not_found"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"Nuevo\" | \" \"",
            "\"Nuevo\" | \"\\u00a0\"",
            "\"Nuevo\" | \"a\\u0000b\"",
            "\"Corta.\" | null",
            "\"skill\" | \"luck\"",
            "\"high\" | \"extreme\"",
            "\"min\": 2 | \"min\": 5",
            "\"min\": 2 | \"min\": 0",
            "\"max\": 4 | \"max\": 101",
            "200 | 0",
            "200 | 3001",
            "3000 | 1000001",
            "\"hidden\": false | \"hidden\": null"})
    void refusesAGameThatMakesNoSense(String valid, String invalid) throws Exception {
        save("coin_toss", GAME.replace(valid, invalid))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error.code").value("invalid_body"));
    }

    @ParameterizedTest
    @CsvSource({"Nuevo, 40", "Corta., 120", "Larga., 1000"})
    void limitsHowLongEachTextIs(String text, int limit) throws Exception {
        save("coin_toss", GAME.replace(text, "a".repeat(limit))).andExpect(status().isOk());
        save("coin_toss", GAME.replace(text, "a".repeat(limit + 1))).andExpect(status().isBadRequest());
    }

    private void addPlayer(String userId) {
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, chips, created_at, profile_updated_at)
                VALUES (?, 'Manu', '', 1000, now(), now())
                """)
            .param(userId)
            .update();
    }

    private String hidden() {
        return GAME.replace("\"hidden\": false", "\"hidden\": true");
    }

    private ResultActions save(String kind, String game) throws Exception {
        return write(put("/api/admin/games/" + kind), IntegrationTest.ADMIN_ID, game);
    }

    private ResultActions open(String kind, UUID key) throws Exception {
        return write(
            post("/api/games/" + kind + "/rounds").header("Idempotency-Key", key),
            playerId,
            "{\"entryChips\": 100, \"input\": {}}");
    }

    private ResultActions read(String path, String userId) throws Exception {
        return mvc.perform(get(path).with(user(userId)));
    }

    private ResultActions write(MockHttpServletRequestBuilder request, String userId, String body) throws Exception {
        return mvc.perform(
            request.with(user(userId)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }
}
