package com.necocasino;

import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import java.lang.annotation.Target;
import java.lang.annotation.Retention;
import java.lang.annotation.ElementType;
import java.lang.annotation.RetentionPolicy;

/** The whole application against a throwaway Postgres 17, with a fake Discord, a fake coin and a game with turns. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import({TestcontainersConfiguration.class, FakeDiscord.class, FakeCoin.class, TurnGame.class})
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
            "CASINO_GUILD_ID=" + FakeDiscord.GUILD_ID,
            "CASINO_ADMIN_IDS=" + IntegrationTest.ADMIN_ID + ", 1",
            "DISCORD_CLIENT_ID=test-client",
            "DISCORD_CLIENT_SECRET=test-secret",
            "DISCORD_BOT_TOKEN=" + FakeDiscord.BOT_TOKEN})
public @interface IntegrationTest {

    String ADMIN_ID = "555555555555555555";
}
