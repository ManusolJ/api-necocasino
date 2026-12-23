package com.necocasino.games;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;

import com.necocasino.FakeDiscord;
import com.necocasino.IntegrationTest;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    @Test
    void countsEveryLikeButMarksOnlyThePlayersOwn() throws Exception {
        db.sql("TRUNCATE casino_game_likes").update();
        like("someone-else");
        read("").andExpect(jsonPath(COIN_TOSS + ".likeCount").value(1))
            .andExpect(jsonPath(COIN_TOSS + ".liked").value(false));

        like(FakeDiscord.USER_ID);
        read("").andExpect(jsonPath(COIN_TOSS + ".likeCount").value(2))
            .andExpect(jsonPath(COIN_TOSS + ".liked").value(true));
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
        read("/coin")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error.code").value("game_not_found"));
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get("/api/games" + path).with(user(FakeDiscord.USER_ID)));
    }

    private void like(String userId) {
        db.sql("INSERT INTO casino_game_likes (user_id, game, created_at) VALUES (?, 'coin_toss', now())")
            .param(userId)
            .update();
    }
}
