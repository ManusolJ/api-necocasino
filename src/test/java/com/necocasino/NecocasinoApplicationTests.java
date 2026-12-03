package com.necocasino;

import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.SpringBootTest;

import org.junit.jupiter.api.Test;

/** Boots the full context, migrations included, against a throwaway Postgres 17. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "CASINO_GUILD_ID=000000000000000000")
class NecocasinoApplicationTests {

    @Test
    void contextLoads() {
    }
}
