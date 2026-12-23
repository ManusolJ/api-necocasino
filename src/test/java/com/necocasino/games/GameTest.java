package com.necocasino.games;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import com.necocasino.FakeDiscord;
import com.necocasino.IntegrationTest;

import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The catalogue as the site reads it. */
@IntegrationTest
class GameTest {

    private static final String COIN_TOSS = "$.games[?(@.kind == 'coin_toss')]";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @BeforeEach
    void setUp() {
        db.sql("TRUNCATE casino_game_likes").update();
    }

    @Test
    void countsEveryLikeButMarksOnlyThePlayersOwn() throws Exception {
        change(put("/api/games/coin_toss/like"), "someone-else");
        read("").andExpect(jsonPath(COIN_TOSS + ".likeCount").value(1))
            .andExpect(jsonPath(COIN_TOSS + ".liked").value(false));

        change(put("/api/games/coin_toss/like"), FakeDiscord.USER_ID);
        read("").andExpect(jsonPath(COIN_TOSS + ".likeCount").value(2))
            .andExpect(jsonPath(COIN_TOSS + ".liked").value(true));
    }

    @Test
    void likesAndUnlikesOnceHoweverOftenItIsAsked() throws Exception {
        change(put("/api/games/coin_toss/like"), "someone-else");
        db.sql(
            """
                INSERT INTO casino_games
                VALUES ('test_other', 'Otro', '', '', 'chance', 'medium', 1, 1, 100, 50000, false, now())
                ON CONFLICT DO NOTHING
                """)
            .update();
        change(put("/api/games/test_other/like"), FakeDiscord.USER_ID);

        for (int i = 0; i < 2; i++) {
            change(put("/api/games/coin_toss/like"), FakeDiscord.USER_ID)
                .andExpect(jsonPath("$.kind").value("coin_toss"))
                .andExpect(jsonPath("$.likeCount").value(2))
                .andExpect(jsonPath("$.liked").value(true));
        }

        for (int i = 0; i < 2; i++) {
            change(delete("/api/games/coin_toss/like"), FakeDiscord.USER_ID)
                .andExpect(jsonPath("$.likeCount").value(1))
                .andExpect(jsonPath("$.liked").value(false));
        }

        read("?favorites=1").andExpect(jsonPath("$.games[*].kind").value("test_other"));
    }

    @Test
    void describesOneGameInASingleFlatObject() throws Exception {
        read("/coin_toss")
            .andExpect(jsonPath("$.name").value("Cara o cruz"))
            .andExpect(jsonPath("$.players.max").value(1))
            .andExpect(jsonPath("$.minEntryChips").value(100))
            .andExpect(jsonPath("$.maxEntryChips").value(50_000))
            .andExpect(jsonPath("$.rules.payoutMultiplier").value(1.95));
    }

    @Test
    void answers404ForAGameThatDoesNotExist() throws Exception {
        for (ResultActions answer : List.of(
            read("/coin"),
            change(put("/api/games/coin/like"), FakeDiscord.USER_ID),
            change(delete("/api/games/coin/like"), FakeDiscord.USER_ID))) {
            answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("game_not_found"));
        }
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get("/api/games" + path).with(user(FakeDiscord.USER_ID)));
    }

    private ResultActions change(MockHttpServletRequestBuilder request, String userId) throws Exception {
        return mvc.perform(request.with(user(userId)).with(csrf()));
    }
}
