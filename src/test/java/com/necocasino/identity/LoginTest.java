package com.necocasino.identity;

import org.springframework.http.MediaType;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import com.jayway.jsonpath.JsonPath;

import com.necocasino.FakeDiscord;
import com.necocasino.IntegrationTest;

import jakarta.servlet.http.Cookie;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/** Every way through the Discord login, and what the session allows afterwards. Each test comes from its own address. */
@IntegrationTest
class LoginTest {

    private static final String SITE = "http://localhost:4200";
    private static final String SESSION_COOKIE = "SESSION";
    private static final String BLOCK = "/api/admin/players/" + FakeDiscord.USER_ID + "/block";

    private final String visitorIp = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private FakeDiscord discord;

    @BeforeEach
    void setUp() {
        discord.reset();
        db.sql("DELETE FROM casino_players").update();
        db.sql("DELETE FROM spring_session").update();
    }

    @Test
    void logsAMemberIn() throws Exception {
        MockHttpServletResponse login = logIn();

        assertThat(login.getRedirectedUrl()).isEqualTo(SITE + "/");
        assertThat(login.getHeader(HttpHeaders.SET_COOKIE)).contains("HttpOnly", "Secure", "SameSite=Lax");

        mvc
            .perform(get("/api/me").cookie(login.getCookie(SESSION_COOKIE)))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
            .andExpect(jsonPath("$.user.id").value(FakeDiscord.USER_ID))
            .andExpect(jsonPath("$.user.displayName").value("Manu"))
            .andExpect(jsonPath("$.user.avatarUrl").value(
                "https://cdn.discordapp.com/avatars/" + FakeDiscord.USER_ID + "/a1b2c3d4.png?size=64"))
            .andExpect(jsonPath("$.guild.id").value(FakeDiscord.GUILD_ID))
            .andExpect(jsonPath("$.guild.name").value("Lobotomites"))
            .andExpect(jsonPath("$.guild.iconUrl").isEmpty());
    }

    @Test
    void refreshesTheProfileAndKeepsTheChipsOnTheNextLogin() throws Exception {
        logIn();
        db.sql("UPDATE casino_players SET chips = 500, last_seen_at = 'epoch'").update();
        discord.renameMember("Manolo");

        logIn();

        assertThat(db.sql("SELECT display_name FROM casino_players").query(String.class).single()).isEqualTo("Manolo");
        assertThat(
            db.sql("SELECT last_seen_at = profile_updated_at FROM casino_players").query(Boolean.class).single())
            .isTrue();
        assertThat(db.sql("SELECT chips FROM casino_players").query(Integer.class).single()).isEqualTo(500);
    }

    @Test
    void neverGivesANonMemberASession() throws Exception {
        discord.removeMember();

        MockHttpServletResponse login = logIn();

        assertThat(login.getRedirectedUrl()).isEqualTo(SITE + "/auth?error=not_member");
        assertThat(db.sql("SELECT count(*) FROM casino_players").query(Integer.class).single()).isZero();
        assertThat(db
            .sql("SELECT count(*) FROM spring_session WHERE principal_name IS NOT NULL")
            .query(Integer.class)
            .single()).isZero();
    }

    @Test
    void logsABlockedPlayerOutEverywhereAndKeepsThemOut() throws Exception {
        Cookie phone = logIn().getCookie(SESSION_COOKIE);
        Cookie laptop = logIn().getCookie(SESSION_COOKIE);

        block(put(BLOCK));

        mvc.perform(get("/api/me").cookie(phone)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").cookie(laptop)).andExpect(status().isUnauthorized());
        assertThat(logIn().getRedirectedUrl()).isEqualTo(SITE + "/auth?error=blocked");

        block(delete(BLOCK));

        assertThat(logIn().getRedirectedUrl()).isEqualTo(SITE + "/");
    }

    @Test
    void refusesATamperedState() throws Exception {
        mvc
            .perform(get("/login/oauth2/code/discord")
                .param("code", "code")
                .param("state", "tampered")
                .cookie(startLogin().getCookie(SESSION_COOKIE)))
            .andExpect(redirectedUrl(SITE + "/auth?error=state_mismatch"));
    }

    @Test
    void returnsWithoutAnErrorWhenTheUserCancels() throws Exception {
        MockHttpServletResponse start = startLogin();

        mvc
            .perform(get("/login/oauth2/code/discord")
                .param("error", "access_denied")
                .param("state", queryParam(start.getRedirectedUrl(), "state"))
                .cookie(start.getCookie(SESSION_COOKIE)))
            .andExpect(redirectedUrl(SITE + "/auth"));
    }

    @Test
    void reportsDiscordDownWhileTradingTheCode() throws Exception {
        discord.failTokens();

        assertThat(logIn().getRedirectedUrl()).isEqualTo(SITE + "/auth?error=discord_unavailable");
    }

    @Test
    void reportsDiscordDownWhileCheckingTheGuild() throws Exception {
        discord.failMembers();

        assertThat(logIn().getRedirectedUrl()).isEqualTo(SITE + "/auth?error=discord_unavailable");
    }

    @Test
    void sendsAVisitorWhoStartsTooManyLoginsBack() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(startLogin().getRedirectedUrl()).startsWith("https://discord.com/");
        }

