package com.necocasino;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.DynamicPropertyRegistry;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/** Discord's API on a local port, answering as each test tells it to. */
public class FakeDiscord implements DynamicPropertyRegistrar, DisposableBean {

    public static final String GUILD_ID = "987654321098765432";
    public static final String USER_ID = "123456789012345678";
    public static final String BOT_TOKEN = "test-bot-token";

    private static final String ACCESS_TOKEN = "test-access-token";

    private static final String MEMBER =
        """
            {"nick": %s, "user": {"id": "%s", "username": "manu", "global_name": "Manu", "avatar": "a1b2c3d4"}}
            """;

    private final HttpServer server;

    private volatile int tokenStatus;
    private volatile int memberStatus;
    private volatile String nick;

    public FakeDiscord() throws IOException {
        reset();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/oauth2/token", exchange -> answer(exchange, "Basic ", tokenStatus,
            """
                {"access_token": "%s", "token_type": "Bearer", "expires_in": 604800, "scope": "identify"}
                """.formatted(ACCESS_TOKEN)));
        server.createContext("/users/@me", exchange -> answer(exchange, "Bearer " + ACCESS_TOKEN, 200,
            """
                {"id": "%s", "username": "manu"}
                """.formatted(USER_ID)));
        server.createContext("/guilds/" + GUILD_ID, exchange -> answer(exchange, "Bot " + BOT_TOKEN, 200,
            """
                {"id": "%s", "name": "Lobotomites", "icon": null}
                """.formatted(GUILD_ID)));
        server.createContext("/guilds/" + GUILD_ID + "/members/" + USER_ID,
            exchange -> answer(exchange, "Bot " + BOT_TOKEN, memberStatus,
                MEMBER.formatted(nick == null ? "null" : "\"" + nick + "\"", USER_ID)));
        server.start();
    }

    @Override
    public void accept(DynamicPropertyRegistry registry) {
        registry.add("app.discord.api-url", () -> "http://localhost:" + server.getAddress().getPort());
    }

    @Override
    public void destroy() {
        server.stop(0);
    }

    public final void reset() {
        tokenStatus = 200;
        memberStatus = 200;
        nick = null;
    }

    public void failTokens() {
        tokenStatus = 503;
    }

    public void failMembers() {
        memberStatus = 503;
    }

    public void removeMember() {
        memberStatus = 404;
    }

    public void renameMember(String newNick) {
        nick = newNick;
    }

    private void answer(HttpExchange exchange, String authorization, int status, String body) throws IOException {
        String sent = exchange.getRequestHeaders().getFirst("Authorization");
        boolean allowed = sent != null && sent.startsWith(authorization);
        byte[] bytes = (allowed && status == 200 ? body : "{}").getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(allowed ? status : 401, bytes.length);

        try (exchange) {
            exchange.getResponseBody().write(bytes);
        }
    }
}
