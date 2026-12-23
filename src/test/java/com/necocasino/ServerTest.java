package com.necocasino;

import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.zaxxer.hikari.HikariDataSource;

import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** What only a real web server does: the proxy's headers, the order of the filters, and the error page. */
@IntegrationTest
class ServerTest {

    private static final String SITE = "http://localhost:4200";

    @LocalServerPort
    private int port;

    @Autowired
    private HikariDataSource dataSource;

    @Test
    void sendsDiscordTheHttpsAddressBehindTheTunnel() throws Exception {
        String location = request("/oauth2/authorization/discord", "X-Forwarded-Proto", "https")
            .headers()
            .firstValue("Location")
            .orElseThrow();

        assertThat(URLDecoder.decode(location, StandardCharsets.UTF_8))
            .contains("redirect_uri=https://localhost/login/oauth2/code/discord");
    }

    @Test
    void answers503ThatTheSiteCanReadWhenTheSessionCannotBeLoaded() throws Exception {
        HttpResponse<String> response =
            withoutConnections(() -> request(
                "/oauth2/authorization/discord", "Cookie", "SESSION=" + UUID.randomUUID(), "Origin", SITE));

        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.body()).isEqualTo("{\"error\":{\"code\":\"unavailable\"}}");
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains(SITE);
    }

    @Test
    void treatsAMadeUpSessionCookieAsNoSession() throws Exception {
        String nul = Base64.getEncoder().encodeToString(new byte[]{0});

        assertThat(request("/api/me", "Cookie", "SESSION=" + nul).statusCode()).isEqualTo(401);
    }

    /** Waiting for the body would mean reading it, or reserving room for it, before knowing who sends it. */
    @ParameterizedTest
    @CsvSource({"PUT, /api/me", "POST, /login/oauth2/code/discord"})
    void answersALargeAnonymousFormWithoutWaitingForIt(String method, String path) throws Exception {
        String head =
            """
                %s %s HTTP/1.1
                Host: localhost
                Content-Type: application/x-www-form-urlencoded
                Content-Length: 2000000

                a""".formatted(method, path).replace("\n", "\r\n");

        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));

            assertThat(new String(socket.getInputStream().readNBytes(8), StandardCharsets.US_ASCII))
                .isEqualTo("HTTP/1.1");
        }
    }

    @Test
    void givesAnUnhandledErrorACodeToo() throws Exception {
        HttpResponse<String> response = request("/oauth2/authorization/unknown", "Accept", "application/json");

        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(response.body()).isEqualTo("{\"error\":{\"code\":\"unexpected\"}}");
    }

    private HttpResponse<String> request(String path, String... headers) throws Exception {
        HttpRequest request = HttpRequest
            .newBuilder(URI.create("http://localhost:" + port + path))
            .headers(headers)
            .build();

        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    /** Runs the call while every connection of the pool is taken, which the API sees as the database being down. */
    private HttpResponse<String> withoutConnections(Call call) throws Exception {
        List<Connection> taken = new ArrayList<>();

        try {
            for (int i = 0; i < dataSource.getMaximumPoolSize(); i++) {
                taken.add(dataSource.getConnection());
            }

            return call.run();
        } finally {
            for (Connection connection : taken) {
                connection.close();
            }
        }
    }

    /** A request to make in the meantime. */
    @FunctionalInterface
    private interface Call {

        HttpResponse<String> run() throws Exception;
    }
}
