package com.necocasino.history;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.jayway.jsonpath.JsonPath;

import com.necocasino.FakeDiscord;
import com.necocasino.IntegrationTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pages through the ledger without repeating, skipping or leaking a row. */
@IntegrationTest
class HistoryTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @BeforeEach
    void setUp() {
        db.sql("TRUNCATE casino_ledger RESTART IDENTITY").update();
        record(FakeDiscord.USER_ID, "buy");
        record(FakeDiscord.USER_ID, "round_charge");
        record("someone-else", "buy");
        record(FakeDiscord.USER_ID, "round_prize");
        record(FakeDiscord.USER_ID, "cash_out");
    }

    @Test
    void doesNotRepeatARowWhenANewOneArrivesBetweenPages() throws Exception {
        String first = body(history("?limit=2"));
        record(FakeDiscord.USER_ID, "buy");
        String second = body(history("?limit=2&before=" + JsonPath.read(first, "$.nextBefore")));

        assertThat(ids(first)).containsExactly(5, 4);
        assertThat(ids(second)).containsExactly(2, 1);
        assertThat(JsonPath.<Integer>read(second, "$.nextBefore")).isNull();
    }

    @Test
    void filtersByTab() throws Exception {
        assertThat(ids(body(history("?group=exchanges")))).containsExactly(5, 1);
        assertThat(ids(body(history("?group=rounds")))).containsExactly(4, 2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"?group=bets", "?limit=51", "?limit=0", "?before=abc"})
    void refusesAnUnknownQuery(String query) throws Exception {
        history(query)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error.code").value("invalid_query"));
    }

    private ResultActions history(String query) throws Exception {
        return mvc.perform(get("/api/history" + query).with(user(FakeDiscord.USER_ID)));
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private List<Integer> ids(String page) {
        return JsonPath.read(page, "$.entries[*].id");
    }

    private void record(String userId, String kind) {
        db.sql("INSERT INTO casino_ledger (user_id, kind, chips_delta, created_at) VALUES (?, ?, 1, now())")
            .params(userId, kind)
            .update();
    }
}
