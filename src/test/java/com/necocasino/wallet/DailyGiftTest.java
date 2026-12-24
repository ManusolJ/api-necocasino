package com.necocasino.wallet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.necocasino.BotDatabase;
import com.necocasino.IntegrationTest;
import com.necocasino.Race;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The daily gift reaches whoever is short of chips, once a day. Each test plays as a new player. */
@IntegrationTest
class DailyGiftTest {

    private final String userId = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private BotDatabase bot;

    @Autowired
    private DailyGiftService dailyGiftService;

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
        bot.resetTo(userId, 0);
    }

    @Test
    void givesChipsWithoutTouchingThePoints() throws Exception {
        startWith(999);
        bot.resetTo(userId, -5);

        claim(UUID.randomUUID())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.wallet.chips").value(1999))
            .andExpect(jsonPath("$.wallet.points").value(-5))
            .andExpect(jsonPath("$.wallet.dailyGift.claimed").value(true))
            .andExpect(jsonPath("$.wallet.dailyGift.available").value(false))
            .andExpect(jsonPath("$.entry.kind").value("daily_gift"))
            .andExpect(jsonPath("$.entry.chipsDelta").value(1000))
            .andExpect(jsonPath("$.entry.pointsDelta").value(0));

        assertThat(chips()).isEqualTo(1999);
        assertThat(bot.points()).isEqualTo(-5);
        assertThat(bot.gambledPoints()).isZero();
        assertThat(bot.historicalPoints()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"999, true", "1000, false"})
    void offersItOnlyToAPlayerShortOfChips(int chips, boolean available) throws Exception {
        startWith(chips);

        mvc
            .perform(get("/api/wallet").with(user(userId)))
            .andExpect(jsonPath("$.dailyGift.claimed").value(false))
            .andExpect(jsonPath("$.dailyGift.available").value(available));
    }

    @Test
    void refusesAPlayerWithEnoughChips() throws Exception {
        startWith(1000);

        expectRefusal("too_many_chips");
        assertThat(chips()).isEqualTo(1000);
        assertThat(ledgerRows()).isZero();
    }

    @Test
    void refusesASecondGiftOnTheSameDay() throws Exception {
        recordGift(userId, midnight());

        expectRefusal("daily_gift_claimed");
        assertThat(chips()).isZero();
    }

    @Test
    void forgetsYesterdaysGiftAndTheOnesOfOtherPlayers() throws Exception {
        recordGift(userId, midnight().minus(Duration.ofSeconds(1)));
        recordGift("someone-else", midnight());

        claim(UUID.randomUUID()).andExpect(status().isOk());
    }

    @Test
    void answersARepeatedKeyWithTheFirstResponse() throws Exception {
        UUID key = UUID.randomUUID();

        String first = claim(key).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String second = claim(key).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(chips()).isEqualTo(1000);
    }

    @Test
    void reachesAnExcludedPlayer() throws Exception {
        bot.exclude();

        claim(UUID.randomUUID()).andExpect(status().isOk());
    }

    @Test
    void neverGivesTwoInARace() throws Exception {
        int accepted = Race.run(20, () -> dailyGiftService.claim(userId, UUID.randomUUID()));

        assertThat(accepted).isEqualTo(1);
        assertThat(chips()).isEqualTo(1000);
        assertThat(ledgerRows()).isEqualTo(1);
    }

    private void startWith(int chips) {
        db.sql("UPDATE casino_players SET chips = ?").param(chips).update();
    }

    private ResultActions claim(UUID key) throws Exception {
        return mvc.perform(post("/api/wallet/daily-gift")
            .with(user(userId))
            .with(csrf())
            .header("Idempotency-Key", key));
    }

    private void expectRefusal(String code) throws Exception {
        claim(UUID.randomUUID())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error.code").value(code));
    }

    private Instant midnight() {
        return CashOutWindow.at(Instant.now(), ZoneId.of("Europe/Madrid")).startsAt();
    }

    private void recordGift(String userId, Instant at) {
        db.sql("INSERT INTO casino_ledger (user_id, kind, chips_delta, created_at) VALUES (?, 'daily_gift', 1000, ?)")
            .params(userId, at.atOffset(ZoneOffset.UTC))
            .update();
    }

    private int chips() {
        return db.sql("SELECT chips FROM casino_players").query(Integer.class).single();
    }

    private int ledgerRows() {
        return db.sql("SELECT count(*) FROM casino_ledger").query(Integer.class).single();
    }
}