        assertThat(startLogin().getRedirectedUrl()).isEqualTo(SITE + "/auth?error=rate_limited");
        assertThat(startLogin("another-visitor").getRedirectedUrl()).startsWith("https://discord.com/");
        assertThat(db.sql("SELECT count(*) FROM spring_session").query(Integer.class).single()).isEqualTo(11);
    }

    @Test
    void countsAWholeIpv6NetworkAsOneVisitor() throws Exception {
        for (int i = 1; i <= 10; i++) {
            startLogin("2001:db8:1:2::" + i);
        }

        assertThat(startLogin("2001:db8:1:2:ffff::1").getRedirectedUrl()).isEqualTo(SITE + "/auth?error=rate_limited");
        assertThat(startLogin("2001:db8:1:3::1").getRedirectedUrl()).startsWith("https://discord.com/");
    }

    @Test
    void answers401WithoutASessionAndNeverCreatesOne() throws Exception {
        mvc
            .perform(get("/api/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(cookie().doesNotExist(SESSION_COOKIE))
            .andExpect(jsonPath("$.error.code").value("not_authenticated"));
        mvc
            .perform(post("/api/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(cookie().doesNotExist(SESSION_COOKIE))
            .andExpect(jsonPath("$.error.code").value("not_authenticated"));

        assertThat(db.sql("SELECT count(*) FROM spring_session").query(Integer.class).single()).isZero();
    }

    @Test
    void logsOutOnlyWithTheToken() throws Exception {
        Cookie session = logIn().getCookie(SESSION_COOKIE);

        mvc
            .perform(post("/logout").cookie(session))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error.code").value("csrf_invalid"));

        String csrf = mvc.perform(get("/api/csrf").cookie(session)).andReturn().getResponse().getContentAsString();

        mvc
            .perform(post("/logout")
                .cookie(session)
                .header(JsonPath.read(csrf, "$.headerName"), JsonPath.<String>read(csrf, "$.token")))
            .andExpect(status().isNoContent());
        mvc.perform(get("/api/me").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesAWriteWithoutTheToken() throws Exception {
        mvc
            .perform(put("/api/games/coin_toss/like").cookie(logIn().getCookie(SESSION_COOKIE)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error.code").value("csrf_invalid"));
    }

    private void block(MockHttpServletRequestBuilder request) throws Exception {
        mvc
            .perform(request
                .with(user(IntegrationTest.ADMIN_ID))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"Trampas\"}"))
            .andExpect(status().isOk());
    }

    private MockHttpServletResponse logIn() throws Exception {
        return finishLogin(startLogin());
    }

    private MockHttpServletResponse startLogin() throws Exception {
        return startLogin(visitorIp);
    }

    private MockHttpServletResponse startLogin(String ip) throws Exception {
        return responseOf(mvc.perform(get("/oauth2/authorization/discord").header("CF-Connecting-IP", ip)).andReturn());
    }

    private MockHttpServletResponse finishLogin(MockHttpServletResponse start) throws Exception {
        return responseOf(mvc
            .perform(get("/login/oauth2/code/discord")
                .param("code", "code")
                .param("state", queryParam(start.getRedirectedUrl(), "state"))
                .cookie(start.getCookie(SESSION_COOKIE)))
            .andReturn());
    }

    private MockHttpServletResponse responseOf(MvcResult result) {
        return result.getResponse();
    }

    private String queryParam(String url, String name) {
        String value = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst(name);

        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
